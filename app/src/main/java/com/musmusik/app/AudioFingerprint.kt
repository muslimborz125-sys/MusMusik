package com.musmusik.app

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.rint
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real acoustic fingerprinting: decodes the audio with Android MediaCodec,
 * resamples it to 11025 Hz with the same polyphase resampler used by
 * Chromaprint (FFmpeg's av_resample), and runs a pure Kotlin port of the
 * Chromaprint TEST2 algorithm. The resulting string is byte-for-byte compatible
 * with `fpcalc` and can be sent to the AcoustID web service.
 *
 * Everything is implemented in Kotlin, so there is no native library to align
 * to 16 KB page boundaries on Android 16 / arm64-v8a.
 */
object AudioFingerprint {

    private const val TARGET_RATE = 11025
    private const val DEFAULT_MAX_SECONDS = 90
    private const val DECODE_TIMEOUT_US = 10_000L
    private const val MAX_DECODE_MS = 60_000L

    fun generate(context: Context, uri: String, maxSeconds: Int = DEFAULT_MAX_SECONDS): String? {
        if (uri.isBlank()) return null
        return try {
            val decoded = decodeMono(context, uri, maxSeconds) ?: return null
            if (decoded.samples.size < TARGET_RATE * 3) return null
            val resampled = PolyphaseResampler.resample(decoded.samples, decoded.sampleRate, TARGET_RATE)
            if (resampled.size < 4096) return null
            val fingerprint = Chromaprint.fingerprint(resampled)
            if (fingerprint.isEmpty()) null else Chromaprint.encode(fingerprint)
        } catch (e: Throwable) {
            null
        }
    }

    private data class Decoded(val samples: ShortArray, val sampleRate: Int)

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

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var pcmFloat = false

            var capacity = 1 shl 18
            var out = ShortArray(capacity)
            var outLen = 0
            val maxOut = maxSeconds * 48000 // hard safety cap, extended below if sample rate is higher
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
                    of.getInteger(MediaFormat.KEY_SAMPLE_RATE).let { if (it > 0) sampleRate = it }
                    of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).let { if (it > 0) channels = it }
                    pcmFloat = of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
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
                    if (pcmFloat) {
                        val fb = buffer.order(ByteOrder.nativeOrder()).asFloatBuffer()
                        val frames = fb.remaining() / ch
                        ensure(frames)
                        for (f in 0 until frames) {
                            var sum = 0.0
                            for (c in 0 until ch) sum += fb.get()
                            val v = (sum / ch).coerceIn(-1.0, 1.0)
                            out[outLen++] = (v * 32767.0).roundToInt().toShort()
                        }
                    } else {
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
                }
                codec.releaseOutputBuffer(status, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                if (outLen >= maxOut && sampleRate <= 48000) outputDone = true
                if (outLen.toLong() >= maxSeconds.toLong() * sampleRate) outputDone = true
            }

            if (outLen <= 0 || sampleRate <= 0) return null
            return Decoded(out.copyOf(outLen), sampleRate)
        } finally {
            try {
                codec?.stop()
            } catch (e: Exception) {
            }
            try {
                codec?.release()
            } catch (e: Exception) {
            }
            try {
                extractor.release()
            } catch (e: Exception) {
            }
        }
    }
}

/**
 * Direct port of FFmpeg's av_resample used internally by Chromaprint
 * (filter length 16, phase shift 8, Kaiser window beta 9, cutoff 0.8,
 * 15-bit fixed point coefficients).
 */
private object PolyphaseResampler {

    private const val FILTER_SHIFT = 15
    private const val PHASE_SHIFT = 8
    private const val PHASE_COUNT = 1 shl PHASE_SHIFT
    private const val PHASE_MASK = PHASE_COUNT - 1
    private const val FILTER_SIZE = 16
    private const val CUTOFF = 0.8
    private const val KAISER_BETA = 9.0

    fun resample(input: ShortArray, inRate: Int, outRate: Int): ShortArray {
        if (inRate == outRate || input.isEmpty()) return input
        val factor = min(outRate * CUTOFF / inRate, 1.0)
        if (factor <= 0.0) return ShortArray(0)
        val filterLength = max(ceil(FILTER_SIZE / factor).toInt(), 1)
        val bank = buildFilter(filterLength, factor)

        val srcIncr = outRate
        val dstIncrTotal = inRate.toLong() * PHASE_COUNT
        val dstIncr = (dstIncrTotal / srcIncr).toInt()
        val dstIncrFrac = (dstIncrTotal % srcIncr).toInt()

        var index = -PHASE_COUNT * ((filterLength - 1) / 2)
        var frac = 0
        val maxOut = ((input.size.toLong() * outRate) / inRate + 2).toInt()
        val output = ShortArray(maxOut)
        var outCount = 0
        val srcSize = input.size

        while (outCount < output.size) {
            val sampleIndex = index shr PHASE_SHIFT
            if (sampleIndex + filterLength > srcSize) break
            val filterOffset = filterLength * (index and PHASE_MASK)

            var acc = 0L
            if (sampleIndex < 0) {
                for (i in 0 until filterLength) {
                    val si = abs(sampleIndex + i) % srcSize
                    acc += input[si].toLong() * bank[filterOffset + i].toLong()
                }
            } else {
                for (i in 0 until filterLength) {
                    acc += input[sampleIndex + i].toLong() * bank[filterOffset + i].toLong()
                }
            }
            var value = (acc + (1L shl (FILTER_SHIFT - 1))) shr FILTER_SHIFT
            if (value > 32767L) value = 32767L
            if (value < -32768L) value = -32768L
            output[outCount++] = value.toShort()

            frac += dstIncrFrac
            index += dstIncr
            if (frac >= srcIncr) {
                frac -= srcIncr
                index++
            }
        }
        return if (outCount == output.size) output else output.copyOf(outCount)
    }

    private fun buildFilter(tapCount: Int, factor: Double): ShortArray {
        val center = (tapCount - 1) / 2
        val bank = ShortArray(PHASE_COUNT * tapCount)
        val tab = DoubleArray(tapCount)
        val scale = (1 shl FILTER_SHIFT).toDouble()
        for (ph in 0 until PHASE_COUNT) {
            var norm = 0.0
            for (i in 0 until tapCount) {
                val x = PI * ((i - center) - ph.toDouble() / PHASE_COUNT) * factor
                var y = if (x == 0.0) 1.0 else sin(x) / x
                val w = 2.0 * x / (factor * tapCount * PI)
                y *= bessel(KAISER_BETA * sqrt(max(1.0 - w * w, 0.0)))
                tab[i] = y
                norm += y
            }
            for (i in 0 until tapCount) {
                val v = rint(tab[i] * scale / norm).toInt().coerceIn(-32768, 32767)
                bank[ph * tapCount + i] = v.toShort()
            }
        }
        return bank
    }

    private fun bessel(x0: Double): Double {
        var x = x0 * x0 / 4.0
        var v = 1.0
        var last = 0.0
        var t = 1.0
        var i = 1
        while (v != last) {
            last = v
            t *= x / (i * i)
            v += t
            i++
        }
        return v
    }
}

/**
 * Pure Kotlin port of Chromaprint's TEST2 fingerprinting algorithm.
 * Produces the same compressed BASE64 (URL-safe, unpadded) fingerprint string
 * that fpcalc sends to AcoustID.
 */
object Chromaprint {

    private const val ALGORITHM_TEST2 = 1
    private const val SAMPLE_RATE = 11025
    private const val FRAME_SIZE = 4096
    private const val OVERLAP = FRAME_SIZE - FRAME_SIZE / 3
    private const val INCREMENT = FRAME_SIZE - OVERLAP // 1365
    private const val NUM_BANDS = 12
    private const val MIN_FREQ = 28
    private const val MAX_FREQ = 3520
    private const val CHROMA_FILTER_SIZE = 5
    private val CHROMA_FILTER = doubleArrayOf(0.25, 0.75, 1.0, 0.75, 0.25)
    private const val MAX_FILTER_WIDTH = 16

    private val FILTER_TYPE = intArrayOf(0, 4, 1, 3, 3, 4, 1, 2, 2, 2, 5, 3, 2, 3, 1, 3)
    private val FILTER_Y = intArrayOf(4, 4, 0, 8, 4, 0, 2, 7, 6, 1, 10, 6, 1, 5, 9, 4)
    private val FILTER_HEIGHT = intArrayOf(3, 6, 4, 2, 4, 3, 2, 3, 2, 3, 1, 2, 1, 6, 2, 2)
    private val FILTER_WIDTH = intArrayOf(15, 15, 16, 12, 8, 5, 9, 4, 16, 2, 15, 10, 14, 4, 12, 14)
    private val QUANT_T0 = doubleArrayOf(
        1.98215, -1.03809, -0.298702, -0.105439, -0.142891, -0.826319,
        -0.557409, -0.0646826, -0.192387, -0.0397818, -0.53823, -0.124877,
        -0.101475, -0.0799915, -0.272556, -0.164292
    )
    private val QUANT_T1 = doubleArrayOf(
        2.35817, -0.651211, 0.119262, 0.0153946, 0.0258736, -0.590612,
        -0.233035, 0.00620476, -0.029699, -0.00568076, -0.369934, 0.0296483,
        0.0225617, -0.00729616, 0.019424, -0.0321188
    )
    private val QUANT_T2 = doubleArrayOf(
        2.63523, -0.282167, 0.558497, 0.135898, 0.200632, -0.368214,
        0.0534525, 0.0784847, 0.215855, 0.0292026, -0.190235, 0.139239,
        0.231971, 0.063262, 0.302559, 0.0846339
    )

    private val window = DoubleArray(FRAME_SIZE) { i ->
        (0.54 - 0.46 * cos(i * 2.0 * PI / (FRAME_SIZE - 1))) / 32767.0
    }
    private val bitRev = IntArray(FRAME_SIZE) { i ->
        java.lang.Integer.reverse(i) ushr (32 - 12)
    }
    private val cosTable = DoubleArray(FRAME_SIZE) { i -> cos(2.0 * PI * i / FRAME_SIZE) }
    private val sinTable = DoubleArray(FRAME_SIZE) { i -> sin(2.0 * PI * i / FRAME_SIZE) }

    private val noteIndex: IntArray
    private val minIndex: Int
    private val maxIndex: Int

    init {
        fun freqToIndex(freq: Double): Int =
            rint(FRAME_SIZE * freq / SAMPLE_RATE).toInt()

        minIndex = max(1, freqToIndex(MIN_FREQ.toDouble()))
        maxIndex = min(FRAME_SIZE / 2, freqToIndex(MAX_FREQ.toDouble()))
        noteIndex = IntArray(FRAME_SIZE / 2 + 1)
        val base = 440.0 / 16.0
        val log2 = ln(2.0)
        for (i in minIndex until maxIndex) {
            val freq = i.toDouble() * SAMPLE_RATE / FRAME_SIZE
            val octave = ln(freq / base) / log2
            val note = NUM_BANDS * (octave - kotlin.math.floor(octave))
            noteIndex[i] = note.toInt().coerceIn(0, NUM_BANDS - 1)
        }
    }

    fun fingerprint(samples: ShortArray): IntArray {
        val re = DoubleArray(FRAME_SIZE)
        val im = DoubleArray(FRAME_SIZE)

        val filterBuffer = Array(8) { DoubleArray(NUM_BANDS) }
        var filterBufferOffset = 0
        var filterBufferSize = 1

        val ring = Array(MAX_FILTER_WIDTH) { DoubleArray(NUM_BANDS) }
        var ringPos = 0
        var totalRows = 0
        val result = ArrayList<Int>(samples.size / INCREMENT + 1)

        fun computeSubfingerprint(oldest: Int) {
            var bits = 0
            for (cl in 0 until 16) {
                val type = FILTER_TYPE[cl]
                val y = FILTER_Y[cl]
                val h = FILTER_HEIGHT[cl]
                val w = FILTER_WIDTH[cl]
                val value = when (type) {
                    0 -> {
                        val a = area(ring, oldest, 0, y, w, y + h)
                        subtractLog(a, 0.0)
                    }
                    1 -> {
                        val h2 = h / 2
                        val a = area(ring, oldest, 0, y + h2, w, y + h)
                        val b = area(ring, oldest, 0, y, w, y + h2)
                        subtractLog(a, b)
                    }
                    2 -> {
                        val w2 = w / 2
                        val a = area(ring, oldest, w2, y, w, y + h)
                        val b = area(ring, oldest, 0, y, w2, y + h)
                        subtractLog(a, b)
                    }
                    3 -> {
                        val w2 = w / 2
                        val h2 = h / 2
                        val a = area(ring, oldest, 0, y + h2, w2, y + h) +
                            area(ring, oldest, w2, y, w, y + h2)
                        val b = area(ring, oldest, 0, y, w2, y + h2) +
                            area(ring, oldest, w2, y + h2, w, y + h)
                        subtractLog(a, b)
                    }
                    4 -> {
                        val h3 = h / 3
                        val a = area(ring, oldest, 0, y + h3, w, y + 2 * h3)
                        val b = area(ring, oldest, 0, y, w, y + h3) +
                            area(ring, oldest, 0, y + 2 * h3, w, y + h)
                        subtractLog(a, b)
                    }
                    else -> {
                        val w3 = w / 3
                        val a = area(ring, oldest, w3, y, 2 * w3, y + h)
                        val b = area(ring, oldest, 0, y, w3, y + h) +
                            area(ring, oldest, 2 * w3, y, w, y + h)
                        subtractLog(a, b)
                    }
                }
                val q = if (value < QUANT_T1[cl]) {
                    if (value < QUANT_T0[cl]) 0 else 1
                } else {
                    if (value < QUANT_T2[cl]) 2 else 3
                }
                val gray = GRAY[q]
                bits = (bits shl 2) or gray
            }
            result.add(bits)
        }

        fun addRow(row: DoubleArray) {
            row.copyInto(ring[ringPos % MAX_FILTER_WIDTH])
            ringPos++
            totalRows++
            if (totalRows >= MAX_FILTER_WIDTH) {
                var oldest = (ringPos - MAX_FILTER_WIDTH) % MAX_FILTER_WIDTH
                if (oldest < 0) oldest += MAX_FILTER_WIDTH
                computeSubfingerprint(oldest)
            }
        }

        var start = 0
        while (start + FRAME_SIZE <= samples.size) {
            for (i in 0 until FRAME_SIZE) {
                re[i] = samples[start + i] * window[i]
                im[i] = 0.0
            }
            fft(re, im)

            val chroma = DoubleArray(NUM_BANDS)
            for (i in minIndex until maxIndex) {
                val r = re[i]
                val imv = im[i]
                chroma[noteIndex[i]] += r * r + imv * imv
            }

            filterBuffer[filterBufferOffset] = chroma
            filterBufferOffset = (filterBufferOffset + 1) % 8
            if (filterBufferSize >= CHROMA_FILTER_SIZE) {
                val offset = (filterBufferOffset + 8 - CHROMA_FILTER_SIZE) % 8
                val out = DoubleArray(NUM_BANDS)
                for (i in 0 until NUM_BANDS) {
                    var sum = 0.0
                    for (j in 0 until CHROMA_FILTER_SIZE) {
                        sum += filterBuffer[(offset + j) % 8][i] * CHROMA_FILTER[j]
                    }
                    out[i] = sum
                }
                var sumsq = 0.0
                for (v in out) sumsq += v * v
                val norm = if (sumsq > 0.0) sqrt(sumsq) else 0.0
                if (norm < 0.01) {
                    java.util.Arrays.fill(out, 0.0)
                } else {
                    for (i in 0 until NUM_BANDS) out[i] /= norm
                }
                addRow(out)
            } else {
                filterBufferSize++
            }

            start += INCREMENT
        }
        return result.toIntArray()
    }

    private val GRAY = intArrayOf(0, 1, 3, 2)

    private fun area(
        ring: Array<DoubleArray>, oldest: Int,
        r1: Int, c1: Int, r2: Int, c2: Int
    ): Double {
        var sum = 0.0
        for (r in r1 until r2) {
            val row = ring[(oldest + r) % MAX_FILTER_WIDTH]
            for (c in c1 until c2) sum += row[c]
        }
        return sum
    }

    private fun subtractLog(a: Double, b: Double): Double =
        ln((1.0 + a) / (1.0 + b))

    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = FRAME_SIZE
        for (i in 0 until n) {
            val j = bitRev[i]
            if (j > i) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr
                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val half = len shr 1
            val step = n / len
            var i = 0
            while (i < n) {
                var k = 0
                while (k < half) {
                    val tw = k * step
                    val wr = cosTable[tw]
                    val wi = -sinTable[tw]
                    val a = i + k
                    val b = a + half
                    val tr = re[b] * wr - im[b] * wi
                    val ti = re[b] * wi + im[b] * wr
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                    k++
                }
                i += len
            }
            len = len shl 1
        }
    }

    fun encode(fingerprint: IntArray): String {
        val normal = ArrayList<Int>(fingerprint.size * 8)
        val exceptional = ArrayList<Int>(fingerprint.size / 2)

        fun processSub(x0: Long) {
            var x = x0
            var bit = 1
            var lastBit = 0
            while (x != 0L) {
                if ((x and 1L) != 0L) {
                    val value = bit - lastBit
                    if (value >= 7) {
                        normal.add(7)
                        exceptional.add(value - 7)
                    } else {
                        normal.add(value)
                    }
                    lastBit = bit
                }
                x = x ushr 1
                bit++
            }
            normal.add(0)
        }

        if (fingerprint.isNotEmpty()) {
            processSub(fingerprint[0].toLong() and 0xFFFFFFFFL)
            for (i in 1 until fingerprint.size) {
                processSub((fingerprint[i] xor fingerprint[i - 1]).toLong() and 0xFFFFFFFFL)
            }
        }

        val header = byteArrayOf(
            ALGORITHM_TEST2.toByte(),
            ((fingerprint.size shr 16) and 0xFF).toByte(),
            ((fingerprint.size shr 8) and 0xFF).toByte(),
            (fingerprint.size and 0xFF).toByte()
        )
        val packedNormal = packBits(normal, 3)
        val packedExceptional = packBits(exceptional, 5)
        val payload = ByteArray(4 + packedNormal.size + packedExceptional.size)
        header.copyInto(payload, 0)
        packedNormal.copyInto(payload, 4)
        packedExceptional.copyInto(payload, 4 + packedNormal.size)
        return base64UrlNoPad(payload)
    }

    private fun packBits(values: List<Int>, bits: Int): ByteArray {
        val out = ByteArray((values.size * bits + 7) / 8)
        var bitPos = 0
        val mask = (1 shl bits) - 1
        for (v in values) {
            val value = v and mask
            for (b in 0 until bits) {
                if ((value shr b) and 1 != 0) {
                    out[bitPos shr 3] =
                        (out[bitPos shr 3].toInt() or (1 shl (bitPos and 7))).toByte()
                }
                bitPos++
            }
        }
        return out
    }

    private const val B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private fun base64UrlNoPad(data: ByteArray): String {
        val out = StringBuilder((data.size * 4 + 2) / 3)
        var i = 0
        while (i + 3 <= data.size) {
            val s0 = data[i].toInt() and 0xFF
            val s1 = data[i + 1].toInt() and 0xFF
            val s2 = data[i + 2].toInt() and 0xFF
            out.append(B64[(s0 shr 2) and 63])
            out.append(B64[((s0 shl 4) or (s1 shr 4)) and 63])
            out.append(B64[((s1 shl 2) or (s2 shr 6)) and 63])
            out.append(B64[s2 and 63])
            i += 3
        }
        val rem = data.size - i
        if (rem == 2) {
            val s0 = data[i].toInt() and 0xFF
            val s1 = data[i + 1].toInt() and 0xFF
            out.append(B64[(s0 shr 2) and 63])
            out.append(B64[((s0 shl 4) or (s1 shr 4)) and 63])
            out.append(B64[(s1 shl 2) and 63])
        } else if (rem == 1) {
            val s0 = data[i].toInt() and 0xFF
            out.append(B64[(s0 shr 2) and 63])
            out.append(B64[(s0 shl 4) and 63])
        }
        return out.toString()
    }
}
