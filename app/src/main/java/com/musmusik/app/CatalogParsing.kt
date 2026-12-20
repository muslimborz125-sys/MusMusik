package com.musmusik.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure JSON parsing for catalog responses (iTunes, AcoustID, MusicBrainz).
 *
 * Keeping parsing in one dependency-light place makes the scoring rules
 * deterministic and testable without Android. Release selection always goes
 * through [ReleaseSelector]: Album > EP > Single > Compilation > Live,
 * Official preferred, earliest official album release date breaking ties.
 */
object CatalogParsing {

    data class AcoustIdHit(
        val score: Double,
        val candidate: Candidate
    )

    private fun parseYearStrict(date: String): Int {
        if (date.length < 4) return 0
        val s = date.substring(0, 4)
        if (!s.all { it.isDigit() }) return 0
        val y = s.toIntOrNull() ?: return 0
        return if (y in 1850..2100) y else 0
    }

    private fun cleanText(raw: String?): String =
        TagCleaner.cleanField(raw.orEmpty())

    private fun upgradeArtwork(url: String): String {
        if (url.isBlank()) return ""
        return url.replace(Regex("\\d+x\\d+bb"), "600x600bb")
    }

    fun parseItunes(root: JSONObject): List<Candidate> {
        val arr = root.optJSONArray("results") ?: return emptyList()
        val list = ArrayList<Candidate>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("trackName").trim()
            if (title.isBlank()) continue
            val artist = o.optString("artistName").trim()
            val album = o.optString("collectionName").trim()
            val year = parseYearStrict(o.optString("releaseDate"))
            val durationMs = o.optLong("trackTimeMillis", 0L)
            val genre = o.optString("primaryGenreName").trim()
            val trackCount = o.optInt("trackCount", 0)
            list.add(
                Candidate(
                    title = title,
                    artist = artist,
                    album = album,
                    year = year,
                    genre = genre,
                    durationMs = durationMs,
                    coverUrl = upgradeArtwork(o.optString("artworkUrl100")),
                    source = "itunes",
                    trackId = o.optString("trackId"),
                    contributors = FileNameParser.splitArtists(artist),
                    genres = if (genre.isNotBlank()) listOf(genre) else emptyList(),
                    originalYear = 0,
                    editionYear = year,
                    releaseType = if (trackCount == 1) "single" else "",
                    trackCount = trackCount
                )
            )
        }
        return list
    }

    private fun parseStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val v = arr.optString(i).trim().lowercase()
            if (v.isNotBlank()) out.add(v)
        }
        return out
    }

    private fun releaseTrackCount(r: JSONObject): Int {
        val media = r.optJSONArray("media") ?: return r.optInt("track-count", 0)
        var total = 0
        for (i in 0 until media.length()) {
            val m = media.optJSONObject(i) ?: continue
            val count = m.optInt("track-count", 0)
            val tracks = m.optJSONArray("tracks")
            total += if (count > 0) count else (tracks?.length() ?: 0)
        }
        return total
    }

    /**
     * Converts MusicBrainz/AcoustID release objects to [ReleaseSelector.ReleaseInfo]
     * and returns the best release according to the deterministic score.
     */
    fun selectRelease(releases: JSONArray?, albumHint: String = ""): ReleaseSelector.ReleaseInfo? {
        if (releases == null || releases.length() == 0) return null
        val infos = ArrayList<ReleaseSelector.ReleaseInfo>(releases.length())
        for (i in 0 until releases.length()) {
            val r = releases.optJSONObject(i) ?: continue
            val rg = r.optJSONObject("release-group")
            val rgId = rg?.optString("id").orEmpty()
            val title = r.optString("title").trim().ifBlank { rg?.optString("title").orEmpty().trim() }
            val primary = rg?.optString("primary-type").orEmpty().trim().ifBlank {
                rg?.optString("type").orEmpty().trim()
            }.ifBlank {
                r.optString("primary-type").trim()
            }.ifBlank {
                r.optString("type").trim()
            }
            val secondary = parseStringArray(rg?.optJSONArray("secondary-types"))
                .ifEmpty { parseStringArray(r.optJSONArray("secondary-types")) }
            val firstDate = rg?.optString("first-release-date").orEmpty()
                .ifBlank { r.optString("first-release-date") }
            val date = r.optString("date").trim()
            val status = r.optString("status").trim()
            infos.add(
                ReleaseSelector.ReleaseInfo(
                    id = r.optString("id").trim(),
                    releaseGroupId = rg?.optString("id").orEmpty().trim(),
                    title = title,
                    status = status,
                    date = date,
                    country = r.optString("country").trim(),
                    primaryType = primary.trim(),
                    secondaryTypes = secondary,
                    firstReleaseDate = firstDate,
                    trackCount = releaseTrackCount(r)
                )
            )
        }
        if (infos.isEmpty()) return null
        val hintNorm = TrackMatcher.normalize(albumHint)
        val filtered = infos.filter { it.id.isNotBlank() || it.title.isNotBlank() }
        if (filtered.isEmpty()) return null
        return filtered.maxWithOrNull(
            compareBy<ReleaseSelector.ReleaseInfo> { ReleaseSelector.score(it) }
                .thenBy { if (hintNorm.isNotBlank() &&
                    TrackMatcher.normalize(it.title) == hintNorm) 1 else 0 }
                .thenByDescending { it.editionYear }
                .thenByDescending { it.id }
        )
    }

    private fun parseReleaseGroups(groups: JSONArray?): ReleaseSelector.ReleaseInfo? {
        if (groups == null || groups.length() == 0) return null
        val infos = ArrayList<ReleaseSelector.ReleaseInfo>(groups.length())
        for (i in 0 until groups.length()) {
            val g = groups.optJSONObject(i) ?: continue
            val title = g.optString("title").trim()
            val primary = g.optString("type").ifBlank { g.optString("primary-type") }
            val firstDate = g.optString("first-release-date")
            infos.add(
                ReleaseSelector.ReleaseInfo(
                    id = "",
                    releaseGroupId = g.optString("id").trim(),
                    title = title,
                    status = "Official",
                    date = firstDate,
                    primaryType = primary,
                    secondaryTypes = parseStringArray(g.optJSONArray("secondary-types")),
                    firstReleaseDate = firstDate
                )
            )
        }
        return ReleaseSelector.selectBest(infos.filter { it.title.isNotBlank() })
    }

    private fun pickGenre(obj: JSONObject?): String {
        if (obj == null) return ""
        fun best(arr: JSONArray?): String {
            if (arr == null) return ""
            var bestName = ""
            var bestCount = -1
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name").trim()
                if (name.isBlank()) continue
                val count = o.optInt("count", 0)
                if (count > bestCount) {
                    bestCount = count
                    bestName = name
                }
            }
            return bestName.replaceFirstChar { it.uppercase() }
        }
        return best(obj.optJSONArray("genres")).ifBlank { best(obj.optJSONArray("tags")) }
    }

    private fun tagNames(obj: JSONObject?): List<String> {
        if (obj == null) return emptyList()
        val out = LinkedHashSet<String>()
        fun collect(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val name = arr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                if (name.isNotBlank()) out.add(name)
            }
        }
        collect(obj.optJSONArray("genres"))
        collect(obj.optJSONArray("tags"))
        return out.toList()
    }

    private fun parseArtistCredit(rec: JSONObject): String {
        val ac = rec.optJSONArray("artist-credit") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until ac.length()) {
            val item = ac.optJSONObject(i) ?: continue
            val name = item.optString("name").ifBlank {
                item.optJSONObject("artist")?.optString("name") ?: ""
            }
            if (name.isBlank()) continue
            if (sb.isNotEmpty()) {
                val prevJoin = ac.optJSONObject(i - 1)?.optString("joinphrase") ?: ""
                if (prevJoin.isNotBlank()) sb.append(prevJoin) else sb.append(" & ")
            }
            sb.append(name)
        }
        return sb.toString().trim()
    }

    /** Parses one MusicBrainz recording object, scoring all of its releases. */
    fun parseMusicBrainzRecording(
        rec: JSONObject,
        albumHint: String = "",
        fallbackArtist: String = ""
    ): Candidate? {
        val title = cleanText(rec.optString("title"))
        if (title.isBlank()) return null
        val artist = parseArtistCredit(rec).ifBlank { fallbackArtist.trim() }
        val duration = rec.optLong("length", 0L)
        val selected = selectRelease(rec.optJSONArray("releases"), albumHint)
        val recFirstYear = parseYearStrict(rec.optString("first-release-date"))
        val originalYear = selected?.originalYear?.takeIf { it in 1850..2100 }
            ?: recFirstYear.takeIf { it in 1850..2100 }
            ?: 0
        val editionYear = selected?.editionYear?.takeIf { it in 1850..2100 } ?: 0
        val year = if (originalYear > 0) originalYear else editionYear
        val primaryGenre = pickGenre(rec)
        val genres = tagNames(rec).toMutableList()
        if (primaryGenre.isNotBlank() && genres.none { it.equals(primaryGenre, true) }) {
            genres.add(0, primaryGenre)
        }
        val releaseType = selected?.primaryType.orEmpty().trim().lowercase()
            .ifBlank { selected?.kind?.value.orEmpty() }
        return Candidate(
            title = title,
            artist = artist,
            album = selected?.title.orEmpty().trim(),
            year = year,
            originalYear = originalYear,
            editionYear = editionYear,
            genre = primaryGenre,
            genres = genres,
            durationMs = duration,
            source = "musicbrainz",
            country = selected?.country.orEmpty(),
            mbid = rec.optString("id").trim(),
            releaseId = selected?.id.orEmpty(),
            releaseGroupId = selected?.releaseGroupId.orEmpty(),
            releaseType = releaseType,
            secondaryTypes = selected?.secondaryTypes.orEmpty(),
            trackCount = selected?.trackCount ?: 0
        )
    }

    fun parseMusicBrainzSearch(
        root: JSONObject,
        albumHint: String = "",
        fallbackArtist: String = ""
    ): List<Candidate> {
        val recordings = root.optJSONArray("recordings") ?: return emptyList()
        val out = ArrayList<Candidate>()
        for (i in 0 until recordings.length()) {
            val rec = recordings.optJSONObject(i) ?: continue
            val score = rec.optDouble("score", 0.0)
            if (score < 50.0) continue
            if (rec.optLong("length", 0L) <= 0L) continue
            val candidate = parseMusicBrainzRecording(rec, albumHint, fallbackArtist) ?: continue
            out.add(candidate)
        }
        return out
    }

    /**
     * Parses AcoustID lookup results. Each recording carries the best release
     * selected from its `releases` / `releasegroups` (using [ReleaseSelector]),
     * so the subsequent CoverArtArchive download can use the release ID.
     */
    fun parseAcoustId(root: JSONObject, minScore: Double = 0.65): List<AcoustIdHit> {
        if (root.optString("status") != "ok") return emptyList()
        val results = root.optJSONArray("results") ?: return emptyList()
        val scored = ArrayList<Pair<Double, JSONObject>>(results.length())
        for (i in 0 until results.length()) {
            val r = results.optJSONObject(i) ?: continue
            val score = r.optDouble("score", 0.0)
            if (score >= minScore) scored.add(score to r)
        }
        scored.sortByDescending { it.first }
        val out = ArrayList<AcoustIdHit>()
        val seen = HashSet<String>()
        for ((score, resultObj) in scored.take(5)) {
            val recordings = resultObj.optJSONArray("recordings") ?: continue
            for (i in 0 until recordings.length()) {
                val rec = recordings.optJSONObject(i) ?: continue
                val title = cleanText(rec.optString("title"))
                if (title.isBlank()) continue
                val contributors = ArrayList<String>()
                val artists = rec.optJSONArray("artists")
                if (artists != null) {
                    for (j in 0 until artists.length()) {
                        val name = artists.optJSONObject(j)?.optString("name")?.trim()
                        if (!name.isNullOrBlank()) contributors.add(name)
                    }
                }
                val artist = contributors.firstOrNull().orEmpty()
                val selected = selectRelease(rec.optJSONArray("releases"))
                    ?: parseReleaseGroups(rec.optJSONArray("releasegroups"))
                val groups = rec.optJSONArray("releasegroups")
                val groupId = selected?.releaseGroupId.orEmpty().ifBlank {
                    groups?.optJSONObject(0)?.optString("id").orEmpty()
                }
                val recId = rec.optString("id")
                val keyId = (recId.ifBlank { "$artist|$title|${selected?.title.orEmpty()}" }).lowercase()
                if (!seen.add(keyId)) continue
                val originalYear = selected?.originalYear?.takeIf { it in 1850..2100 } ?: 0
                val editionYear = selected?.editionYear?.takeIf { it in 1850..2100 } ?: 0
                val releaseType = selected?.primaryType.orEmpty().trim().lowercase()
                    .ifBlank { selected?.kind?.value.orEmpty() }
                val album = selected?.title.orEmpty().trim()
                out.add(
                    AcoustIdHit(
                        score = score,
                        candidate = Candidate(
                            title = title,
                            artist = artist,
                            album = album,
                            year = if (originalYear > 0) originalYear else editionYear,
                            originalYear = originalYear,
                            editionYear = editionYear,
                            source = "acoustid",
                            country = selected?.country.orEmpty(),
                            mbid = recId,
                            releaseId = selected?.id.orEmpty(),
                            releaseGroupId = groupId,
                            contributors = contributors,
                            releaseType = releaseType,
                            secondaryTypes = selected?.secondaryTypes.orEmpty(),
                            trackCount = selected?.trackCount ?: 0
                        )
                    )
                )
                if (out.size >= 8) return out
            }
        }
        return out
    }
}
