package com.musmusik.app

/**
 * Deterministic MusicBrainz release scoring.
 *
 * Preference order: Album > EP > Single > Compilation > Live, with official
 * releases preferred over promotion/bootleg/pseudo releases, and earlier
 * official album release dates preferred within the same class.
 */
object ReleaseSelector {

    data class ReleaseInfo(
        val id: String = "",
        /** MusicBrainz release-group id when known. */
        val releaseGroupId: String = "",
        val title: String = "",
        val status: String = "",
        val date: String = "",
        val country: String = "",
        val primaryType: String = "",
        val secondaryTypes: List<String> = emptyList(),
        val firstReleaseDate: String = "",
        val trackCount: Int = 0
    ) {
        val editionYear: Int get() = parseYear(date)
        val originalYear: Int get() = parseYear(firstReleaseDate)
        val kind: ReleaseType get() = ReleaseSelector.kindOf(primaryType, secondaryTypes)
    }

    // Spacing is intentionally much larger than the status/date adjustments
    // so the primary preference Album > EP > Single > Compilation > Live is
    // never overridden by a status or release-date bonus.
    private val typeBase: Map<ReleaseType, Double> = mapOf(
        ReleaseType.ALBUM to 50_000.0,
        ReleaseType.EP to 40_000.0,
        ReleaseType.SINGLE to 30_000.0,
        ReleaseType.SOUNDTRACK to 25_000.0,
        ReleaseType.COMPILATION to 20_000.0,
        ReleaseType.LIVE to 10_000.0,
        ReleaseType.REMIX to 5_000.0,
        ReleaseType.UNKNOWN to 0.0
    )

    fun parseYear(date: String?): Int {
        val s = date.orEmpty().trim()
        if (s.length < 4) return 0
        val y = s.substring(0, 4).toIntOrNull() ?: return 0
        return if (y in 1850..2100) y else 0
    }

    fun kindOf(primaryType: String?, secondaryTypes: List<String>?): ReleaseType {
        val secondary = secondaryTypes.orEmpty().joinToString(" ").lowercase()
        if (secondary.isNotBlank()) {
            if (secondary.contains("live")) return ReleaseType.LIVE
            if (secondary.contains("compilation")) return ReleaseType.COMPILATION
            if (secondary.contains("soundtrack")) return ReleaseType.SOUNDTRACK
            if (secondary.contains("remix")) return ReleaseType.REMIX
        }
        val primary = primaryType.orEmpty().trim().lowercase()
        return when {
            primary == "album" -> ReleaseType.ALBUM
            primary == "ep" -> ReleaseType.EP
            primary == "single" -> ReleaseType.SINGLE
            primary == "compilation" -> ReleaseType.COMPILATION
            primary == "live" -> ReleaseType.LIVE
            primary == "soundtrack" -> ReleaseType.SOUNDTRACK
            primary == "remix" -> ReleaseType.REMIX
            else -> ReleaseType.fromRaw(primary)
        }
    }

    fun typePriority(kind: ReleaseType): Int = when (kind) {
        ReleaseType.ALBUM -> 8
        ReleaseType.EP -> 7
        ReleaseType.SINGLE -> 6
        ReleaseType.SOUNDTRACK -> 5
        ReleaseType.COMPILATION -> 4
        ReleaseType.LIVE -> 3
        ReleaseType.REMIX -> 2
        ReleaseType.UNKNOWN -> 1
    }

    fun isOfficial(status: String?): Boolean =
        status.orEmpty().trim().equals("official", ignoreCase = true)

    fun statusBonus(status: String?): Double {
        val s = status.orEmpty().trim().lowercase()
        return when {
            s == "official" -> 3_000.0
            s == "promotion" -> 500.0
            s == "bootleg" -> -2_000.0
            s.contains("pseudo") -> -500.0
            s.isBlank() -> 0.0
            else -> -100.0
        }
    }

    fun score(release: ReleaseInfo): Double {
        val kind = release.kind
        val base = typeBase[kind] ?: 0.0
        val status = statusBonus(release.status)
        val year = release.originalYear.takeIf { it > 0 } ?: release.editionYear
        // Earlier release dates score slightly higher; the type/status weights
        // are much larger so date only breaks ties within the same class.
        val dateBonus = if (year in 1850..2100) (2100 - year) * 0.5 else 0.0
        val hasDateBonus = if (year in 1850..2100) 5.0 else 0.0
        // Prefer the album release that is itself an official album release
        // date, not a late reissue of a release group.
        val officialAlbumDateBonus = if (kind == ReleaseType.ALBUM && isOfficial(release.status) &&
            release.editionYear in 1850..2100
        ) {
            (2100 - release.editionYear) * 0.1
        } else 0.0
        return base + status + dateBonus + hasDateBonus + officialAlbumDateBonus
    }

    fun selectBest(releases: List<ReleaseInfo>): ReleaseInfo? {
        if (releases.isEmpty()) return null
        return releases.filter { it.id.isNotBlank() || it.title.isNotBlank() }
            .maxWithOrNull(
                compareBy<ReleaseInfo> { score(it) }
                    .thenBy { typePriority(it.kind) }
                    .thenByDescending { it.originalYear.takeIf { y -> y > 0 } ?: 0 }
                    .thenByDescending { it.editionYear }
                    .thenByDescending { it.id }
            )
    }

    fun describe(release: ReleaseInfo): String {
        val year = release.originalYear.takeIf { it > 0 } ?: release.editionYear
        return "type=${release.kind.value}, status=${release.status.ifBlank { "unknown" }}, " +
            "year=${year.takeIf { it > 0 } ?: "unknown"}, score=${"%.1f".format(score(release))}"
    }
}
