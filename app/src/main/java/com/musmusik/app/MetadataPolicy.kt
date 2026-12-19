package com.musmusik.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Deterministic metadata decision policy: version-aware candidate ranking,
 * album/release-type resolution, original-vs-edition year selection and genre
 * voting. No network or Android dependency, so all rules are unit-testable.
 */
object MetadataPolicy {

    const val FLAG_REMIX = "remix"
    const val FLAG_LIVE = "live"
    const val FLAG_ACOUSTIC = "acoustic"
    const val FLAG_SPED_UP = "sped_up"
    const val FLAG_SLOWED = "slowed"
    const val FLAG_RADIO_EDIT = "radio_edit"
    const val FLAG_EXTENDED = "extended"
    const val FLAG_INSTRUMENTAL = "instrumental"
    const val FLAG_COVER = "cover"
    const val FLAG_KARAOKE = "karaoke"
    const val FLAG_REMASTER = "remaster"
    const val FLAG_EDIT = "edit"
    const val FLAG_DEMO = "demo"

    private val allVariantFlags = setOf(
        FLAG_REMIX, FLAG_LIVE, FLAG_ACOUSTIC, FLAG_SPED_UP, FLAG_SLOWED,
        FLAG_RADIO_EDIT, FLAG_EXTENDED, FLAG_INSTRUMENTAL, FLAG_COVER,
        FLAG_KARAOKE, FLAG_EDIT, FLAG_DEMO
    )

    private val versionNoiseTokens = setOf(
        "remix", "rmx", "mix", "live", "acoustic", "unplugged", "sped", "speed",
        "slowed", "reverb", "nightcore", "radio", "edit", "extended", "version",
        "instrumental", "karaoke", "cover", "tribute", "remaster", "remastered",
        "original", "single", "album", "club", "demo", "mono", "stereo", "bonus",
        "dj", "prod", "feat", "ft", "by", "the"
    )

    data class VersionProfile(
        val baseTitle: String,
        val flags: Set<String>,
        val qualifierTokens: Set<String>,
        val rawTitle: String
    ) {
        val variantFlags: Set<String>
            get() = flags.filterTo(LinkedHashSet()) { it in allVariantFlags }
        val isVersioned: Boolean
            get() = variantFlags.isNotEmpty()
    }

    private val bracketContent = safeRegex(
        "\\(([^)]*)\\)|\\[([^\\]]*)\\]|\\{([^}]*)\\}"
    )
    private val remasterYearSuffix = safeRegex(
        "(?iu)\\b(?:19[5-9]\\d|20[0-2]\\d)\\s*(?:remaster(?:ed)?|digital remaster|re-master)\\b"
    )

    private fun flagPatterns(flag: String): Regex = when (flag) {
        FLAG_REMIX -> Regex("(?iu)\\b(?:remix|rmx|bootleg\\s+mix|club\\s+mix|dub\\s+mix|mashup|mash-up|rework|flip)\\b")
        FLAG_LIVE -> Regex("(?iu)\\b(?:live|concert|in\\s+concert|unplugged\\s+live|live\\s+at|live\\s+from)\\b")
        FLAG_ACOUSTIC -> Regex("(?iu)\\b(?:acoustic|unplugged)\\b")
        FLAG_SPED_UP -> Regex("(?iu)\\b(?:sped\\s*up|speed\\s*up|sped-up|nightcore|accelerated|fast\\s+version)\\b")
        FLAG_SLOWED -> Regex("(?iu)\\b(?:slowed|slow\\s+version|slowed\\s*\\+?\\s*reverb)\\b")
        FLAG_RADIO_EDIT -> Regex("(?iu)\\b(?:radio\\s+edit|radio\\s+version|single\\s+edit|radio\\s+mix)\\b")
        FLAG_EXTENDED -> Regex("(?iu)\\b(?:extended(?:\\s+(?:mix|version|edit))?|club\\s+version|long\\s+version)\\b")
        FLAG_INSTRUMENTAL -> Regex("(?iu)(?<![\\p{L}])(?:instrumental|минус(?:овка)?|backing\\s+track|minus\\s+one)(?![\\p{L}])")
        FLAG_COVER -> Regex("(?iu)\\b(?:cover|tribute|in\\s+the\\s+style\\s+of|made\\s+famous\\s+by)\\b")
        FLAG_KARAOKE -> Regex("(?iu)(?<![\\p{L}])(?:karaoke|караоке)(?![\\p{L}])")
        FLAG_REMASTER -> Regex("(?iu)\\b(?:remaster(?:ed)?|re-master(?:ed)?)\\b")
        FLAG_EDIT -> Regex("(?iu)\\b(?:edit|short\\s+edit|single\\s+version|album\\s+version|original\\s+mix)\\b")
        FLAG_DEMO -> Regex("(?iu)\\b(?:demo|demo\\s+version|early\\s+version)\\b")
        else -> Regex("(?!)")
    }

    /**
     * Extracts version semantics without destroying the original text. This is
     * deliberately separate from TrackMatcher.normalize(), which strips
     * bracketed qualifiers for fuzzy title comparison.
     */
    fun versionProfile(vararg values: String?): VersionProfile {
        val parts = values.filterNotNull().filter { it.isNotBlank() }
        val raw = parts.joinToString(" ")
        // The base title is derived from the track title only. Context/album
        // values may carry version flags (Live/Remix), but must not be appended
        // to the title or every catalog candidate would fail title matching.
        val titleRaw = parts.firstOrNull().orEmpty()
        val flags = LinkedHashSet<String>()
        for (flag in listOf(
            FLAG_REMIX, FLAG_LIVE, FLAG_ACOUSTIC, FLAG_SPED_UP, FLAG_SLOWED,
            FLAG_RADIO_EDIT, FLAG_EXTENDED, FLAG_INSTRUMENTAL, FLAG_COVER,
            FLAG_KARAOKE, FLAG_REMASTER, FLAG_EDIT, FLAG_DEMO
        )) {
            if (flagPatterns(flag).containsMatchIn(raw)) flags.add(flag)
        }
        // "Original mix" / "album version" were matched by FLAG_EDIT above;
        // they are not remixes and should not be treated as an altered version.
        val originalMix = Regex("(?iu)\\b(?:original\\s+(?:mix|version)|album\\s+version)\\b")
        if (originalMix.containsMatchIn(raw) && !Regex("(?iu)\\bremix\\b").containsMatchIn(raw)) {
            flags.remove(FLAG_EDIT)
        }
        // Nightcore is a sped-up variant; karaoke is an instrumental variant.
        if (flagPatterns(FLAG_SPED_UP).containsMatchIn(raw) && Regex("(?iu)nightcore").containsMatchIn(raw)) {
            flags.add(FLAG_SPED_UP)
        }
        if (flags.contains(FLAG_KARAOKE)) flags.add(FLAG_INSTRUMENTAL)

        val qualifierTokens = LinkedHashSet<String>()
        for (m in bracketContent.findAll(titleRaw)) {
            val inside = (m.groupValues[1].ifBlank { m.groupValues[2].ifBlank { m.groupValues[3] } })
            if (flagPatterns(FLAG_REMASTER).containsMatchIn(inside)) {
                // Keep remaster year out of the base title; qualifier tokens are
                // only used for identifying a specific remixer/version.
            }
            for (tok in TrackMatcher.normalize(inside).split(' ')) {
                if (tok.isNotBlank() && tok !in versionNoiseTokens && tok.length >= 2) {
                    qualifierTokens.add(tok)
                }
            }
        }
        // Qualifier after a dash/tail like "Song - DJ X Remix".
        val dashTail = Regex("\\s[-–—]\\s(.+)$").find(titleRaw)?.groupValues?.getOrNull(1).orEmpty()
        if (dashTail.isNotBlank() && (
                flags.any { flagPatterns(it).containsMatchIn(dashTail) }
                )
        ) {
            for (tok in TrackMatcher.normalize(dashTail).split(' ')) {
                if (tok.isNotBlank() && tok !in versionNoiseTokens && tok.length >= 2) {
                    qualifierTokens.add(tok)
                }
            }
        }

        var cleaned = titleRaw
        cleaned = remasterYearSuffix.replace(cleaned, " ")
        // Remove bracketed segments that carry version qualifiers (or all
        // fully-bracketed descriptors for the base-title comparison).
        cleaned = bracketContent.replace(cleaned) { m ->
            val inside = m.value
            if (flagPatterns(FLAG_REMASTER).containsMatchIn(inside) ||
                flagPatterns(FLAG_SPED_UP).containsMatchIn(inside) ||
                flagPatterns(FLAG_SLOWED).containsMatchIn(inside) ||
                flagPatterns(FLAG_LIVE).containsMatchIn(inside) ||
                flagPatterns(FLAG_REMIX).containsMatchIn(inside) ||
                flagPatterns(FLAG_ACOUSTIC).containsMatchIn(inside) ||
                flagPatterns(FLAG_RADIO_EDIT).containsMatchIn(inside) ||
                flagPatterns(FLAG_EXTENDED).containsMatchIn(inside) ||
                flagPatterns(FLAG_INSTRUMENTAL).containsMatchIn(inside) ||
                flagPatterns(FLAG_COVER).containsMatchIn(inside) ||
                flagPatterns(FLAG_KARAOKE).containsMatchIn(inside)
            ) " " else inside
        }
        // Remove trailing "- Live", "- Remix", etc. from the base title.
        val tailParts = cleaned.split(Regex("\\s+[-–—]\\s+"))
        if (tailParts.size > 1) {
            val last = tailParts.last()
            if (flags.any { flagPatterns(it).containsMatchIn(last) } ||
                Regex("(?iu)\\b(?:remaster(?:ed)?|live|remix|acoustic|slowed|sped\\s*up)\\b").containsMatchIn(last)
            ) {
                cleaned = tailParts.dropLast(1).joinToString(" - ")
            }
        }
        val base = TrackMatcher.normalize(cleaned)
        return VersionProfile(
            baseTitle = base,
            flags = flags.toSet(),
            qualifierTokens = qualifierTokens.toSet(),
            rawTitle = raw
        )
    }

    data class VersionMatch(
        val compatible: Boolean,
        val score: Double,
        val reason: String = ""
    )

    fun versionCompatibility(query: VersionProfile, candidate: VersionProfile): VersionMatch {
        val q = query.variantFlags
        val c = candidate.variantFlags
        // Live and acoustic are different versions; unplugged is acoustic.
        if (q.isNotEmpty()) {
            val missing = q.filter { it !in c }
            if (missing.isNotEmpty()) {
                return VersionMatch(false, 0.0, "missing_version:${missing.joinToString(",")}")
            }
            val extra = c.filter { it !in q }
            // A concrete remix/edit does not match a different extended/edit version.
            if (extra.isNotEmpty()) {
                return VersionMatch(false, 0.0, "different_version:${extra.joinToString(",")}")
            }
            // Specific remixer check: "Song (DJ X Remix)" must not match
            // "Song (DJ Y Remix)".
            if (q.contains(FLAG_REMIX) && query.qualifierTokens.isNotEmpty() &&
                candidate.qualifierTokens.isNotEmpty()
            ) {
                val overlap = query.qualifierTokens.intersect(candidate.qualifierTokens)
                if (overlap.isEmpty()) {
                    return VersionMatch(false, 0.0, "different_remixer")
                }
            }
            var score = 1.0
            if (q.contains(FLAG_REMIX) && query.qualifierTokens.isNotEmpty() &&
                candidate.qualifierTokens.isEmpty()
            ) score -= 0.15
            return VersionMatch(true, score.coerceAtLeast(0.0))
        }
        // Studio/original query: reject remix/live/acoustic/sped-up/slowed/
        // cover/karaoke/instrumental/radio-edit/extended/demo candidates.
        val strongExtras = c - setOf()
        if (strongExtras.isNotEmpty()) {
            return VersionMatch(false, 0.0, "candidate_is_${strongExtras.joinToString(",")}")
        }
        // A remaster is an edition of the same studio recording; allowed but
        // slightly less preferable than an unmarked edition.
        val remasterPenalty = if (candidate.flags.contains(FLAG_REMASTER)) 0.08 else 0.0
        return VersionMatch(true, (1.0 - remasterPenalty).coerceIn(0.0, 1.0))
    }

    private val compilationTitle = safeRegex(
        "(?iu)(?:\\b(?:compilation|collection|playlist|anthology|greatest\\s+hits|" +
            "best\\s+of|very\\s+best|essential|various\\s+artists|hits)\\b|" +
            "сборник|лучшие\\s+песни|лучших\\s+песен|хиты)"
    )

    private fun isCompilationAlbumName(album: String): Boolean {
        if (album.isBlank()) return false
        if (compilationTitle.containsMatchIn(album.lowercase())) return true
        // "Covers" / "Tribute" collections are compilations, but a remaster is
        // an edition of a regular album and must not be mislabeled as one.
        return Regex("(?iu)\\b(?:covers?|tribute)\\b").containsMatchIn(album.lowercase())
    }

    private fun resolveReleaseKind(candidate: Candidate): ReleaseType {
        val album = candidate.album.trim()
        val lowerAlbum = album.lowercase()
        // Explicit secondary types (e.g. Album + Compilation) are more specific
        // than the primary type, so check them before the primary type.
        val secondary = candidate.secondaryTypes.joinToString(" ").lowercase()
        if (secondary.isNotBlank()) {
            val sec = ReleaseType.fromRaw(secondary)
            if (sec != ReleaseType.UNKNOWN) return sec
        }
        if (album.isNotBlank()) {
            if (isCompilationAlbumName(album)) return ReleaseType.COMPILATION
            if (Regex("(?iu)(?<![\\p{L}])(?:live|концерт|unplugged)(?![\\p{L}])").containsMatchIn(lowerAlbum)) {
                return ReleaseType.LIVE
            }
            if (Regex("(?iu)(?<![\\p{L}])(?:soundtrack|ost|саундтрек)(?![\\p{L}])").containsMatchIn(lowerAlbum)) {
                return ReleaseType.SOUNDTRACK
            }
            if (Regex("(?iu)(?:(?<![\\p{L}])ep(?![\\p{L}])|\\s-\\s*ep(?![\\p{L}])|\\(ep\\)|мини-альбом)").containsMatchIn(lowerAlbum)) {
                return ReleaseType.EP
            }
            if (Regex("(?iu)\\bremix(?:es)?\\b").containsMatchIn(lowerAlbum)) {
                return ReleaseType.REMIX
            }
        }
        val explicit = ReleaseType.fromRaw(candidate.releaseType)
        if (explicit != ReleaseType.UNKNOWN) return explicit
        if (candidate.trackCount == 1) return ReleaseType.SINGLE
        if (album.isBlank()) return ReleaseType.UNKNOWN
        // A catalog release whose name equals the track title is almost always
        // the single release, not a fabricated album placeholder.
        if (TrackMatcher.normalize(album) == TrackMatcher.normalize(candidate.title) &&
            TrackMatcher.normalize(album).isNotBlank()
        ) return ReleaseType.SINGLE
        return ReleaseType.ALBUM
    }

    fun classifyReleaseType(candidate: Candidate?): ReleaseType =
        if (candidate == null) ReleaseType.UNKNOWN else resolveReleaseKind(candidate)

    data class RankedCandidate(
        val candidate: Candidate,
        val score: Double,
        val titleScore: Double,
        val artistScore: Double,
        val durationScore: Double,
        val versionScore: Double,
        val releasePenalty: Double,
        val acceptable: Boolean,
        val rejectReason: String = ""
    )

    private fun durationScore(fileMs: Long, candMs: Long): Pair<Double, Boolean> {
        if (candMs <= 0L) return 0.55 to true
        if (fileMs <= 0L) return 0.70 to true
        val diff = abs(fileMs - candMs)
        if (diff > TrackMatcher.MAX_DURATION_DIFF_MS) return 0.0 to false
        return (1.0 - (diff.toDouble() / TrackMatcher.MAX_DURATION_DIFF_MS) * 0.6).coerceIn(0.0, 1.0) to true
    }

    private fun baseTitleSimilarity(queryBase: String, candidateBase: String): Double {
        if (queryBase.isBlank() || candidateBase.isBlank()) return 0.0
        if (queryBase == candidateBase) return 1.0
        val maxLen = max(queryBase.length, candidateBase.length)
        val lev = 1.0 - TrackMatcher.levenshtein(queryBase, candidateBase).toDouble() / maxLen
        val a = queryBase.split(' ').filter { it.isNotBlank() }
        val b = candidateBase.split(' ').filter { it.isNotBlank() }
        val token = if (a.isEmpty() || b.isEmpty()) 0.0 else {
            val ca = a.toSet()
            val cb = b.toSet()
            val common = ca.count { it in cb }
            common.toDouble() / max(ca.size, cb.size)
        }
        return max(lev, token).coerceIn(0.0, 1.0)
    }

    private fun artistScore(queryArtist: String, candidateArtist: String): Pair<Double, Boolean> {
        if (queryArtist.isBlank()) return 0.82 to true
        if (candidateArtist.isBlank()) return 0.0 to false
        val nq = TrackMatcher.normalize(queryArtist)
        val nc = TrackMatcher.normalize(candidateArtist)
        if (nq.isBlank() || nc.isBlank()) return 0.0 to false
        if (nq == nc) return 1.0 to true
        val matched = TrackMatcher.artistMatches(nq, nc)
        val sim = TrackMatcher.similarity(nq, nc)
        if (matched) return max(sim, 0.85) to true
        return sim to false
    }

    /**
     * Ranks real catalog candidates. Popularity is not used; duration, exact
     * title base, artist match, version compatibility and release kind decide.
     */
    fun rankCandidates(
        queryTitle: String,
        queryArtist: String,
        durationMs: Long,
        candidates: List<Candidate>,
        queryContext: String = "",
        albumHint: String = ""
    ): List<RankedCandidate> {
        if (queryTitle.isBlank()) return emptyList()
        val qProfile = versionProfile(queryTitle, queryContext)
        if (qProfile.baseTitle.isBlank()) return emptyList()
        val hintNorm = TrackMatcher.normalize(albumHint)
        val out = ArrayList<RankedCandidate>(candidates.size)
        for (c in candidates) {
            if (c.title.isBlank()) {
                out.add(RankedCandidate(c, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, false, "blank_title"))
                continue
            }
            val releaseType = classifyReleaseType(c)
            val cProfile = versionProfile(
                c.title,
                c.album,
                if (releaseType == ReleaseType.LIVE) "Live" else "",
                if (releaseType == ReleaseType.REMIX) "Remix" else ""
            )
            val titleSim = baseTitleSimilarity(qProfile.baseTitle, cProfile.baseTitle)
            val titleOk = TrackMatcher.titleMatches(qProfile.baseTitle, cProfile.baseTitle) ||
                titleSim >= 0.75 ||
                (TrackMatcher.bagOfWordsSimilarity(qProfile.baseTitle, cProfile.baseTitle) >= 0.80 &&
                    qProfile.baseTitle.length >= 3)
            val (aScore, artistOk) = artistScore(queryArtist, c.artist)
            val (dScore, durationOk) = durationScore(durationMs, c.durationMs)
            val vm = versionCompatibility(qProfile, cProfile)
            var penalty = 0.0
            if (releaseType == ReleaseType.COMPILATION) penalty += 0.28
            if (releaseType == ReleaseType.LIVE && qProfile.flags.contains(FLAG_LIVE)) penalty += 0.0
            if (releaseType == ReleaseType.LIVE && !qProfile.flags.contains(FLAG_LIVE)) penalty += 0.35
            if (releaseType == ReleaseType.SOUNDTRACK) penalty += 0.04
            var albumBonus = 0.0
            if (hintNorm.isNotBlank() && TrackMatcher.normalize(c.album) == hintNorm) albumBonus = 0.04
            // Unknown artist query: do not let a totally unrelated artist win by
            // popularity; keep neutral artist part. Popularity is only a tiny
            // deterministic tie-breaker (< 0.001) and never drives genre.
            val popTie = min(c.popularity.coerceAtLeast(0), 1_000_000) / 1_000_000_000.0
            val score = (titleSim * 0.50 + aScore * 0.30 + dScore * 0.15 + vm.score * 0.05 -
                penalty + albumBonus + popTie).coerceIn(0.0, 1.0)
            val acceptable = titleOk && artistOk && durationOk && vm.compatible && titleSim >= 0.60
            val reason = when {
                !vm.compatible -> vm.reason
                !titleOk -> "title_mismatch"
                !artistOk -> "artist_mismatch"
                !durationOk -> "duration_mismatch"
                !acceptable -> "low_similarity"
                else -> ""
            }
            out.add(
                RankedCandidate(
                    candidate = c,
                    score = score,
                    titleScore = titleSim,
                    artistScore = aScore,
                    durationScore = dScore,
                    versionScore = vm.score,
                    releasePenalty = penalty,
                    acceptable = acceptable,
                    rejectReason = reason
                )
            )
        }
        return out.sortedWith(
            compareByDescending<RankedCandidate> { it.acceptable }
                .thenByDescending { it.score }
                .thenByDescending { it.titleScore }
                .thenByDescending { it.durationScore }
                .thenBy { it.candidate.title }
        )
    }

    fun findBestCandidate(
        queryTitle: String,
        queryArtist: String,
        durationMs: Long,
        candidates: List<Candidate>,
        queryContext: String = "",
        albumHint: String = ""
    ): RankedCandidate? = rankCandidates(
        queryTitle, queryArtist, durationMs, candidates, queryContext, albumHint
    ).firstOrNull { it.acceptable }

    data class AlbumResolution(
        val album: String,
        val releaseType: ReleaseType,
        val source: String,
        val confidence: Double,
        val status: FieldStatus,
        val note: String = ""
    )

    private fun cleanAlbum(raw: String, path: String): String {
        val s = FileNameParser.sanitize(raw)
        if (s.isBlank()) return ""
        if (FileNameParser.isBadAlbum(s, path, rejectFolders = path.isNotBlank())) return ""
        return s
    }

    /**
     * Resolves album and release kind. The track title is NEVER synthesized
     * into an album. A catalog-provided single whose actual title equals the
     * track title is allowed only because the catalog confirms that release.
     */
    fun resolveAlbum(
        title: String,
        path: String,
        nativeAlbum: String,
        ranked: List<RankedCandidate>,
        nativeSource: String = "tags"
    ): AlbumResolution {
        val titleNorm = TrackMatcher.normalize(title)
        val native = cleanAlbum(nativeAlbum, path)
        val nativeLooksSynthetic = native.isNotBlank() &&
            TrackMatcher.normalize(native) == titleNorm && titleNorm.isNotBlank()

        // Only matched/acceptable candidates may provide an album. Rejected
        // search results must never leak an unrelated release name into tags.
        val catalogPool = ranked.filter {
            it.acceptable &&
                it.candidate.album.isNotBlank() &&
                cleanAlbum(it.candidate.album, "").isNotBlank()
        }
        // Prefer a real catalog album over a single whose release name merely
        // equals the track title; a confirmed single is only a fallback.
        val realAlbum = catalogPool.firstOrNull { r ->
            val a = cleanAlbum(r.candidate.album, "")
            !(TrackMatcher.normalize(a) == titleNorm && titleNorm.isNotBlank())
        }
        // A catalog candidate whose release name equals the track title is
        // accepted only as a concrete release explicitly confirmed by the
        // catalog (single/EP/album release type).
        val confirmedTitleRelease = catalogPool.firstOrNull { r ->
            val a = cleanAlbum(r.candidate.album, "")
            val type = resolveReleaseKind(r.candidate)
            TrackMatcher.normalize(a) == titleNorm && titleNorm.isNotBlank() &&
                (type == ReleaseType.SINGLE || type == ReleaseType.EP ||
                    type == ReleaseType.ALBUM)
        }
        val bestRanked = realAlbum ?: confirmedTitleRelease
        val best = bestRanked?.candidate
        val releaseType = if (best != null) resolveReleaseKind(best) else ReleaseType.UNKNOWN
        val candidateAlbum = best?.let { cleanAlbum(it.album, "") }.orEmpty()
        val catalogTitleLike = candidateAlbum.isNotBlank() && titleNorm.isNotBlank() &&
            TrackMatcher.normalize(candidateAlbum) == titleNorm

        // A catalog explicitly confirming a single/EP with this exact name is
        // a real release; the track title is not being invented as an album.
        if (candidateAlbum.isNotBlank() && catalogTitleLike) {
            if (releaseType == ReleaseType.SINGLE || releaseType == ReleaseType.EP ||
                releaseType == ReleaseType.ALBUM
            ) {
                val independent = ranked.count {
                    it.acceptable && cleanAlbum(it.candidate.album, "") == candidateAlbum &&
                        resolveReleaseKind(it.candidate) == releaseType
                }
                val status = if (independent >= 2) FieldStatus.CONFIRMED else FieldStatus.HIGH
                return AlbumResolution(
                    album = candidateAlbum,
                    releaseType = releaseType,
                    source = best?.source?.ifBlank { "catalog" } ?: "catalog",
                    confidence = if (status == FieldStatus.CONFIRMED) 0.94 else 0.82,
                    status = status,
                    note = "catalog_confirmed_${releaseType.value}_release"
                )
            }
        }

        if (candidateAlbum.isNotBlank() && !catalogTitleLike) {
            val independent = ranked.count {
                it.acceptable && cleanAlbum(it.candidate.album, "") == candidateAlbum
            }
            val status = if (independent >= 2) FieldStatus.CONFIRMED else FieldStatus.HIGH
            val confidence = if (status == FieldStatus.CONFIRMED) 0.95 else 0.86
            return AlbumResolution(
                album = candidateAlbum,
                releaseType = releaseType,
                source = best?.source?.ifBlank { "catalog" } ?: "catalog",
                confidence = confidence,
                status = status,
                note = if (releaseType == ReleaseType.UNKNOWN) "catalog_release_kind_unknown" else releaseType.value
            )
        }

        if (native.isNotBlank() && !nativeLooksSynthetic) {
            val nativeType = when {
                isCompilationAlbumName(native) -> ReleaseType.COMPILATION
                Regex("(?iu)(?<![\\p{L}])(?:live|концерт|unplugged)(?![\\p{L}])").containsMatchIn(native) -> ReleaseType.LIVE
                Regex("(?iu)(?<![\\p{L}])(?:soundtrack|ost|саундтрек)(?![\\p{L}])").containsMatchIn(native) -> ReleaseType.SOUNDTRACK
                Regex("(?iu)(?:(?<![\\p{L}])ep(?![\\p{L}])|\\s-\\s*ep(?![\\p{L}])|\\(ep\\)|мини-альбом)").containsMatchIn(native) -> ReleaseType.EP
                else -> ReleaseType.ALBUM
            }
            return AlbumResolution(
                album = native,
                releaseType = nativeType,
                source = nativeSource,
                confidence = 0.78,
                status = FieldStatus.HIGH,
                note = "native_tag"
            )
        }

        return AlbumResolution(
            album = "",
            releaseType = releaseType,
            source = "",
            confidence = 0.0,
            status = FieldStatus.UNKNOWN,
            note = when {
                catalogTitleLike -> "catalog_single_not_album"
                nativeLooksSynthetic -> "rejected_title_as_album"
                else -> "unknown"
            }
        )
    }

    data class YearResolution(
        val year: Int,
        val originalYear: Int,
        val editionYear: Int,
        val source: String,
        val confidence: Double,
        val status: FieldStatus,
        val note: String = ""
    )

    private fun updateYearStatus(confidence: Double): FieldStatus = when {
        confidence >= 0.95 -> FieldStatus.CONFIRMED
        confidence >= 0.75 -> FieldStatus.HIGH
        confidence > 0.0 -> FieldStatus.NEEDS_REVIEW
        else -> FieldStatus.UNKNOWN
    }

    /**
     * Chooses the original release year where sources allow it, otherwise an
     * edition year explicitly labelled as such. Years are never mixed across
     * different versions of a song.
     */
    fun resolveYear(
        queryTitle: String,
        queryArtist: String,
        queryContext: String,
        explicitYear: Int,
        nativeYear: Int,
        best: Candidate?,
        accepted: List<Candidate>,
        albumHint: String = ""
    ): YearResolution {
        fun valid(y: Int): Boolean = y in 1850..2100
        val qProfile = versionProfile(queryTitle, queryContext, albumHint)
        // Select only candidates matching the same base title, artist and
        // version. Never pull an original studio year into a live/remix year.
        fun sameSongCandidate(c: Candidate): Boolean {
            if (c.title.isBlank()) return false
            val cp = versionProfile(
                c.title, c.album,
                if (classifyReleaseType(c) == ReleaseType.LIVE) "Live" else "",
                if (classifyReleaseType(c) == ReleaseType.REMIX) "Remix" else ""
            )
            if (!versionCompatibility(qProfile, cp).compatible) return false
            val titleOk = TrackMatcher.normalize(qProfile.baseTitle) == cp.baseTitle ||
                TrackMatcher.titleMatches(qProfile.baseTitle, cp.baseTitle)
            if (!titleOk) return false
            if (queryArtist.isNotBlank() && c.artist.isNotBlank() &&
                !TrackMatcher.artistMatches(queryArtist, c.artist)
            ) return false
            return true
        }
        val sameSong = accepted.filter(::sameSongCandidate)
        // A fallback best candidate still has to belong to the same song and
        // version; this prevents a studio-reissue year from a different
        // version leaking into a remix/live/year result.
        val validBest = best?.takeIf(::sameSongCandidate)
        val pool = sameSong.ifEmpty { listOfNotNull(validBest) }
        val nonCompPool = pool.filter { classifyReleaseType(it) != ReleaseType.COMPILATION }
        // A compilation/reissue year is not the original release year of the
        // song. Only release-group first-release data counts as original.
        val nonCompOriginalYears = nonCompPool.mapNotNull { c ->
            if (valid(c.originalYear)) c.originalYear else null
        }
        val originalYear = nonCompOriginalYears.minOrNull() ?: 0
        val bestEdition = nonCompPool.mapNotNull { c ->
            when {
                valid(c.editionYear) -> c.editionYear
                valid(c.year) -> c.year
                else -> null
            }
        }.minOrNull() ?: 0
        val bestCandidateEdition = validBest?.let { c ->
            if (classifyReleaseType(c) == ReleaseType.COMPILATION) 0 else when {
                valid(c.editionYear) -> c.editionYear
                valid(c.year) -> c.year
                else -> 0
            }
        } ?: 0

        // An explicit year in a title/filename is an edition marker, never a
        // reason to override a catalog-confirmed original release year.
        val explicitEdition = if (valid(explicitYear) &&
            (originalYear <= 0 || explicitYear >= originalYear)
        ) explicitYear else 0
        val nativeEdition = if (valid(nativeYear) &&
            (originalYear <= 0 || nativeYear >= originalYear)
        ) nativeYear else 0
        // Preserve an existing embedded/tag year over an unconfirmed catalog
        // edition year; a catalog edition is only a fallback.
        val editionYear = when {
            explicitEdition > 0 -> explicitEdition
            nativeEdition > 0 -> nativeEdition
            bestEdition > 0 -> bestEdition
            bestCandidateEdition > 0 -> bestCandidateEdition
            else -> 0
        }
        return when {
            originalYear > 0 -> {
                val distinctSources = pool.filter {
                    classifyReleaseType(it) != ReleaseType.COMPILATION &&
                        valid(it.originalYear) && it.originalYear == originalYear
                }.map { it.source }.filter { it.isNotBlank() }.toSet()
                val confirmed = distinctSources.size >= 2 ||
                    (valid(explicitYear) && explicitYear == originalYear) ||
                    (validBest?.originalYear == originalYear && validBest.releaseGroupId.isNotBlank())
                val confidence = if (confirmed) 0.96 else 0.88
                YearResolution(
                    year = originalYear,
                    originalYear = originalYear,
                    editionYear = editionYear.takeIf { it > 0 } ?: originalYear,
                    source = "release_group_original",
                    confidence = confidence,
                    status = updateYearStatus(confidence),
                    note = if (editionYear > originalYear && editionYear > 0) {
                        "original_release; edition=$editionYear"
                    } else "original_release"
                )
            }
            explicitEdition > 0 -> {
                val corroborated = valid(nativeYear) && nativeYear == explicitEdition
                YearResolution(
                    year = explicitEdition,
                    originalYear = 0,
                    editionYear = explicitEdition,
                    source = if (corroborated) "explicit_year+tags" else "explicit_year",
                    confidence = if (corroborated) 0.82 else 0.60,
                    status = if (corroborated) FieldStatus.HIGH else FieldStatus.NEEDS_REVIEW,
                    note = if (corroborated) {
                        "edition_year_confirmed_by_tag"
                    } else "explicit_edition_year_not_confirmed_original"
                )
            }
            nativeEdition > 0 -> YearResolution(
                year = nativeEdition,
                originalYear = 0,
                editionYear = nativeEdition,
                source = "tags",
                confidence = 0.78,
                status = FieldStatus.HIGH,
                note = "tag_year"
            )
            bestEdition > 0 || bestCandidateEdition > 0 -> {
                val y = if (bestEdition > 0) bestEdition else bestCandidateEdition
                YearResolution(
                    year = y,
                    originalYear = 0,
                    editionYear = y,
                    source = "catalog_edition",
                    confidence = 0.55,
                    status = FieldStatus.NEEDS_REVIEW,
                    note = "edition_year_only_not_original"
                )
            }
            else -> YearResolution(0, 0, 0, "", 0.0, FieldStatus.UNKNOWN, "unknown")
        }
    }

    data class GenreResolution(
        val primary: String,
        val genres: List<String>,
        val confidence: Double,
        val status: FieldStatus,
        val source: String,
        val votes: Map<String, Double>,
        val voteCounts: Map<String, Int>
    )

    /**
     * Weighted genre vote from matched catalog candidates and independent
     * tag sources. Popularity is deliberately not a factor.
     */
    fun resolveGenres(
        nativeGenre: String,
        ranked: List<RankedCandidate>,
        extraTags: List<Pair<String, Double>> = emptyList()
    ): GenreResolution {
        val votes = LinkedHashMap<String, Double>()
        val counts = HashMap<String, Int>()
        val sources = HashMap<String, MutableSet<String>>()

        fun add(raw: String, weight: Double, sourceId: String) {
            val norm = GenreNormalizer.normalize(raw)
            if (norm.isBlank() || norm == GenreNormalizer.OTHER || !GenreNormalizer.isReal(norm)) return
            // Do not count the same source twice for the same genre.
            val srcs = sources.getOrPut(norm) { LinkedHashSet() }
            if (!srcs.add(sourceId)) return
            votes[norm] = (votes[norm] ?: 0.0) + weight
            counts[norm] = (counts[norm] ?: 0) + 1
        }

        for (r in ranked.take(12)) {
            // Only matched candidates vote: an unrelated search result must not
            // decide the genre even with a small weight.
            if (!r.acceptable) continue
            val c = r.candidate
            val baseWeight = when {
                classifyReleaseType(c) == ReleaseType.COMPILATION -> 0.45
                else -> 1.0
            } * (0.5 + (r.score * 0.5)).coerceIn(0.5, 1.0)
            val sourceId = "${c.source}|${TrackMatcher.normalize(c.artist)}|${TrackMatcher.normalize(c.title)}"
            if (c.genres.isNotEmpty()) {
                for (g in c.genres) add(g, baseWeight, sourceId)
            }
            if (c.genre.isNotBlank()) add(c.genre, baseWeight, sourceId)
        }
        for ((index, entry) in extraTags.withIndex()) {
            val (tag, weight) = entry
            add(tag, weight, "tag|$index|${tag.lowercase()}")
        }
        // Native tag genre is a weak fallback, not a strong confirmation.
        val nativeNorm = GenreNormalizer.normalize(nativeGenre)
        if (GenreNormalizer.isReal(nativeNorm)) add(nativeGenre, 0.35, "native_tag")

        if (votes.isEmpty()) {
            return GenreResolution("", emptyList(), 0.0, FieldStatus.UNKNOWN, "", emptyMap(), emptyMap())
        }
        val filtered = votes.filter { (genre, weight) ->
            // A single unconfirmed Jazz tag is not reliable.
            if (genre == GenreNormalizer.JAZZ) {
                (counts[genre] ?: 0) >= 2 || weight >= 1.8
            } else true
        }
        if (filtered.isEmpty()) {
            return GenreResolution("", emptyList(), 0.0, FieldStatus.UNKNOWN, "", votes, counts)
        }
        val sorted = filtered.entries.sortedWith(
            compareByDescending<Map.Entry<String, Double>> { it.value }
                .thenByDescending { counts[it.key] ?: 0 }
                .thenBy { it.key }
        )
        val top = sorted.first()
        val primary = top.key
        val genres = sorted
            .filter { (g, w) -> g == primary || (w >= 0.5 && w >= top.value * 0.25) }
            .map { it.key }
            .take(3)
        val topCount = counts[primary] ?: 0
        val confidence = when {
            topCount >= 2 && top.value >= 1.5 -> 0.92
            top.value >= 1.0 -> 0.82
            top.value >= 0.6 -> 0.68
            else -> 0.50
        }
        val status = when {
            confidence >= 0.90 -> FieldStatus.CONFIRMED
            confidence >= 0.75 -> FieldStatus.HIGH
            else -> FieldStatus.NEEDS_REVIEW
        }
        val source = if (topCount >= 2) "multiple_sources" else {
            ranked.firstOrNull { it.acceptable && (
                GenreNormalizer.normalize(it.candidate.genre) == primary ||
                    it.candidate.genres.any { g -> GenreNormalizer.normalize(g) == primary }
                ) }?.candidate?.source?.ifBlank { "tags" } ?: "tags"
        }
        return GenreResolution(
            primary = primary,
            genres = genres,
            confidence = confidence,
            status = status,
            source = source,
            votes = filtered,
            voteCounts = counts
        )
    }

    fun isPlausibleYear(year: Int): Boolean = year in 1850..2100
}
