package com.musmusik.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import kotlin.math.abs

object NetworkUtils {
    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

/**
 * Global rate limiter for the MusicBrainz web service only (1 request/sec).
 * iTunes, Deezer, AcoustID and cover downloads are not throttled.
 */
object ApiThrottle {
    /** MusicBrainz requires at most 1 request per second. */
    private var nextSlotAt = 0L

    @Synchronized
    fun awaitSlot() {
        val now = System.currentTimeMillis()
        val wait = nextSlotAt - now
        if (wait > 0) {
            try {
                Thread.sleep(wait)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
        }
        nextSlotAt = maxOf(System.currentTimeMillis(), nextSlotAt) + 1100L
    }
}

object HttpClient {
    private const val USER_AGENT = "MusMusik/1.0 (https://github.com/musmusik-app/musmusik)"
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 9000
    private const val MAX_RESPONSE_BYTES = 12 * 1024 * 1024
    private const val SOFT_RETRY_DELAY_MS = 1200L

    fun getBytes(
        url: String,
        accept: String = "application/json",
        throttle: Boolean = false
    ): ByteArray? {
        if (throttle) ApiThrottle.awaitSlot()
        var attempt = 0
        while (true) {
            var conn: HttpURLConnection? = null
            var retry = false
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", accept)
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    return conn.inputStream.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_RESPONSE_BYTES) {
                                throw IOException("Response too large for $url")
                            }
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                }
                if (code == 400 || code == 404 || code == 410) return null
                // Soft one-time retry for rate limits (429/503): pause 1.2s and try again.
                if ((code == 429 || code == 503) && attempt == 0) {
                    retry = true
                } else if (code == 403 || code == 429 || code >= 500) {
                    // Rate limits and transient server errors must not be cached as "not found".
                    throw IOException("HTTP $code for $url")
                } else {
                    return null
                }
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                throw IOException("Network error for $url: ${e.message}", e)
            } finally {
                try {
                    conn?.disconnect()
                } catch (e: Exception) {
                }
            }
            if (retry) {
                attempt++
                try {
                    Thread.sleep(SOFT_RETRY_DELAY_MS)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("Interrupted while retrying $url", e)
                }
                continue
            }
        }
    }

    fun getJson(url: String, throttle: Boolean = false): JSONObject? {
        val bytes = getBytes(url, "application/json", throttle) ?: return null
        return try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            null
        }
    }

    fun getJsonArray(url: String, throttle: Boolean = false): JSONArray? {
        val bytes = getBytes(url, "application/json", throttle) ?: return null
        return try {
            JSONArray(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            null
        }
    }
}

data class Candidate(
    val title: String,
    val artist: String,
    val album: String = "",
    val year: Int = 0,
    val genre: String = "",
    val durationMs: Long = 0L,
    val coverUrl: String = "",
    val source: String = "",
    val country: String = "",
    val language: String = "",
    val mbid: String = "",
    val releaseId: String = "",
    val releaseGroupId: String = "",
    val albumId: Long = 0L,
    val trackId: String = "",
    val contributors: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val popularity: Int = 0
)

private fun parseYearStrict(date: String): Int {
    if (date.length < 4) return 0
    val s = date.substring(0, 4)
    if (!s.all { it.isDigit() }) return 0
    return s.toIntOrNull() ?: 0
}

private fun encodeQuery(value: String): String =
    URLEncoder.encode(value, "UTF-8").replace("+", "%20")

/**
 * iTunes Search API — fast, keyless, broad catalog (including modern Russian
 * and international music). Returns 600x600 artwork, exact duration, genre and
 * release date in one request.
 */
object ItunesApi {
    fun search(query: String, limit: Int = 10): List<Candidate> {
        if (query.isBlank()) return emptyList()
        val url = "https://itunes.apple.com/search?term=${encodeQuery(query)}" +
            "&media=music&entity=song&limit=$limit"
        val root = fetchWithRetry(url) ?: return emptyList()
        val arr = root.optJSONArray("results") ?: return emptyList()
        val list = ArrayList<Candidate>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("trackName").trim()
            if (title.isBlank()) continue
            val artist = o.optString("artistName").trim()
            val album = o.optString("collectionName").trim()
            val date = o.optString("releaseDate")
            val year = parseYearStrict(date)
            val durationMs = o.optLong("trackTimeMillis", 0L)
            val genre = o.optString("primaryGenreName").trim()
            val cover = upgradeArtwork(o.optString("artworkUrl100"))
            // iTunes "country" is the storefront (usually USA), not artist origin.
            val country = ""
            val trackId = o.optString("trackId")
            list.add(
                Candidate(
                    title = title,
                    artist = artist,
                    album = album,
                    year = year,
                    genre = genre,
                    durationMs = durationMs,
                    coverUrl = cover,
                    source = "itunes",
                    country = country,
                    mbid = "",
                    albumId = 0L,
                    trackId = trackId,
                    contributors = FileNameParser.splitArtists(artist),
                    genres = if (genre.isNotBlank()) listOf(genre) else emptyList()
                )
            )
        }
        return list
    }

    private fun fetchWithRetry(url: String): JSONObject? = HttpClient.getJson(url)

    private fun upgradeArtwork(url: String): String {
        if (url.isBlank()) return ""
        return url.replace(Regex("\\d+x\\d+bb"), "600x600bb")
    }
}

data class AlbumInfo(
    val year: Int,
    val genre: String,
    val coverUrl: String,
    val title: String,
    val genres: List<String> = emptyList()
)

/**
 * Deezer API — another fast keyless source. Search results carry duration and
 * 1000x1000 cover art; album details provide the original release date/genre.
 */
object DeezerApi {
    private val albumCache = ConcurrentHashMap<Long, AlbumInfo>()
    private val limiter = Semaphore(8, true)

    fun searchBasic(query: String, limit: Int = 10): List<Candidate> {
        if (query.isBlank()) return emptyList()
        val url = "https://api.deezer.com/search?q=${encodeQuery(query)}&limit=$limit"
        val root = fetchWithRetry(url) ?: return emptyList()
        if (root.has("error")) throw IOException("Deezer API error: ${root.optJSONObject("error")}")
        val arr = root.optJSONArray("data") ?: return emptyList()
        val list = ArrayList<Candidate>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("title").trim()
            if (title.isBlank()) continue
            val artist = o.optJSONObject("artist")?.optString("name")?.trim() ?: ""
            val albumObj = o.optJSONObject("album")
            val albumTitle = albumObj?.optString("title")?.trim() ?: ""
            val albumId = albumObj?.optLong("id", 0L) ?: 0L
            val cover = sequenceOf(
                albumObj?.optString("cover_xl"),
                albumObj?.optString("cover_big"),
                albumObj?.optString("cover_medium")
            ).firstOrNull { !it.isNullOrBlank() } ?: ""
            val durationMs = o.optLong("duration", 0L) * 1000L
            val contributors = ArrayList<String>()
            val contributorsArr = o.optJSONArray("contributors")
            if (contributorsArr != null) {
                for (j in 0 until contributorsArr.length()) {
                    val c = contributorsArr.optJSONObject(j)?.optString("name")?.trim()
                    if (!c.isNullOrBlank()) contributors.add(c)
                }
            }
            if (contributors.isEmpty()) contributors.addAll(FileNameParser.splitArtists(artist))
            val trackId = o.optString("id")
            val popularity = o.optInt("rank", 0)
            list.add(
                Candidate(
                    title = title,
                    artist = artist,
                    album = albumTitle,
                    durationMs = durationMs,
                    coverUrl = cover,
                    source = "deezer",
                    albumId = albumId,
                    trackId = trackId,
                    contributors = contributors,
                    popularity = popularity
                )
            )
        }
        return list
    }

    fun albumInfo(albumId: Long): AlbumInfo? {
        if (albumId <= 0L) return null
        albumCache[albumId]?.let { return it }
        limiter.acquire()
        try {
            albumCache[albumId]?.let { return it }
            val url = "https://api.deezer.com/album/$albumId"
            val root = retryJson(url) ?: return null
            if (root.has("error")) return null
            val year = parseYearStrict(root.optString("release_date"))
            val genreList = ArrayList<String>()
            val nested = root.optJSONObject("genres")?.optJSONArray("data")
            if (nested != null) {
                for (i in 0 until nested.length()) {
                    val name = nested.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                    if (name.isNotBlank() && name !in genreList) genreList.add(name)
                }
            }
            val direct = root.optJSONArray("genres")
            if (direct != null) {
                for (i in 0 until direct.length()) {
                    val obj = direct.optJSONObject(i)
                    val name = (obj?.optString("name") ?: direct.optString(i)).trim()
                    if (name.isNotBlank() && name !in genreList) genreList.add(name)
                }
            }
            val genre = genreList.firstOrNull().orEmpty()
            val cover = root.optString("cover_xl").ifBlank { root.optString("cover_big") }
            val title = root.optString("title").trim()
            val info = AlbumInfo(year, genre, cover, title, genreList)
            albumCache[albumId] = info
            return info
        } catch (e: IOException) {
            return null
        } finally {
            limiter.release()
        }
    }

    private fun fetchWithRetry(url: String): JSONObject? = HttpClient.getJson(url)

    private fun retryJson(url: String): JSONObject? = fetchWithRetry(url)

    private val contributorCache = ConcurrentHashMap<String, List<String>>()

    /** Reads the full contributors list of a track (Deezer's /track endpoint). */
    fun trackContributors(trackId: String): List<String> {
        if (trackId.isBlank()) return emptyList()
        contributorCache[trackId]?.let { return it }
        limiter.acquire()
        try {
            contributorCache[trackId]?.let { return it }
            val root = retryJson("https://api.deezer.com/track/$trackId") ?: return emptyList()
            if (root.has("error")) return emptyList()
            val out = ArrayList<String>()
            val arr = root.optJSONArray("contributors")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val name = arr.optJSONObject(i)?.optString("name")?.trim()
                    if (!name.isNullOrBlank()) out.add(name)
                }
            }
            if (out.isEmpty()) {
                val artist = root.optJSONObject("artist")?.optString("name")?.trim()
                if (!artist.isNullOrBlank()) out.add(artist)
            }
            contributorCache[trackId] = out
            return out
        } catch (e: IOException) {
            return emptyList()
        } finally {
            limiter.release()
        }
    }
}

/**
 * LRCLIB — free, keyless lyrics API. Used together with MusicBrainz language
 * metadata to detect the real song language from the actual lyrics words.
 */
object LrclibApi {
    data class LyricResult(
        val lyrics: String,
        val instrumental: Boolean = false
    )

    private val cache = ConcurrentHashMap<String, LyricResult>()
    private val miss = ConcurrentHashMap.newKeySet<String>()
    private val limiter = Semaphore(16, true)

    private fun key(artist: String, title: String, durationSec: Int = 0): String =
        artist.trim().lowercase() + "|" + title.trim().lowercase() + "|" + durationSec

    /**
     * Strict LRCLIB lookup: the returned record must match the artist name and
     * the file duration (±10 s). Instrumental tracks are reported explicitly.
     */
    fun lookup(
        artist: String,
        title: String,
        album: String = "",
        durationSec: Int = 0
    ): LyricResult? {
        val cleanArtist = FileNameParser.cleanForSearch(artist)
        val cleanTitle = FileNameParser.cleanForSearch(title)
        if (cleanTitle.isBlank()) return null
        val k = key(cleanArtist.ifBlank { "_" }, cleanTitle, durationSec.coerceAtLeast(0))
        cache[k]?.let { return it }
        if (miss.contains(k)) return null
        limiter.acquire()
        try {
            cache[k]?.let { return it }
            val base = "https://lrclib.net/api/get?track_name=${encodeQuery(title.trim())}" +
                (if (artist.isBlank()) "" else "&artist_name=${encodeQuery(artist.trim())}") +
                (if (album.isNotBlank()) "&album_name=${encodeQuery(album.trim())}" else "") +
                (if (durationSec > 0) "&duration=$durationSec" else "")
            var networkFailed = false
            var result: LyricResult? = null
            try {
                val root = fetchJson(base)
                if (root != null) {
                    result = validateRecord(root, artist, title, durationSec)
                }
                if (result == null) {
                    val search = "https://lrclib.net/api/search?track_name=${encodeQuery(cleanTitle)}" +
                        (if (cleanArtist.isNotBlank()) "&artist_name=${encodeQuery(cleanArtist)}" else "")
                    val arr = fetchArray(search)
                    if (arr != null) {
                        var best: LyricResult? = null
                        var bestDiff = Double.MAX_VALUE
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val candidate = validateRecord(o, artist, title, durationSec) ?: continue
                            val recDur = o.optDouble("duration", 0.0)
                            val diff = if (durationSec > 0 && recDur > 0.0) {
                                abs(recDur - durationSec)
                            } else 0.0
                            if (best == null || diff < bestDiff) {
                                best = candidate
                                bestDiff = diff
                            }
                        }
                        if (best != null) result = best
                    }
                }
            } catch (e: IOException) {
                networkFailed = true
            }
            if (result != null) {
                cache[k] = result
                if (result.lyrics.isNotBlank() && cleanArtist.isNotBlank()) {
                    LyricsStore.put(cleanArtist, cleanTitle, result.lyrics)
                }
                return result
            }
            if (!networkFailed) miss.add(k)
            return null
        } finally {
            limiter.release()
        }
    }

    private fun validateRecord(
        o: JSONObject?,
        queryArtist: String,
        queryTitle: String,
        durationSec: Int
    ): LyricResult? {
        if (o == null) return null
        val artistName = o.optString("artistName").trim()
        if (queryArtist.isBlank() || artistName.isBlank() ||
            !TrackMatcher.artistMatches(queryArtist, artistName)
        ) {
            return null
        }
        val trackName = o.optString("trackName").trim()
        if (trackName.isNotBlank() && !TrackMatcher.titleMatches(queryTitle, trackName)) {
            return null
        }
        if (durationSec > 0) {
            val recDuration = o.optDouble("duration", 0.0)
            if (recDuration <= 0.0) return null
            if (abs(recDuration - durationSec) > 10.0) return null
        }
        val instrumental = o.optBoolean("instrumental", false)
        val plain = o.optString("plainLyrics").trim()
        val synced = o.optString("syncedLyrics").trim()
        val lyrics = plain.ifBlank { synced }
        if (!instrumental && lyrics.isBlank()) return null
        return LyricResult(lyrics = lyrics, instrumental = instrumental)
    }

    /** Backwards-compatible helper returning only plain/synced lyrics. */
    fun getLyrics(
        artist: String,
        title: String,
        album: String = "",
        durationSec: Int = 0
    ): String = lookup(artist, title, album, durationSec)?.lyrics.orEmpty()

    private fun fetchJson(url: String): JSONObject? = HttpClient.getJson(url)

    private fun fetchArray(url: String): JSONArray? = HttpClient.getJsonArray(url)
}

/**
 * Last.fm top tags for a concrete track and for the artist. The API key is
 * optional (configured in Settings); without a key the other tag sources are
 * still combined.
 */
object LastFmApi {
    data class TagWeight(val name: String, val weight: Double)

    private val trackCache = ConcurrentHashMap<String, List<TagWeight>>()
    private val artistCache = ConcurrentHashMap<String, List<TagWeight>>()

    fun trackTopTags(artist: String, title: String, apiKey: String): List<TagWeight> {
        if (apiKey.isBlank() || artist.isBlank() || title.isBlank()) return emptyList()
        val k = apiKey.trim() + "|" + artist.trim().lowercase() + "|" + title.trim().lowercase()
        trackCache[k]?.let { return it }
        val url = "https://ws.audioscrobbler.com/2.0/?method=track.gettoptags" +
            "&artist=${encodeQuery(artist.trim())}&track=${encodeQuery(title.trim())}" +
            "&api_key=${encodeQuery(apiKey.trim())}&format=json&autocorrect=1"
        val tags = parseTags(fetch(url))
        if (tags.isNotEmpty()) trackCache[k] = tags
        return tags
    }

    fun artistTopTags(artist: String, apiKey: String): List<TagWeight> {
        if (apiKey.isBlank() || artist.isBlank()) return emptyList()
        val k = apiKey.trim() + "|" + artist.trim().lowercase()
        artistCache[k]?.let { return it }
        val url = "https://ws.audioscrobbler.com/2.0/?method=artist.gettoptags" +
            "&artist=${encodeQuery(artist.trim())}" +
            "&api_key=${encodeQuery(apiKey.trim())}&format=json&autocorrect=1"
        val tags = parseTags(fetch(url))
        if (tags.isNotEmpty()) artistCache[k] = tags
        return tags
    }

    private fun fetch(url: String): JSONObject? {
        return try {
            HttpClient.getJson(url)
        } catch (e: IOException) {
            null
        }
    }

    private fun parseTags(root: JSONObject?): List<TagWeight> {
        if (root == null || root.has("error")) return emptyList()
        val arr = root.optJSONObject("toptags")?.optJSONArray("tag") ?: return emptyList()
        val out = ArrayList<TagWeight>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name").trim()
            if (name.isBlank()) continue
            val count = o.optString("count").toDoubleOrNull()
                ?: o.optInt("count", 0).toDouble()
            val weight = if (count > 0.0) count else 1.0
            out.add(TagWeight(name, weight))
        }
        return out
    }
}

/**
 * AcoustID lookup. Requires a real Chromaprint fingerprint generated by
 * [AudioFingerprint].
 */
object AcoustId {
    // Public application key embedded so recognition works out of the box.
    // Can be replaced by the user in Settings.
    const val DEFAULT_KEY = "dsewdZIhPR"

    data class Match(
        val score: Double,
        val candidate: Candidate
    )

    fun lookup(key: String, fingerprint: String, durationSec: Int): Candidate? {
        return lookupAll(key, fingerprint, durationSec).firstOrNull()?.candidate
    }

    /**
     * Returns multiple plausible AcoustID recordings (score >= 0.65), sorted by score.
     * Caller should disambiguate using duration/title/artist/popularity to avoid spoofed matches.
     */
    fun lookupAll(key: String, fingerprint: String, durationSec: Int): List<Match> {
        if (key.isBlank() || fingerprint.isBlank() || durationSec <= 0) return emptyList()
        val url = "https://api.acoustid.org/v2/lookup" +
            "?client=${encodeQuery(key)}&format=json" +
            "&meta=recordings+releasegroups+compress" +
            "&duration=$durationSec&fingerprint=${encodeQuery(fingerprint)}"
        val root = try {
            HttpClient.getJson(url)
        } catch (e: Exception) {
            return emptyList()
        } ?: return emptyList()
        if (root.optString("status") != "ok") return emptyList()
        val results = root.optJSONArray("results") ?: return emptyList()

        val scored = ArrayList<Pair<Double, JSONObject>>(results.length())
        for (i in 0 until results.length()) {
            val r = results.optJSONObject(i) ?: continue
            val score = r.optDouble("score", 0.0)
            if (score >= 0.65) scored.add(score to r)
        }
        scored.sortByDescending { it.first }
        val out = ArrayList<Match>()
        val seen = HashSet<String>()
        for ((score, resultObj) in scored.take(5)) {
            val recordings = resultObj.optJSONArray("recordings") ?: continue
            for (i in 0 until recordings.length()) {
                val rec = recordings.optJSONObject(i) ?: continue
                val title = rec.optString("title").trim()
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
                var album = ""
                var releaseGroupId = ""
                val groups = rec.optJSONArray("releasegroups")
                if (groups != null && groups.length() > 0) {
                    val g = groups.optJSONObject(0)
                    album = g?.optString("title")?.trim() ?: ""
                    releaseGroupId = g?.optString("id") ?: ""
                }
                val keyId = (rec.optString("id").ifBlank { "$artist|$title|$album" }).lowercase()
                if (!seen.add(keyId)) continue
                out.add(
                    Match(
                        score = score,
                        candidate = Candidate(
                            title = title,
                            artist = artist,
                            album = album,
                            source = "acoustid",
                            mbid = rec.optString("id"),
                            releaseGroupId = releaseGroupId,
                            contributors = contributors
                        )
                    )
                )
                if (out.size >= 8) return out
            }
        }
        return out
    }
}

/**
 * MusicBrainz fallback (throttled to 1 request/sec). Used only when iTunes and
 * Deezer did not produce a strict match, or to enrich an AcoustID result.
 */
object MusicBrainz {

    private val cacheLock = Any()
    private val releaseCache = HashMap<String, Candidate>()

    fun searchCandidates(title: String, artist: String, albumHint: String): List<Candidate> {
        val cleanTitle = FileNameParser.cleanForSearch(title)
        if (cleanTitle.isBlank()) return emptyList()
        val results = searchOnce(cleanTitle, artist, albumHint).toMutableList()
        if (results.isEmpty() && artist.isNotBlank()) {
            results.addAll(searchOnce(cleanTitle, "", albumHint))
        }
        return results
    }

    private fun searchOnce(title: String, artist: String, albumHint: String): List<Candidate> {
        val query = buildString {
            append("recording:\"").append(escape(title)).append("\"")
            if (artist.isNotBlank()) {
                append(" AND artist:\"").append(escape(artist)).append("\"")
            }
        }
        val url = "https://musicbrainz.org/ws/2/recording/?query=${encodeQuery(query)}" +
            "&fmt=json&limit=5"
        val root = HttpClient.getJson(url, throttle = true) ?: return emptyList()
        val recordings = root.optJSONArray("recordings") ?: return emptyList()
        val out = ArrayList<Candidate>()
        for (i in 0 until recordings.length()) {
            val rec = recordings.optJSONObject(i) ?: continue
            val score = rec.optDouble("score", 0.0)
            if (score < 50.0) continue
            val recTitle = rec.optString("title").trim()
            if (recTitle.isBlank()) continue
            val duration = rec.optLong("length", 0L)
            if (duration <= 0L) continue

            var artistOut = parseArtistCredit(rec)
            if (artistOut.isBlank()) artistOut = artist

            var album = ""
            var year = 0
            var releaseId = ""
            var groupId = ""
            var country = ""
            val releases = rec.optJSONArray("releases")
            if (releases != null && releases.length() > 0) {
                var bestRelease: JSONObject? = null
                var bestYear = Int.MAX_VALUE
                for (j in 0 until releases.length()) {
                    val r = releases.optJSONObject(j) ?: continue
                    val rg = r.optJSONObject("release-group")
                    val dateYear = parseYearStrict(r.optString("date"))
                    val groupYear = parseYearStrict(rg?.optString("first-release-date") ?: "")
                    var y = dateYear
                    if (groupYear > 0 && (y == 0 || groupYear < y)) y = groupYear
                    val rTitle = r.optString("title").trim()
                    val preferHint = albumHint.isNotBlank() && rTitle.equals(albumHint, true)
                    val better = bestRelease == null ||
                        (y > 0 && y < bestYear) ||
                        (y == bestYear && preferHint)
                    if (better) {
                        bestRelease = r
                        bestYear = if (y > 0) y else Int.MAX_VALUE
                    }
                }
                if (bestRelease != null) {
                    album = bestRelease.optString("title").trim()
                    releaseId = bestRelease.optString("id")
                    val rg = bestRelease.optJSONObject("release-group")
                    groupId = rg?.optString("id") ?: ""
                    country = bestRelease.optString("country").trim()
                    val d = parseYearStrict(bestRelease.optString("date"))
                    val g = parseYearStrict(rg?.optString("first-release-date") ?: "")
                    year = when {
                        d > 0 && g > 0 -> minOf(d, g)
                        d > 0 -> d
                        else -> g
                    }
                }
            }
            if (year == 0) {
                year = parseYearStrict(rec.optString("first-release-date"))
            }
            out.add(
                Candidate(
                    title = recTitle,
                    artist = artistOut,
                    album = album,
                    year = year,
                    genre = pickGenre(rec),
                    durationMs = duration,
                    source = "musicbrainz",
                    country = country,
                    mbid = rec.optString("id"),
                    releaseId = releaseId,
                    releaseGroupId = groupId
                )
            )
        }
        return out
    }

    fun byRecordingId(recordingId: String): Candidate? {
        if (recordingId.isBlank()) return null
        val url = "https://musicbrainz.org/ws/2/recording/$recordingId" +
            "?inc=releases+artist-credits+genres+tags&fmt=json"
        val rec = HttpClient.getJson(url, throttle = true) ?: return null
        val title = rec.optString("title").trim()
        if (title.isBlank()) return null
        var artist = parseArtistCredit(rec)
        val duration = rec.optLong("length", 0L)
        var album = ""
        var year = 0
        var releaseId = ""
        var groupId = ""
        var country = ""
        val releases = rec.optJSONArray("releases")
        if (releases != null) {
            var bestYear = Int.MAX_VALUE
            for (j in 0 until releases.length()) {
                val r = releases.optJSONObject(j) ?: continue
                val rg = r.optJSONObject("release-group")
                val d = parseYearStrict(r.optString("date"))
                val g = parseYearStrict(rg?.optString("first-release-date") ?: "")
                val y = when {
                    d > 0 && g > 0 -> minOf(d, g)
                    d > 0 -> d
                    else -> g
                }
                val effective = if (y > 0) y else Int.MAX_VALUE
                if (effective < bestYear) {
                    bestYear = effective
                    album = r.optString("title").trim()
                    releaseId = r.optString("id")
                    groupId = rg?.optString("id") ?: ""
                    country = r.optString("country").trim()
                    if (y > 0) year = y
                }
            }
        }
        if (artist.isBlank()) artist = ""
        return Candidate(
            title = title,
            artist = artist,
            album = album,
            year = year,
            genre = pickGenre(rec),
            durationMs = duration,
            source = "musicbrainz",
            country = country,
            mbid = rec.optString("id"),
            releaseId = releaseId,
            releaseGroupId = groupId
        )
    }

    fun recordingGenres(recordingId: String): List<String> {
        if (recordingId.isBlank()) return emptyList()
        val url = "https://musicbrainz.org/ws/2/recording/$recordingId?inc=genres+tags&fmt=json"
        val rec = try {
            HttpClient.getJson(url, throttle = true)
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        return extractTagNames(rec)
    }

    fun artistGenres(artist: String): List<String> {
        val clean = FileNameParser.cleanForSearch(artist)
        if (clean.isBlank()) return emptyList()
        val query = "artist:\"${escape(clean)}\""
        val url = "https://musicbrainz.org/ws/2/artist/?query=${encodeQuery(query)}&fmt=json&limit=1"
        val root = try {
            HttpClient.getJson(url, throttle = true)
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        val first = root.optJSONArray("artists")?.optJSONObject(0) ?: return emptyList()
        val artistId = first.optString("id")
        if (artistId.isBlank()) return emptyList()
        val detailsUrl = "https://musicbrainz.org/ws/2/artist/$artistId?inc=genres+tags&fmt=json"
        val details = try {
            HttpClient.getJson(detailsUrl, throttle = true)
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        return extractTagNames(details)
    }

    fun releaseLanguage(releaseId: String): String {
        if (releaseId.isBlank()) return ""
        val url = "https://musicbrainz.org/ws/2/release/$releaseId?inc=release-groups&fmt=json"
        val root = try {
            HttpClient.getJson(url, throttle = true)
        } catch (e: Exception) {
            null
        } ?: return ""
        val langCode = root.optJSONObject("text-representation")?.optString("language") ?: ""
        return LanguageDetector.fromCode(langCode)
    }

    private fun extractTagNames(obj: JSONObject?): List<String> {
        if (obj == null) return emptyList()
        val out = LinkedHashSet<String>()
        fun collect(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name").trim()
                if (name.isNotBlank()) out.add(name)
            }
        }
        collect(obj.optJSONArray("genres"))
        collect(obj.optJSONArray("tags"))
        return out.toList()
    }

    fun enrich(candidate: Candidate): Candidate {
        val releaseId = candidate.releaseId
        if (releaseId.isNotBlank()) {
            synchronized(cacheLock) { releaseCache[releaseId] }?.let { cached ->
                return candidate.copy(
                    album = candidate.album.ifBlank { cached.album },
                    year = when {
                        candidate.year > 0 && cached.year > 0 -> minOf(candidate.year, cached.year)
                        candidate.year > 0 -> candidate.year
                        else -> cached.year
                    },
                    genre = candidate.genre.ifBlank { cached.genre },
                    country = candidate.country.ifBlank { cached.country },
                    language = candidate.language.ifBlank { cached.language },
                    releaseGroupId = candidate.releaseGroupId.ifBlank { cached.releaseGroupId }
                )
            }
            val url = "https://musicbrainz.org/ws/2/release/$releaseId" +
                "?inc=genres+tags+release-groups+artist-credits&fmt=json"
            val root = HttpClient.getJson(url, throttle = true)
            if (root != null) {
                var genre = pickGenre(root)
                val rg = root.optJSONObject("release-group")
                if (genre.isBlank()) genre = pickGenre(rg)
                val country = root.optString("country").trim()
                val langCode = root.optJSONObject("text-representation")
                    ?.optString("language") ?: ""
                val language = LanguageDetector.fromCode(langCode)
                val title = root.optString("title").trim()
                val groupId = rg?.optString("id") ?: ""
                val originalYear = parseYearStrict(rg?.optString("first-release-date") ?: "")
                val releaseYear = parseYearStrict(root.optString("date"))
                var year = candidate.year
                if (originalYear > 0 && (year == 0 || originalYear < year)) year = originalYear
                if (year == 0 && releaseYear > 0) year = releaseYear
                val cached = Candidate(
                    title = candidate.title,
                    artist = candidate.artist,
                    album = title,
                    year = year,
                    genre = genre,
                    durationMs = candidate.durationMs,
                    source = "musicbrainz",
                    country = country,
                    language = language,
                    mbid = candidate.mbid,
                    releaseId = releaseId,
                    releaseGroupId = groupId
                )
                synchronized(cacheLock) { releaseCache[releaseId] = cached }
                return candidate.copy(
                    album = candidate.album.ifBlank { title },
                    year = year,
                    genre = candidate.genre.ifBlank { genre },
                    country = candidate.country.ifBlank { country },
                    language = candidate.language.ifBlank { language },
                    releaseGroupId = candidate.releaseGroupId.ifBlank { groupId }
                )
            }
        }
        if (candidate.genre.isBlank() && candidate.releaseGroupId.isNotBlank()) {
            val url = "https://musicbrainz.org/ws/2/release-group/${candidate.releaseGroupId}" +
                "?inc=genres+tags&fmt=json"
            val rg = HttpClient.getJson(url, throttle = true)
            if (rg != null) {
                val genre = pickGenre(rg)
                val originalYear = parseYearStrict(rg.optString("first-release-date"))
                var year = candidate.year
                if (originalYear > 0 && (year == 0 || originalYear < year)) year = originalYear
                return candidate.copy(genre = genre, year = year)
            }
        }
        return candidate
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

    private fun pickGenre(obj: JSONObject?): String {
        if (obj == null) return ""
        val fromGenres = bestTag(obj.optJSONArray("genres"))
        if (fromGenres.isNotBlank()) return fromGenres
        return bestTag(obj.optJSONArray("tags"))
    }

    private fun bestTag(arr: JSONArray?): String {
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
        if (bestName.isBlank()) return ""
        return bestName.replaceFirstChar { it.uppercase() }
    }

    private val artistCountryCache = ConcurrentHashMap<String, String>()
    private val artistCountryMiss = ConcurrentHashMap.newKeySet<String>()

    /** Country of origin of the artist (ISO code) for language disambiguation. */
    fun artistCountry(artist: String): String {
        val clean = FileNameParser.cleanForSearch(artist)
        if (clean.isBlank()) return ""
        val key = clean.lowercase()
        artistCountryCache[key]?.let { return it }
        if (artistCountryMiss.contains(key)) return ""
        val query = "artist:\"${escape(clean)}\""
        val url = "https://musicbrainz.org/ws/2/artist/?query=${encodeQuery(query)}&fmt=json&limit=1"
        val root = HttpClient.getJson(url, throttle = true)
        if (root == null) {
            artistCountryMiss.add(key)
            return ""
        }
        val first = root.optJSONArray("artists")?.optJSONObject(0)
        if (first == null) {
            artistCountryMiss.add(key)
            return ""
        }
        val score = first.optInt("score", 0)
        if (score in 1..49) {
            artistCountryMiss.add(key)
            return ""
        }
        var country = first.optString("country").trim()
        if (country.isBlank()) {
            val area = first.optJSONObject("area")
            val codes = area?.optJSONArray("iso-3166-1-codes")
            if (codes != null && codes.length() > 0) {
                country = codes.optString(0).trim()
            }
        }
        if (country.isNotBlank()) {
            artistCountryCache[key] = country
            return country
        }
        artistCountryMiss.add(key)
        return ""
    }

    private fun escape(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")
}

object CoverArt {
    /** Downloads a cover from an exact candidate URL (iTunes 600x600 / Deezer 1000x1000). */
    fun downloadUrl(context: Context, uri: String, url: String): String {
        if (url.isBlank()) return ""
        return try {
            val bytes = HttpClient.getBytes(url, "image/*") ?: return ""
            if (!looksLikeImage(bytes)) return ""
            MetadataStore.saveCover(context, uri, bytes)
        } catch (e: Exception) {
            ""
        }
    }

    /** Cover Art Archive fallback (MusicBrainz / AcoustID results). */
    fun download(context: Context, uri: String, releaseId: String, releaseGroupId: String): String {
        val urls = ArrayList<String>()
        if (releaseId.isNotBlank()) {
            urls.add("https://coverartarchive.org/release/$releaseId/front-500")
            urls.add("https://coverartarchive.org/release/$releaseId/front")
        }
        if (releaseGroupId.isNotBlank()) {
            urls.add("https://coverartarchive.org/release-group/$releaseGroupId/front-500")
        }
        for (url in urls) {
            try {
                val bytes = HttpClient.getBytes(url, "image/*") ?: continue
                if (!looksLikeImage(bytes)) continue
                return MetadataStore.saveCover(context, uri, bytes)
            } catch (e: Exception) {
                continue
            }
        }
        return ""
    }

    fun looksLikeImage(b: ByteArray): Boolean {
        if (b.size < 512) return false
        val jpeg = b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()
        val png = b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()
        val webp = b.size > 12 && b[0] == 'R'.code.toByte() &&
            b[1] == 'I'.code.toByte() && b[8] == 'W'.code.toByte()
        return jpeg || png || webp
    }
}

/** Manual "find cover by title" helper used by the metadata editor. */
object CoverFinder {
    fun findBytes(title: String, artist: String, durationMs: Long): ByteArray? {
        val cleanTitle = FileNameParser.cleanForSearch(title)
        val cleanArtist = FileNameParser.cleanForSearch(artist)
        if (cleanTitle.isBlank()) return null
        val queries = ArrayList<String>()
        val full = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
        if (full.isNotBlank()) queries.add(full)
        if (queries.none { it.equals(cleanTitle, true) }) queries.add(cleanTitle)
        val candidates = ArrayList<Candidate>()
        for (q in queries) {
            try {
                candidates.addAll(ItunesApi.search(q))
            } catch (e: Exception) {
            }
            try {
                candidates.addAll(DeezerApi.searchBasic(q))
            } catch (e: Exception) {
            }
        }
        val matched = candidates.filter { c ->
            if (c.coverUrl.isBlank()) return@filter false
            if (!TrackMatcher.titleMatches(cleanTitle, c.title)) return@filter false
            if (cleanArtist.isNotBlank() &&
                !TrackMatcher.artistMatches(cleanArtist, c.artist)
            ) return@filter false
            if (durationMs > 0L &&
                !TrackMatcher.durationMatches(durationMs, c.durationMs)
            ) return@filter false
            true
        }
        val sorted = matched.sortedByDescending { c ->
            var score = TrackMatcher.similarity(
                TrackMatcher.normalize(cleanTitle), TrackMatcher.normalize(c.title)
            )
            if (cleanArtist.isNotBlank() && TrackMatcher.artistMatches(cleanArtist, c.artist)) {
                score += 0.4
            }
            if (durationMs > 0L && c.durationMs > 0L &&
                TrackMatcher.durationMatches(durationMs, c.durationMs)
            ) {
                score += 0.5
            }
            if (c.year in 1850..2100) score += 0.01
            score
        }
        for (c in sorted.take(5)) {
            try {
                val bytes = HttpClient.getBytes(c.coverUrl, "image/*") ?: continue
                if (CoverArt.looksLikeImage(bytes)) return bytes
            } catch (e: Exception) {
            }
        }
        return null
    }
}
