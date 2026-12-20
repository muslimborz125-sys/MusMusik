package com.musmusik.app

/**
 * Pure smart-playlist rules based on the locally analyzed BPM/key/energy
 * metadata persisted in [MetadataStore].
 */
object SmartPlaylists {

    fun isEnergetic(meta: TrackMeta?): Boolean {
        if (meta == null) return false
        return AudioAnalyzer.isHighEnergy(meta.energy) ||
            (meta.bpm in 118..190 && meta.energy >= 0.35)
    }

    fun isCalm(meta: TrackMeta?): Boolean {
        if (meta == null) return false
        return AudioAnalyzer.isLowEnergy(meta.energy) ||
            (meta.bpm in 50..105 && meta.energy > 0.0 && meta.energy < 0.55)
    }

    fun isWorkout(meta: TrackMeta?): Boolean {
        if (meta == null) return false
        return meta.bpm in 120..185 && meta.energy >= 0.45
    }

    fun energeticUris(
        uris: List<String>,
        metaProvider: (String) -> TrackMeta?
    ): List<String> = uris.filter { isEnergetic(metaProvider(it)) }
        .sortedByDescending { metaProvider(it)?.energy ?: 0.0 }

    fun calmUris(
        uris: List<String>,
        metaProvider: (String) -> TrackMeta?
    ): List<String> = uris.filter { isCalm(metaProvider(it)) }
        .sortedBy { metaProvider(it)?.bpm ?: 0 }

    fun workoutUris(
        uris: List<String>,
        metaProvider: (String) -> TrackMeta?
    ): List<String> = uris.filter { isWorkout(metaProvider(it)) }
        .sortedByDescending { metaProvider(it)?.bpm ?: 0 }
}
