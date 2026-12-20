package com.musmusik.app

import android.util.Log

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * JNI bridge to the official native Chromaprint 1.6.2 library built from
 * source with the Android NDK (16 KB page-size aligned, arm64-v8a).
 *
 * Input: decoded 16-bit PCM of any common sample rate, mono or stereo.
 * Chromaprint internally resamples it to 11025 Hz with the same av_resample
 * implementation used by fpcalc and returns an AcoustID-compatible
 * compressed Base64 fingerprint.
 */
object NativeChromaprint {
    private val loaded: Boolean = try {
        System.loadLibrary("musikchromaprint")
        true
    } catch (e: Throwable) {
        false
    }

    private external fun fingerprintPcm(
        pcm: ShortArray,
        sampleRate: Int,
        channels: Int
    ): String?

    private external fun nativeVersion(): String?

    fun fingerprint(pcm: ShortArray, sampleRate: Int, channels: Int = 1): String? {
        if (!loaded || pcm.isEmpty() || sampleRate <= 0) return null
        return try {
            fingerprintPcm(pcm, sampleRate, channels)?.takeIf { it.isNotBlank() }
        } catch (e: Throwable) {
            null
        }
    }

    fun version(): String? = try {
        if (loaded) nativeVersion() else null
    } catch (e: Throwable) {
        null
    }
}

/**
 * Real acoustic fingerprinting:
 *  - MediaExtractor reads the audio track of the file/URI;
 *  - MediaCodec decodes the first 25–30 seconds to PCM;
 *  - PCM is downmixed to 16-bit mono;
 *  - the PCM stream is passed to the native Chromaprint library via JNI;
 *  - fingerprint + real duration are returned for the AcoustID lookup.
 */
object AudioFingerprint {

    const val DEFAULT_MAX_SECONDS = 30
    private const val DECODE_TIMEOUT_US = 10_000L
    private const val MAX_DECODE_MS = 60_000L

    data class Result(
        val fingerprint: String,
        val durationSec: Int,
        val decodedSeconds: Int,
        val sampleRate: Int,
        val analysis: AudioAnalyzer.AudioAnalysis? = null
    )

    /**
     * Decodes the first [maxSeconds] seconds of [uri], computes the native
     * Chromaprint fingerprint and reports the full duration of the track.
     */
    fun generate(
        context: Context,
        uri: String,
        fallbackDurationMs: Long = 0L,
        maxSeconds: Int = DEFAULT_MAX_SECONDS
    ): Result? {
        if (uri.isBlank()) return null
        return try {
            val decoded = decodeMono(context, uri, maxSeconds.coerceIn(5, 60)) ?: return null
            if (decoded.samples.isEmpty()) return null
            val fingerprint = NativeChromaprint.fingerprint(
                decoded.samples, decoded.sampleRate, 1
            ) ?: return null
            val decodedSeconds = (decoded.samples.size / decoded.sampleRate).coerceAtLeast(1)
            val durationMs = when {
                decoded.durationMs > 0L -> decoded.durationMs
                fallbackDurationMs > 0L -> fallbackDurationMs
                else -> decoded.samples.size * 1000L / decoded.sampleRate
            }
            val durationSec = (durationMs / 1000L).toInt().coerceAtLeast(decodedSeconds)
            Result(
                fingerprint = fingerprint,
                durationSec = durationSec,
                decodedSeconds = decodedSeconds,
                sampleRate = decoded.sampleRate,
                analysis = AudioAnalyzer.analyze(decoded.samples, decoded.sampleRate)
            )
        } catch (e: Throwable) {
            null
        }
    }

    /**
     * Runs only the lightweight local analysis (BPM/key/energy) on the decoded
     * audio. Useful when no AcoustID key is configured or when tags are skipped.
     */
    fun analyze(
        context: Context,
        uri: String,
        fallbackDurationMs: Long = 0L,
        maxSeconds: Int = DEFAULT_MAX_SECONDS
    ): AudioAnalyzer.AudioAnalysis? {
        if (uri.isBlank()) return null
        return try {
            val decoded = decodeMono(context, uri, maxSeconds.coerceIn(5, 60)) ?: return null
            if (decoded.samples.isEmpty()) return null
            val result = AudioAnalyzer.analyze(decoded.samples, decoded.sampleRate)
            result
        } catch (e: Throwable) {
            null
        }
    }

    private data class Decoded(
        val samples: ShortArray,
        val sampleRate: Int,
        val durationMs: Long
    )

    private fun decodeMono(context: Context, uri: String, maxSeconds: Int): Decoded? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, Uri.parse(uri), null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return null
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null

            var durationUs = 0L
            try {
                if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    durationUs = format.getLong(MediaFormat.KEY_DURATION)
                }
            } catch (e: Exception) {
                Log.w("AudioFingerprint", "Duration metadata unavailable", e)
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var pcmFloat = false

            var out = ShortArray(1 shl 20)
            var outLen = 0
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val deadline = SystemClock.elapsedRealtime() + MAX_DECODE_MS

            fun ensure(extra: Int) {
                if (outLen + extra > out.size) {
                    var newSize = out.size * 2
                    while (newSize < outLen + extra) newSize *= 2
                    out = out.copyOf(newSize)
                }
            }

            fun monoFromFloat(buffer: java.nio.ByteBuffer, ch: Int) {
                val fb = buffer.order(ByteOrder.nativeOrder()).asFloatBuffer()
                val frames = fb.remaining() / ch
                ensure(frames)
                for (f in 0 until frames) {
                    var sum = 0.0
                    for (c in 0 until ch) sum += fb.get().toDouble()
                    val v = (sum / ch).coerceIn(-1.0, 1.0)
                    out[outLen++] = (v * 32767.0).roundToInt().toShort()
                }
            }

            fun monoFromPcm16(buffer: java.nio.ByteBuffer, ch: Int) {
                val sb = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
                val frames = sb.remaining() / ch
                ensure(frames)
                if (ch == 1) {
                    for (f in 0 until frames) out[outLen++] = sb.get()
                } else if (ch == 2) {
                    for (f in 0 until frames) {
                        val l = sb.get().toInt()
                        val r = sb.get().toInt()
                        out[outLen++] = ((l + r) / 2).toShort()
                    }
                } else {
                    for (f in 0 until frames) {
                        var sum = 0
                        for (c in 0 until ch) sum += sb.get().toInt()
                        out[outLen++] = (sum / ch).toShort()
                    }
                }
            }

            while (!outputDone && SystemClock.elapsedRealtime() < deadline) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(DECODE_TIMEOUT_US)
                    if (inIdx >= 0) {
                        val input = codec.getInputBuffer(inIdx)
                        if (input == null) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, 0)
                        } else {
                            val size = extractor.readSampleData(input, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(
                                    inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                var status = codec.dequeueOutputBuffer(info, DECODE_TIMEOUT_US)
                if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = codec.outputFormat
                    try {
                        of.getInteger(MediaFormat.KEY_SAMPLE_RATE).let {
                            if (it > 0) sampleRate = it
                        }
                        of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).let {
                            if (it > 0) channels = it
                        }
                        pcmFloat = of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            of.getInteger(MediaFormat.KEY_PCM_ENCODING) ==
                            AudioFormat.ENCODING_PCM_FLOAT
                    } catch (e: Exception) {
                        Log.w("AudioFingerprint", "Output format update failed", e)
                    }
                    status = codec.dequeueOutputBuffer(info, DECODE_TIMEOUT_US)
                }
                if (status == MediaCodec.INFO_TRY_AGAIN_LATER ||
                    status == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED
                ) {
                    continue
                }
                if (status < 0) continue

                val buffer = codec.getOutputBuffer(status)
                if (buffer != null && info.size > 0) {
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    val ch = channels.coerceAtLeast(1)
                    if (pcmFloat) monoFromFloat(buffer, ch) else monoFromPcm16(buffer, ch)
                }
                codec.releaseOutputBuffer(status, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                if (outLen.toLong() >= maxSeconds.toLong() * sampleRate) outputDone = true
            }

            if (outLen <= 0 || sampleRate <= 0) return null
            return Decoded(
                samples = out.copyOf(outLen),
                sampleRate = sampleRate,
                durationMs = durationUs / 1000L
            )
        } finally {
            try {
                codec?.stop()
            } catch (e: Exception) {
                Log.w("AudioFingerprint", "Decoder stop failed", e)
            }
            try {
                codec?.release()
            } catch (e: Exception) {
                Log.w("AudioFingerprint", "Decoder release failed", e)
            }
            try {
                extractor.release()
            } catch (e: Exception) {
                Log.w("AudioFingerprint", "Extractor release failed", e)
            }
        }
    }
}
