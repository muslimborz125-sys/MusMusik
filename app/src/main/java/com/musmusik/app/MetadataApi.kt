package com.musmusik.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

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
 * Strict global rate limiter: AcoustID / MusicBrainz allow at most one request
 * per second. Every outgoing request goes through this gate (1.1 s spacing).
 */
object ApiThrottle {
    private const val MIN_INTERVAL_MS = 1100L
    private var lastRequestAt = 0L

    @Synchronized
    fun awaitSlot() {
        val now = System.currentTimeMillis()
        val wait = lastRequestAt + MIN_INTERVAL_MS - now
        if (wait > 0) {
            try {
                Thread.sleep(wait)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        lastRequestAt = System.currentTimeMillis()
    }
}

object HttpClient {
    private const val USER_AGENT = "MusMusik/1.0 (https://github.com/musmusik-app/musmusik)"
    private const val TIMEOUT_MS = 20000

    fun getBytes(url: String, accept: String = "application/json"): ByteArray? {
        ApiThrottle.awaitSlot()
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", accept)
            val code = conn.responseCode
            if (code in 200..299) {
                return conn.inputStream.use { it.readBytes() }
            }
            // Transient server/rate-limit errors must retry later, not be cached as "not found".
            if (code == 429 || code == 503 || code >= 500) {
                throw java.io.IOException("HTTP $code for $url")
            }
            return null
        } catch (e: java.io.IOException) {
            throw e
        } catch (e: Exception) {
            throw java.io.IOException("Network error for $url: ${e.message}", e)
        } finally {
            try {
                conn?.disconnect()
            } catch (e: Exception) {
            }
        }
    }

    fun getJson(url: String): JSONObject? {
        val bytes = getBytes(url) ?: return null
        return try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * AcoustID web service client. Lookups require a Chromaprint fingerprint
 * (see [AudioFingerprint]); the scanner uses this path when a fingerprint is
 * available and falls back to MusicBrainz text search otherwise.
 */
object AcoustId {
    // Public application key embedded so recognition works out of the box.
    // Can be replaced by the user in Settings.
    const val DEFAULT_KEY = "dsewdZIhPR"

    fun lookup(key: String, fingerprint: String, durationSec: Int): Recognition? {
        if (key.isBlank() || fingerprint.isBlank() || durationSec <= 0) return null
        val encKey = enc(key)
        val encFp = enc(fingerprint)
        val url = "https://api.acoustid.org/v2/lookup" +
            "?client=$encKey&format=json" +
            "&meta=recordings+releasegroups+compress" +
            "&duration=$durationSec&fingerprint=$encFp"
        val root = HttpClient.getJson(url) ?: return null
        if (root.optString("status") != "ok") return null
        val results = root.optJSONArray("results") ?: return null
        var bestJson: JSONObject? = null
        var bestScore = 0.0
        for (i in 0 until results.length()) {
            val r = results.optJSONObject(i) ?: continue
            val score = r.optDouble("score", 0.0)
            if (score >= 0.5 && score > bestScore) {
                bestScore = score
                bestJson = r
            }
        }
        val best = bestJson ?: return null
        val recordings = best.optJSONArray("recordings") ?: return null
        for (i in 0 until recordings.length()) {
            val rec = recordings.optJSONObject(i) ?: continue
            val title = rec.optString("title")
            if (title.isBlank()) continue
            var artist = ""
            val artists = rec.optJSONArray("artists")
            if (artists != null && artists.length() > 0) {
                artist = artists.optJSONObject(0)?.optString("name") ?: ""
            }
            var album = ""
            var releaseGroupId = ""
            val groups = rec.optJSONArray("releasegroups")
            if (groups != null && groups.length() > 0) {
                val g = groups.optJSONObject(0)
                album = g?.optString("title") ?: ""
                releaseGroupId = g?.optString("id") ?: ""
            }
            return Recognition(
                title = title,
                artist = artist,
                album = album,
                year = 0,
                genre = "",
                language = "",
                releaseId = "",
                releaseGroupId = releaseGroupId,
                recordingId = rec.optString("id"),
                score = bestScore * 100.0,
                source = "acoustid"
            )
        }
        return null
    }

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
}

/**
 * Hook for Chromaprint audio fingerprint extraction. The project does not ship
 * a native Chromaprint library, so [generate] currently reports that no
 * fingerprint is available; the scanner then falls back to filename/tag search.
 */
object AudioFingerprint {
    fun generate(path: String): String? {
        if (path.isBlank()) return null
        return null
    }
}

data class Recognition(
    val title: String,
    val artist: String,
    val album: String,
    val year: Int,
    val genre: String,
    val language: String,
    val releaseId: String,
    val releaseGroupId: String,
    val recordingId: String,
    val score: Double,
    val source: String
)

object MusicBrainz {

    private val releaseCache = HashMap<String, Pair<String, String>>()
    private val cacheLock = Any()

    fun search(title: String, artist: String, albumHint: String): Recognition? {
        val cleanTitle = FileNameParser.cleanForSearch(title)
        if (cleanTitle.isBlank()) return null
        val first = searchOnce(cleanTitle, artist, albumHint)
        if (first != null) return first
        if (artist.isNotBlank()) {
            return searchOnce(cleanTitle, "", albumHint)
        }
        return null
    }

    private fun searchOnce(title: String, artist: String, albumHint: String): Recognition? {
        val query = buildString {
            append("recording:\"").append(escape(title)).append("\"")
            if (artist.isNotBlank()) {
                append(" AND artist:\"").append(escape(artist)).append("\"")
            }
        }
        val encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        val url = "https://musicbrainz.org/ws/2/recording/?query=$encoded&fmt=json&limit=3"
        val root = HttpClient.getJson(url) ?: return null
        val recordings = root.optJSONArray("recordings") ?: return null
        if (recordings.length() == 0) return null

        var chosen: JSONObject? = null
        var chosenScore = 0.0
        var chosenAlbum = ""
        var chosenReleaseId = ""
        var chosenGroupId = ""
        var chosenYear = 0
        for (i in 0 until recordings.length()) {
            val rec = recordings.optJSONObject(i) ?: continue
            val score = rec.optDouble("score", 0.0)
            if (score < 50.0) continue
            val recTitle = rec.optString("title")
            if (recTitle.isBlank()) continue
            if (!titleMatches(title, recTitle)) continue

            var album = ""
            var year = 0
            var releaseId = ""
            var groupId = ""
            val releases = rec.optJSONArray("releases")
            if (releases != null && releases.length() > 0) {
                var picked: JSONObject? = null
                for (j in 0 until releases.length()) {
                    val r = releases.optJSONObject(j) ?: continue
                    val rTitle = r.optString("title")
                    if (albumHint.isNotBlank() && rTitle.equals(albumHint, true)) {
                        picked = r
                        break
                    }
                    if (picked == null) picked = r
                }
                picked?.let { r ->
                    album = r.optString("title")
                    year = parseYear(r.optString("date"))
                    releaseId = r.optString("id")
                    val rg = r.optJSONObject("release-group")
                    groupId = rg?.optString("id") ?: ""
                }
            }
            if (chosen == null || score > chosenScore) {
                chosen = rec
                chosenScore = score
                chosenAlbum = album
                chosenReleaseId = releaseId
                chosenGroupId = groupId
                chosenYear = year
            }
        }
        val rec = chosen ?: return null

        var artistOut = parseArtistCredit(rec)
        if (artistOut.isBlank()) artistOut = artist
        var titleOut = rec.optString("title")
        if (titleOut.isBlank()) titleOut = title
        var genre = pickGenre(rec)
        var language = ""

        if (chosenReleaseId.isNotBlank() && (genre.isBlank() || language.isBlank())) {
            val info = releaseInfo(chosenReleaseId)
            if (genre.isBlank()) genre = info.first
            language = info.second
        }
        if (genre.isBlank() && chosenGroupId.isNotBlank()) {
            genre = releaseGroupGenre(chosenGroupId)
        }

        return Recognition(
            title = titleOut,
            artist = artistOut,
            album = chosenAlbum,
            year = chosenYear,
            genre = genre,
            language = language,
            releaseId = chosenReleaseId,
            releaseGroupId = chosenGroupId,
            recordingId = rec.optString("id"),
            score = chosenScore,
            source = "musicbrainz"
        )
    }

    private fun releaseInfo(releaseId: String): Pair<String, String> {
        synchronized(cacheLock) {
            releaseCache[releaseId]?.let { return it }
        }
        val url = "https://musicbrainz.org/ws/2/release/$releaseId" +
            "?inc=genres+tags+release-groups+artist-credits&fmt=json"
        val root = HttpClient.getJson(url) ?: return Pair("", "")
        var genre = pickGenre(root)
        if (genre.isBlank()) genre = pickGenre(root.optJSONObject("release-group"))
        val tr = root.optJSONObject("text-representation")
        val langCode = tr?.optString("language") ?: ""
        val language = LanguageDetector.fromCode(langCode)
        val result = Pair(genre, language)
        synchronized(cacheLock) { releaseCache[releaseId] = result }
        return result
    }

    private fun releaseGroupGenre(releaseGroupId: String): String {
        val key = "rg:$releaseGroupId"
        synchronized(cacheLock) {
            releaseCache[key]?.let { return it.first }
        }
        val url = "https://musicbrainz.org/ws/2/release-group/$releaseGroupId?inc=genres+tags&fmt=json"
        val root = HttpClient.getJson(url) ?: return ""
        val genre = pickGenre(root)
        synchronized(cacheLock) { releaseCache[key] = Pair(genre, "") }
        return genre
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

    private fun parseYear(date: String): Int {
        if (date.length < 4) return 0
        return date.substring(0, 4).toIntOrNull() ?: 0
    }

    private fun titleMatches(query: String, found: String): Boolean {
        val a = normalize(query)
        val b = normalize(found)
        if (a.isBlank() || b.isBlank()) return false
        if (a == b) return true
        if (a.contains(b) || b.contains(a)) return true
        val wa = a.split(" ").filter { it.length > 1 }
        val wb = b.split(" ").filter { it.length > 1 }.toSet()
        if (wa.isEmpty() || wb.isEmpty()) return true
        val common = wa.count { it in wb }
        return common * 2 >= minOf(wa.size, wb.size)
    }

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun escape(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")
}

object CoverArt {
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
                // Cover is optional: keep recognized metadata even if the image
                // server is temporarily unavailable.
                continue
            }
        }
        return ""
    }

    private fun looksLikeImage(b: ByteArray): Boolean {
        if (b.size < 512) return false
        val jpeg = b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()
        val png = b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()
        val webp = b.size > 12 && b[0] == 'R'.code.toByte() && b[1] == 'I'.code.toByte() && b[8] == 'W'.code.toByte()
        return jpeg || png || webp
    }
}

object MetadataRecognizer {

    fun recognize(context: Context, track: ScanTrack, apiKey: String): TrackMeta? {
        var tagTitle = track.tagTitle.trim()
        var tagArtist = track.tagArtist.trim()
        if (FileNameParser.looksBad(tagTitle)) tagTitle = ""
        if (tagArtist.equals("Неизвестный исполнитель", true) || tagArtist == "<unknown>") tagArtist = ""

        val parsed = FileNameParser.parse(track.displayName, track.path)
        var title = tagTitle
        var artist = tagArtist
        if (title.isBlank() || FileNameParser.isFileNameLike(title, track.displayName)) {
            if (parsed.first.isNotBlank()) title = parsed.first
        }
        if (artist.isBlank()) artist = parsed.second
        if (title.isBlank()) return null

        var rec: Recognition? = null

        // 1) AcoustID audio fingerprint lookup (when a fingerprint is available).
        val fingerprint = AudioFingerprint.generate(track.path)
        val durationSec = (track.duration / 1000).toInt()
        if (!fingerprint.isNullOrBlank() && apiKey.isNotBlank() && durationSec > 0) {
            rec = AcoustId.lookup(apiKey, fingerprint, durationSec)
        }

        // 2) Fallback: MusicBrainz text search by tags / filename.
        if (rec == null) {
            rec = MusicBrainz.search(title, artist, track.tagAlbum)
        }

        if (rec == null) {
            // Nothing found online: still fix an obviously broken filename.
            val rawTitle = track.tagTitle.trim()
            val needsFix = FileNameParser.looksBad(rawTitle) ||
                FileNameParser.isFileNameLike(rawTitle, track.displayName) ||
                tagArtist.isBlank()
            if (needsFix && parsed.first.isNotBlank()) {
                return TrackMeta(
                    title = parsed.first,
                    artist = parsed.second,
                    album = track.tagAlbum.trim(),
                    year = track.tagYear,
                    genre = track.tagGenre.trim(),
                    language = LanguageDetector.detect(parsed.first, parsed.second),
                    source = MetadataStore.SOURCE_NONE,
                    updatedAt = System.currentTimeMillis()
                )
            }
            return null
        }

        val language = rec.language.ifBlank {
            LanguageDetector.detect(rec.title, rec.artist, rec.album)
        }

        val coverPath = CoverArt.download(
            context, track.uri, rec.releaseId, rec.releaseGroupId
        )

        return TrackMeta(
            title = rec.title.ifBlank { title },
            artist = rec.artist.ifBlank { artist },
            album = rec.album.ifBlank { track.tagAlbum.trim() },
            year = if (rec.year > 0) rec.year else track.tagYear,
            genre = rec.genre.ifBlank { track.tagGenre.trim() },
            language = language.ifBlank { LanguageDetector.detect(rec.title, rec.artist, rec.album) },
            coverPath = coverPath,
            source = MetadataStore.SOURCE_ONLINE,
            mbid = rec.recordingId,
            updatedAt = System.currentTimeMillis()
        )
    }
}
