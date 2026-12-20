package com.musmusik.app

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Persists the lightweight local BPM/key/energy analysis in [MetadataStore]
 * for smart playlists. Analysis is skipped when the same source revision was
 * already analyzed; corrupted/undecodable files are marked attempted so they
 * are not repeatedly decoded on every scan.
 */
object AudioAnalysisService {
    private const val TAG = "AudioAnalysisService"

    fun needsAnalysis(track: ScanTrack, meta: TrackMeta): Boolean {
        if (meta.audioAnalyzedAt > 0L) {
            val sameModified = track.sourceModifiedAt <= 0L ||
                meta.sourceModifiedAt <= 0L || track.sourceModifiedAt == meta.sourceModifiedAt
            val sameSize = track.sourceSize <= 0L ||
                meta.sourceSize <= 0L || track.sourceSize == meta.sourceSize
            if (sameModified && sameSize) return false
        }
        return true
    }

    fun attachAnalysis(meta: TrackMeta, analysis: AudioAnalyzer.AudioAnalysis?): TrackMeta =
        meta.copy(
            bpm = analysis?.bpm?.coerceIn(0, 400) ?: 0,
            musicalKey = analysis?.musicalKey.orEmpty(),
            keyConfidence = analysis?.keyConfidence?.coerceIn(0.0, 1.0) ?: 0.0,
            energy = analysis?.energy?.coerceIn(0.0, 1.0) ?: 0.0,
            audioAnalyzedAt = System.currentTimeMillis()
        )

    fun ensureAnalyzed(context: Context, track: ScanTrack, meta: TrackMeta): TrackMeta {
        if (!needsAnalysis(track, meta)) return meta
        val analysis = try {
            AudioFingerprint.analyze(context, track.uri, track.duration)
        } catch (e: Exception) {
            Log.w(TAG, "Audio analysis failed for ${track.displayName}", e)
            null
        }
        return attachAnalysis(meta, analysis)
    }

    /**
     * Pipeline variant: computes fingerprint + analysis in one decode when
     * possible, and falls back to analysis-only when no fingerprint is needed.
     */
    suspend fun analyzeResult(
        context: Context,
        track: ScanTrack,
        meta: TrackMeta,
        needFingerprint: Boolean,
        key: String
    ): Pair<AudioFingerprint.Result?, TrackMeta> {
        if (!needsAnalysis(track, meta) && (!needFingerprint || key.isBlank())) {
            return null to meta
        }
        val result = withContext(Dispatchers.IO) {
            try {
                if (needFingerprint && key.isNotBlank()) {
                    AudioFingerprint.generate(context, track.uri, track.duration)
                } else {
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Fingerprint generation failed for ${track.displayName}", e)
                null
            }
        }
        var updated = meta
        if (result?.analysis != null) {
            updated = attachAnalysis(updated, result.analysis)
        } else if (needsAnalysis(track, meta)) {
            val analysis = withContext(Dispatchers.IO) {
                try {
                    AudioFingerprint.analyze(context, track.uri, track.duration)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Audio analysis failed for ${track.displayName}", e)
                    null
                }
            }
            updated = attachAnalysis(updated, analysis)
        }
        return result to updated
    }
}
