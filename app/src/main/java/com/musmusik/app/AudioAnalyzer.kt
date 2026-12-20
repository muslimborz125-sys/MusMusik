package com.musmusik.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lightweight local audio analysis for smart playlists.
 *
 * Pure Kotlin over 16-bit mono PCM (no Android/network dependency):
 *  - BPM: spectral-flux onset envelope + autocorrelation with a tempo prior;
 *  - key: 12-bin chroma from FFT frames correlated against Krumhansl major /
 *    minor profiles (short notation such as "Am", "C#");
 *  - energy: RMS level mapped from -45..0 dBFS to 0..1.
 *
 * The analyzer is deliberately approximate and resilient: silence or corrupt
 * input returns zero/empty values instead of throwing.
 */
object AudioAnalyzer {

    private const val TARGET_RATE = 11025
    private const val MAX_ANALYSIS_SECONDS = 30
    private const val FLUX_FRAME = 512
    private const val FLUX_HOP = 128
    private const val KEY_FRAME = 4096

    private val rootNames = arrayOf(
        "C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"
    )
    private val majorProfile = doubleArrayOf(
        6.35, 2.23, 3.48, 2.33, 4.38, 4.09,
        2.52, 5.19, 2.39, 3.66, 2.29, 2.88
    )
    private val minorProfile = doubleArrayOf(
        6.33, 2.68, 3.52, 5.38, 2.60, 3.53,
        2.54, 4.75, 3.98, 2.69, 3.34, 3.17
    )

    data class AudioAnalysis(
        val bpm: Int = 0,
        val musicalKey: String = "",
        val keyConfidence: Double = 0.0,
        val energy: Double = 0.0
    )

    fun analyze(pcm: ShortArray, sampleRate: Int): AudioAnalysis? {
        if (pcm.isEmpty() || sampleRate <= 0) return null
        val minSamples = max(1, sampleRate / 3)
        if (pcm.size < minSamples) return null
        return try {
            val energy = computeEnergy(pcm)
            val mono = resample(pcm, sampleRate, TARGET_RATE)
            if (mono.isEmpty()) return null
            val bpm = estimateBpm(mono, TARGET_RATE)
            val (key, keyConfidence) = estimateKey(mono, TARGET_RATE)
            AudioAnalysis(
                bpm = bpm,
                musicalKey = key,
                keyConfidence = (keyConfidence.coerceIn(0.0, 1.0) * 1000.0).roundToInt() / 1000.0,
                energy = (energy * 1000.0).roundToInt() / 1000.0
            )
        } catch (e: Throwable) {
            null
        }
    }

    private fun computeEnergy(pcm: ShortArray): Double {
        var sum = 0.0
        var count = 0
        val step = max(1, pcm.size / 200_000)
        var i = 0
        while (i < pcm.size) {
            val v = pcm[i] / 32768.0
            sum += v * v
            count++
            i += step
        }
        if (count == 0) return 0.0
        val rms = sqrt(sum / count)
        val db = 20.0 * kotlin.math.log10(max(rms, 1e-6))
        return ((db + 45.0) / 45.0).coerceIn(0.0, 1.0)
    }

    private fun resample(pcm: ShortArray, fromRate: Int, toRate: Int): DoubleArray {
        val maxIn = minOf(pcm.size.toLong(), fromRate.toLong() * MAX_ANALYSIS_SECONDS).toInt()
        if (maxIn <= 0) return DoubleArray(0)
        if (fromRate == toRate) {
            return DoubleArray(maxIn) { pcm[it] / 32768.0 }
        }
        val ratio = fromRate.toDouble() / toRate.toDouble()
        val outLen = (maxIn / ratio).toInt().coerceAtLeast(1)
        val out = DoubleArray(outLen)
        for (i in 0 until outLen) {
            val pos = i * ratio
            val idx = pos.toInt()
            val frac = pos - idx
            val a = pcm[idx.coerceAtMost(maxIn - 1)] / 32768.0
            val b = pcm[(idx + 1).coerceAtMost(maxIn - 1)] / 32768.0
            out[i] = a + (b - a) * frac
        }
        return out
    }

    private fun hann(n: Int): DoubleArray = DoubleArray(n) {
        0.5 - 0.5 * cos(2.0 * PI * it / (n - 1))
    }

    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wRe = cos(ang)
            val wIm = sin(ang)
            var i = 0
            while (i < n) {
                var curRe = 1.0
                var curIm = 0.0
                val half = len / 2
                for (k in 0 until half) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + half] * curRe - im[i + k + half] * curIm
                    val vIm = re[i + k + half] * curIm + im[i + k + half] * curRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + half] = uRe - vRe
                    im[i + k + half] = uIm - vIm
                    val nextRe = curRe * wRe - curIm * wIm
                    curIm = curRe * wIm + curIm * wRe
                    curRe = nextRe
                }
                i += len
            }
            len = len shl 1
        }
    }

    private fun estimateBpm(mono: DoubleArray, rate: Int): Int {
        if (mono.size < rate) return 0
        val frames = ((mono.size - FLUX_FRAME) / FLUX_HOP) + 1
        if (frames < 16) return 0
        val window = hann(FLUX_FRAME)
        val prevMag = DoubleArray(FLUX_FRAME / 2)
        val onset = DoubleArray(frames)
        val re = DoubleArray(FLUX_FRAME)
        val im = DoubleArray(FLUX_FRAME)
        var maxFlux = 0.0
        for (f in 0 until frames) {
            val start = f * FLUX_HOP
            for (i in 0 until FLUX_FRAME) {
                re[i] = mono.getOrElse(start + i) { 0.0 } * window[i]
                im[i] = 0.0
            }
            fft(re, im)
            var flux = 0.0
            for (k in 1 until FLUX_FRAME / 2) {
                val mag = sqrt(re[k] * re[k] + im[k] * im[k])
                val diff = mag - prevMag[k]
                if (diff > 0.0) flux += diff
                prevMag[k] = mag
            }
            onset[f] = flux
            if (flux > maxFlux) maxFlux = flux
        }
        if (maxFlux <= 1e-9) return 0
        val mean = onset.average()
        if (mean <= 1e-9) return 0
        // Remove the slow average so sustained loudness doesn't dominate.
        for (i in onset.indices) onset[i] = max(0.0, onset[i] - mean * 0.35)
        var energy = 0.0
        for (v in onset) energy += v * v
        if (energy <= 1e-12) return 0

        val frameRate = rate.toDouble() / FLUX_HOP.toDouble()
        val minLag = floor(frameRate * 60.0 / 200.0).toInt().coerceAtLeast(2)
        val maxLag = (frameRate * 60.0 / 60.0).toInt().coerceAtMost(onset.size / 2)
        if (maxLag <= minLag) return 0

        fun corr(lag: Int): Double {
            if (lag <= 0 || lag >= onset.size) return 0.0
            var num = 0.0
            var a = 0.0
            var b = 0.0
            val n = onset.size - lag
            for (i in 0 until n) {
                val x = onset[i]
                val y = onset[i + lag]
                num += x * y
                a += x * x
                b += y * y
            }
            val den = sqrt(a * b)
            return if (den > 1e-12) num / den else 0.0
        }

        var bestLag = 0
        var bestScore = 0.0
        var bestCorr = 0.0
        for (lag in minLag..maxLag) {
            val c = corr(lag)
            val bpm = 60.0 * frameRate / lag
            // Soft tempo prior around 115 BPM to resolve 60/120/240 ambiguity.
            val prior = exp(-0.5 * (ln(bpm / 115.0) / 0.55) * (ln(bpm / 115.0) / 0.55))
            val score = c * (0.72 + 0.28 * prior)
            if (score > bestScore) {
                bestScore = score
                bestLag = lag
                bestCorr = c
            }
        }
        if (bestLag <= 0 || bestCorr < 0.08) return 0
        var bpm = 60.0 * frameRate / bestLag
        // Octave check: a strong double-time correlation means the picked lag
        // was the half-tempo pulse.
        val doubleLag = bestLag / 2
        if (doubleLag >= minLag && bpm < 75.0 && corr(doubleLag) > bestCorr * 0.9) {
            bpm *= 2.0
        }
        if (bpm !in 40.0..220.0) return 0
        return bpm.roundToInt()
    }

    private fun estimateKey(mono: DoubleArray, rate: Int): Pair<String, Double> {
        if (mono.size < KEY_FRAME) return "" to 0.0
        val window = hann(KEY_FRAME)
        val chroma = DoubleArray(12)
        val re = DoubleArray(KEY_FRAME)
        val im = DoubleArray(KEY_FRAME)
        // Overlap by half a frame for more stable chroma.
        val hop = KEY_FRAME / 2
        var framesUsed = 0
        var start = 0
        while (start + KEY_FRAME <= mono.size) {
            var rms = 0.0
            for (i in 0 until KEY_FRAME) {
                val v = mono[start + i]
                rms += v * v
            }
            rms = sqrt(rms / KEY_FRAME)
            if (rms < 0.001) {
                start += hop
                continue
            }
            for (i in 0 until KEY_FRAME) {
                re[i] = mono[start + i] * window[i]
                im[i] = 0.0
            }
            fft(re, im)
            val maxBin = (KEY_FRAME / 2) - 1
            for (k in 1..maxBin) {
                val freq = k.toDouble() * rate / KEY_FRAME
                if (freq < 55.0 || freq > 2000.0) continue
                val mag = sqrt(re[k] * re[k] + im[k] * im[k])
                if (mag < 1e-9) continue
                val midi = 69.0 + 12.0 * log2(freq / 440.0)
                val pc = ((midi.roundToInt() % 12) + 12) % 12
                chroma[pc] += mag
            }
            framesUsed++
            start += hop
        }
        if (framesUsed == 0) return "" to 0.0
        val total = chroma.sum()
        if (total <= 1e-9) return "" to 0.0
        var bestRoot = 0
        var bestMinor = false
        var bestCorr = -2.0
        for (root in 0 until 12) {
            val rotated = DoubleArray(12) { chroma[(root + it) % 12] }
            val majorCorr = pearson(rotated, majorProfile)
            val minorCorr = pearson(rotated, minorProfile)
            if (majorCorr > bestCorr) {
                bestCorr = majorCorr
                bestRoot = root
                bestMinor = false
            }
            if (minorCorr > bestCorr) {
                bestCorr = minorCorr
                bestRoot = root
                bestMinor = true
            }
        }
        if (bestCorr <= 0.0) return "" to 0.0
        val name = rootNames[bestRoot] + if (bestMinor) "m" else ""
        return name to bestCorr
    }

    private fun pearson(a: DoubleArray, b: DoubleArray): Double {
        val n = minOf(a.size, b.size)
        if (n == 0) return 0.0
        var ma = 0.0
        var mb = 0.0
        for (i in 0 until n) {
            ma += a[i]
            mb += b[i]
        }
        ma /= n
        mb /= n
        var num = 0.0
        var da = 0.0
        var db = 0.0
        for (i in 0 until n) {
            val x = a[i] - ma
            val y = b[i] - mb
            num += x * y
            da += x * x
            db += y * y
        }
        val den = sqrt(da * db)
        return if (den > 1e-12) num / den else 0.0
    }

    /** Human-readable helpers used by smart playlist rules. */
    fun energyLabel(energy: Double): String = when {
        energy >= 0.72 -> "high"
        energy >= 0.42 -> "medium"
        energy > 0.0 -> "low"
        else -> "unknown"
    }

    fun isHighEnergy(energy: Double): Boolean = energy >= 0.72
    fun isLowEnergy(energy: Double): Boolean = energy > 0.0 && energy < 0.42
}
