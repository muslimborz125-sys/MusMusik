package com.musmusik.app

object FileNameParser {

    private val junkBrackets = safeRegex(
        "(?iu)\\s*[\\[(][^\\])]*(official|lyrics?|audio|video|visualizer|remaster(?:ed)?(?:\\s*\\d{4})?|" +
            "bass\\s*boost(?:ed)?|slowed|reverb|nightcore|sped\\s*up|speed\\s*up|" +
            "single\\s+mix|single\\s+version|radio\\s+edit|original\\s+mix|extended\\s+mix|" +
            "original\\s+motion\\s+picture|motion\\s+picture|soundtrack|\\bost\\b|" +
            "album\\s+version|hq|hd|mv|clip|music video|премьера|клип|премьера клипа|" +
            "лучших\\s+песен|сборник|drivemusic|mp3xa|\\bcover\\b|" +
            "\\d{2,3}\\s*(?:kbps|kbit(?:/s)?)|\\b(?:flac|alac|mp3|wav|m4a|aac|opus|ogg)\\b|" +
            "free\\s+download|download|vk\\.com|t\\.me|telegram)[^\\])]*[\\])]"
    )
    private val coverBracket = safeRegex("(?iu)\\s*[\\[(]([^\\])]+?)\\s+cover[\\])]")
    private val leadingBracket = safeRegex("^\\s*[\\[(]([^\\])]{1,80})[\\])]\\s+")
    private val leadingDescriptorParen = safeRegex("^\\s*\\(([^()]{1,100})\\)\\s+(.+)$")
    private val leadingDescriptorSquare = safeRegex("^\\s*\\[([^\\[\\]]{1,100})\\]\\s+(.+)$")
    private val leadingDecor = safeRegex("^[\\s\"'“”‘’`´►▶▸▹▻•●○★☆♪♫♬♩]+")
    private val artistDashTail = safeRegex("\\s+[-–—]\\s+")
    private val leadingPunctuation = safeRegex("^[\\s(\\[{,;]+")
    private val trailingPunctuation = safeRegex("[\\s)\\]},;]+$")
    private val leadingNoiseWords = safeRegex(
        "(?iu)(?:лучших\\s+песен|лучшие\\s+песни|сборник|best|hits|top|bass\\s*boost|" +
            "slowed|reverb|nightcore|speed\\s*up|official|lyrics?|audio|video|clip|" +
            "remaster|single\\s+mix|radio\\s+edit|original\\s+motion\\s+picture|" +
            "soundtrack|\\bost\\b|cover)"
    )
    private val acronymBracket = safeRegex("^(?:[\\p{L}\\p{N}]\\.){2,}[\\p{L}\\p{N}]?\\.?$")
    private val bracketYear = safeRegex("\\s*[\\[(]\\s*(?:19[5-9]\\d|20(?:[0-1]\\d|2[0-6]))\\s*[\\])]")
    private val explicitYearRegex = safeRegex("(?<!\\d)(?:19[5-9]\\d|20(?:[0-1]\\d|2[0-6]))(?!\\d)")
    private val featBrackets = safeRegex(
        "(?iu)\\s*[\\[(](feat\\.?|ft\\.?|with|при участии)[^\\])]*[\\])]"
    )
    private val trackPrefix = safeRegex("^\\s*\\d{1,3}\\s*[\\.\\-–—\\)]\\s*")
    private val dashSplit = safeRegex("^(.{2,}?)\\s+[-–—]\\s+(.+)$")
    private val adDomain = safeRegex(
        "(?iu)\\s*[\\[(]?\\s*(?:https?://)?(?:www\\.)?(?:[a-z0-9*_-]+\\.)+(?:me|cc|ru|com|net|org|io|tv|fm|info|biz|xyz|top|site|online|club|link|pro|su|by|kz|ua)\\b/?[^\\s\\])]*\\s*[\\])]?"
    )
    private val techTail = safeRegex(
        "(?iu)(?:\\s*[\\[(]?\\s*(?:audio\\s*cutter|audiocutter|audio\\s*format|audioformat|cutter|convert(?:er)?|lyric\\s+video\\s+from.*|lyrics?\\s+video|official\\s+video|official\\s+audio|music\\s+video|video\\s+clip|клип|премьера\\s+клипа|audio)\\s*[\\])]?\\s*)+$"
    )
    private val techAny = safeRegex(
        "(?iu)\\b(?:audio\\s*cutter|audiocutter|audio\\s*format|audioformat|cutter|convert(?:er)?)\\b"
    )
    private val bitrateNoise = safeRegex(
        "(?iu)(?<![\\p{L}\\p{N}])\\d{2,3}\\s*(?:kbps|kbit/s|kbit)(?![\\p{L}\\p{N}])"
    )
    private val siteNoise = safeRegex(
        "(?iu)(?:https?://|www\\.)\\S+|\\b(?:t\\.me|vk\\.com|telegram\\.me)/\\S+"
    )
    private val featTail = safeRegex("(?iu)\\s+(?:feat\\.?|ft\\.?|при участии)\\s+.*$")
    private val unclosedBracket = safeRegex("\\s*[\\[(\\{][^\\])}]*$")
    private val emptyBrackets = safeRegex("\\(\\s*\\)|\\[\\s*\\]|\\{\\s*\\}")
    private val searchNoiseWords = safeRegex(
        "(?iu)russian\\s*music\\s*stars|lyrics?\\s*video|" +
            "\\b(?:official\\s+video|official\\s+audio|official)\\b"
    )
    // Junk words that should be stripped from search queries (user-requested).
    private val queryJunkWords = safeRegex(
        "(?iu)\\b(?:группа|песня|трек|музыка|слушать|скачать|полная\\s+версия|full|original|hq|hd)\\b"
    )
    private val unknownToken = safeRegex(
        "(?iu)<\\s*unknown\\s*>|\\bunknown(?:\\s+artist)?\\b|неизвестный\\s+исполнитель"
    )
    private val artistSeparator = safeRegex(
        "(?iu)\\s*(?:,|;|&|×|\\s+x\\s+|\\bfeat\\.?(?=\\s|$)|\\bfeature\\b|\\bft\\.?(?=\\s|$)|(?<=\\s)with(?=\\s)|(?<=\\s)vs\\.?(?=\\s|$))\\s*"
    )
    private val spaces = safeRegex("\\s+")
    private val backtick = safeRegex("[`´]")

    private val junkValues = setOf(
        "telegram", "telegram audio", "tg", "audios", "audio", "music", "musik",
        "download", "downloads", "download music", "downloads music", "music download",
        "bluetooth", "audiocutter", "audio cutter", "audioformat", "audio format",
        "unknown", "unknown artist", "unknown title", "<unknown>", "неизвестный исполнитель",
        "без названия", "untitled", "sdcard", "storage", "emulated", "0", "sound",
        "sounds", "voice", "voice notes", "record", "records", "recordings", "rec",
        "whatsapp", "whatsapp audio", "загрузки", "музыка", "аудио", "мои треки",
        "mymusic", "my music", "music files", "файлы", "прочее",
        "без альбома", "нет альбома", "unknown album", "no album", "album unknown",
        "<unknown album>", "неизвестный альбом", "unnamed", "unnamed album",
        "unnamed artist", "unknown_artist"
    )

    private val folderNames = setOf(
        "audios", "audio", "music", "musik", "mymusic", "my music", "music files",
        "telegram", "telegram audio", "tg", "download", "downloads", "download music",
        "downloads music", "music download", "bluetooth", "unnamed", "untitled",
        "sdcard", "storage", "emulated", "0", "whatsapp", "whatsapp audio",
        "recordings", "recording", "rec", "voice", "voice notes", "sounds", "sound",
        "files", "загрузки", "музыка", "аудио", "мои треки", "прочее"
    )

    private val typoPattern = safeRegex(
        "(?iu)\\b(?:camila\\s+cambelo|camila\\s+cabello|the\\s+weeknd|weeknd|" +
            "sean\\s+paul|dualipa|dua\\s+lipa|system\\s+of\\s+a\\s+down|" +
            "linkin\\s+park|imagine\\s+dragons)\\b"
    )

    private fun canonicalTypo(matched: String): String {
        val key = spaces.replace(matched.lowercase(), " ")
        return when (key) {
            "camila cambelo", "camila cabello" -> "Camila Cabello"
            "the weeknd", "weeknd" -> "The Weeknd"
            "sean paul" -> "Sean Paul"
            "dualipa", "dua lipa" -> "Dua Lipa"
            "system of a down" -> "System of a Down"
            "linkin park" -> "Linkin Park"
            "imagine dragons" -> "Imagine Dragons"
            else -> matched
        }
    }

    /** Extracts an explicit year (1950..2026) from a title/album/filename,
     * ignoring years hidden inside remaster/compilation/noise descriptors. */
    fun extractExplicitYear(vararg values: String?): Int {
        for (value in values) {
            if (value.isNullOrBlank()) continue
            var v = stripLeadingNoiseBrackets(value)
            v = v.replace(coverBracket, " ")
            v = v.replace(junkBrackets, " ")
            if (TrackMatcher.isCompilationAlbum(v)) continue
            val match = explicitYearRegex.find(v) ?: continue
            val y = match.value.toIntOrNull() ?: continue
            if (y in 1950..2026) return y
        }
        return 0
    }

    fun extractCoverArtist(value: String): String? {
        val m = coverBracket.find(value) ?: return null
        val artist = sanitize(m.groupValues[1].trim())
        return artist.takeIf { it.isNotBlank() && !isJunk(it) }
    }

    private fun isLeadingNoise(content: String): Boolean {
        val trimmed = content.trim()
        if (leadingNoiseWords.containsMatchIn(trimmed)) return true
        if (acronymBracket.matches(trimmed)) return true
        return false
    }

    private fun stripLeadingNoiseBrackets(input: String): String {
        var s = input
        while (true) {
            val m = leadingBracket.find(s) ?: break
            val content = m.groupValues[1]
            if (!isLeadingNoise(content)) break
            s = leadingBracket.replaceFirst(s, " ")
        }
        return s
    }

    private fun splitLeadingDescriptor(value: String): Pair<String, String>? {
        val trimmed = value.trim()
        val m = leadingDescriptorParen.find(trimmed)
            ?: leadingDescriptorSquare.find(trimmed)
            ?: return null
        val prefix = sanitize(m.groupValues[1])
        val rest = m.groupValues[2].trim()
        if (prefix.isBlank() || rest.isBlank()) return null
        return prefix to rest
    }

    private fun stripLeadingDecor(value: String): String =
        spaces.replace(leadingDecor.replace(value, ""), " ").trim()

    private fun stripLeadingDescriptorText(input: String): String {
        var s = input.trim()
        var guard = 0
        while (s.isNotBlank() && guard++ < 4) {
            val before = s
            splitLeadingDescriptor(s)?.let { (_, rest) -> s = rest }
            s = stripLeadingDecor(s)
            if (s == before) break
        }
        return s
    }

    data class CleanedTag(val value: String, val albumHint: String = "")

    /**
     * Cleans an embedded tag value: leading bracketed release/album prefixes
     * and decorative symbols (►, quotes, etc.) are stripped. The first prefix
     * is returned so callers can use it as an album hint when the tag has no
     * album of its own.
     */
    fun cleanTagValue(raw: String): CleanedTag {
        var s = raw.trim()
        var hint = ""
        var guard = 0
        while (s.isNotBlank() && guard++ < 4) {
            val before = s
            splitLeadingDescriptor(s)?.let { (prefix, rest) ->
                if (hint.isBlank()) hint = prefix
                s = rest
            }
            s = stripLeadingDecor(s)
            if (s == before) break
        }
        return CleanedTag(s.trim(), hint)
    }

    /**
     * Cleans an arbitrary embedded tag/title/artist value: strips bracketed
     * technical noise (bitrate/codec/site/official descriptors), URLs, control
     * characters and decorative separators while preserving infix "feat.".
     * Leading release-prefix hints are returned separately, as in
     * [cleanTagValue].
     */
    fun cleanMetadataValue(raw: String): CleanedTag {
        if (raw.isBlank()) return CleanedTag("", "")
        val noControl = raw.replace('\u0000', ' ')
            .replace(Regex("[\\p{Cntrl}]"), " ")
            .replace('_', ' ')
        val tag = cleanTagValue(noControl)
        var s = sanitize(tag.value)
        s = s.replace(junkBrackets, " ")
        s = s.replace(coverBracket, " ")
        s = s.replace(emptyBrackets, " ")
        s = s.replace(bitrateNoise, " ")
        s = s.replace(siteNoise, " ")
        s = s.replace(Regex("\\s+"), " ").trim()
        s = leadingPunctuation.replace(s, "").trim()
        s = trailingPunctuation.replace(s, "").trim()
        s = s.replace(Regex("^[\\-–—|~:;]+|[\\-–—|~:;]+$"), "").trim()
        return CleanedTag(spaces.replace(s, " ").trim(), tag.albumHint)
    }

    /** Album hint from a leading "(Album)" / "[Album]" filename descriptor. */
    fun leadingAlbumHint(displayName: String): String {
        if (displayName.isBlank()) return ""
        val base = displayName.substringBeforeLast('.').replace('_', ' ').replace('\\', ' ')
        var s = sanitize(base)
        s = stripLeadingDecor(s)
        val pair = splitLeadingDescriptor(s) ?: return ""
        val prefix = sanitize(pair.first)
        if (prefix.isBlank() || isJunk(prefix) || looksBad(prefix) ||
            isKnownFolderName(prefix) || prefix.matches(Regex("^\\d+$"))
        ) return ""
        return prefix
    }

    fun parse(displayName: String, path: String): Pair<String, String> {
        var name = displayName
        if (name.isBlank() && path.isNotBlank()) name = path.substringAfterLast('/')
        name = name.substringBeforeLast('.').replace('_', ' ')
        name = sanitize(name)
        val coverArtist = extractCoverArtist(name)
        name = name.replace(coverBracket, " ")
        name = stripLeadingNoiseBrackets(name)
        name = name.replace(junkBrackets, " ")
        name = name.replace(trackPrefix, " ")
        name = name.replace(Regex("(?iu)^\\s*\\[?audio\\]?\\s*"), " ")
        name = stripLeadingDescriptorText(name)
        name = spaces.replace(name, " ").trim()

        val m = dashSplit.find(name)
        if (m != null) {
            var artist = sanitize(m.groupValues[1].trim())
            var title = sanitize(m.groupValues[2].trim())
            // Filenames exported from some libraries start with a bracketed
            // album/release descriptor: "(Album Name) Artist - Title.mp3".
            // Strip that prefix from the artist; use it only as an album hint
            // via leadingAlbumHint(), never synthesize it here.
            val leadingDesc = splitLeadingDescriptor(artist)
            if (leadingDesc != null) {
                val rest = sanitize(leadingDesc.second)
                if (rest.isNotBlank() && !isJunk(rest)) artist = rest
            }
            if (artist.all { it.isDigit() } ||
                artist.matches(Regex("(?iu)(track|трек|audio)\\s*\\d+"))
            ) {
                artist = ""
            }
            if (title.isBlank()) title = artist
            if (artist.isBlank() || isJunk(artist) || isFolderLike(artist, path)) {
                return title to (coverArtist ?: "")
            }
            return title to artist
        }
        // Cover filenames like "Believer (Romy Wave Cover)" carry the cover
        // artist inside the bracket; pair it with the song title.
        if (coverArtist != null) return name to coverArtist
        // Never use the parent folder name as the artist.
        return name to ""
    }

    /** Last path segment of the parent directory ("/storage/.../Music/a.mp3" -> "Music"). */
    fun folderName(path: String): String =
        path.replace('\\', '/').substringBeforeLast('/', "")
            .substringAfterLast('/').trim()

    /**
     * True when [value] is a known storage folder name or equals the actual
     * parent folder of the track. Such values must never be shown as an album
     * or artist in place of real metadata.
     */
    fun isKnownFolderName(value: String): Boolean =
        value.trim().lowercase() in folderNames

    fun isFolderLike(value: String, path: String = "", includeKnownNames: Boolean = true): Boolean {
        val v = value.trim().lowercase()
        if (v.isBlank()) return false
        if (includeKnownNames && v in folderNames) return true
        val folder = folderName(path).lowercase()
        if (folder.isNotBlank()) {
            if (v == folder || v == folder.replace('_', ' ').trim()) return true
        }
        return false
    }

    private fun stripFolderNames(text: String, path: String): String {
        var s = text
        val names = LinkedHashSet<String>()
        val folder = folderName(path)
        if (folder.isNotBlank()) names.add(folder)
        names.addAll(folderNames)
        for (name in names) {
            if (name.isBlank()) continue
            s = s.replace(
                Regex("(?iu)(?<![\\p{L}\\p{N}])" + Regex.escape(name) + "(?![\\p{L}\\p{N}])"),
                " "
            )
        }
        return spaces.replace(s, " ").trim()
    }

    fun cleanForSearch(title: String, path: String = ""): String {
        var t = sanitize(title)
        t = t.replace(coverBracket, " ")
        t = stripLeadingNoiseBrackets(t)
        t = t.replace(featBrackets, " ")
        t = t.replace(junkBrackets, " ")
        t = t.replace(bracketYear, " ")
        t = t.replace(featTail, " ")
        t = t.replace(techTail, " ")
        t = t.replace(techAny, " ")
        t = t.replace(unclosedBracket, " ")
        t = t.replace(searchNoiseWords, " ")
        t = t.replace(queryJunkWords, " ")
        t = t.replace(unknownToken, " ")
        t = t.replace(Regex("[<>]"), " ")
        t = t.replace(emptyBrackets, " ")
        val withoutFolders = stripFolderNames(t, path)
        if (withoutFolders.isNotBlank()) t = withoutFolders
        t = spaces.replace(t, " ").trim()
        if (isJunk(t) || isGenericTitle(t)) return ""
        return t
    }

    fun sanitize(input: String): String {
        var s = input.replace('\\', ' ').replace(backtick, "")
        s = leadingDecor.replace(s, "")
        s = adDomain.replace(s, " ")
        s = siteNoise.replace(s, " ")
        s = bitrateNoise.replace(s, " ")
        s = techTail.replace(s, " ")
        s = techAny.replace(s, " ")
        s = spaces.replace(s, " ").trim()
        s = typoPattern.replace(s) { canonicalTypo(it.value) }
        return spaces.replace(s, " ").trim()
    }

    private fun cleanArtistToken(raw: String): String {
        var p = raw.trim()
        val cut = artistDashTail.find(p)
        if (cut != null) {
            val head = p.substring(0, cut.range.first).trim()
            if (head.isNotBlank()) p = head
        }
        p = leadingPunctuation.replace(p, "")
        p = trailingPunctuation.replace(p, "")
        p = sanitize(p)
        p = spaces.replace(p, " ").trim()
        return p
    }

    fun isBadAlbum(
        album: String,
        path: String = "",
        rejectFolders: Boolean = path.isNotBlank()
    ): Boolean {
        val a = album.trim()
        if (a.isBlank()) return true
        if (isJunk(a) || looksBad(a)) return true
        if (rejectFolders && isFolderLike(a, path, includeKnownNames = true)) return true
        val lower = a.lowercase()
        return lower == "без альбома" || lower == "нет альбома" ||
            lower == "unknown album" || lower == "no album" ||
            lower == "unnamed" || lower == "unedited"
    }

    /** Cleans technical noise but keeps "feat./ft." so contributors are not lost. */
    fun cleanDisplayTitle(title: String): String {
        var t = title.replace(coverBracket, " ")
        t = stripLeadingNoiseBrackets(t)
        t = t.replace(junkBrackets, " ")
        return spaces.replace(sanitize(t), " ").trim()
    }

    fun stripFeat(s: String): String = cleanForSearch(s)

    fun splitArtists(value: String): List<String> {
        val cleaned = sanitize(value)
        if (cleaned.isBlank()) return emptyList()
        val parts = artistSeparator.split(cleaned)
            .map { cleanArtistToken(it) }
            .filter { it.isNotBlank() && !isJunk(it) }
        return parts.distinctBy { it.lowercase() }
    }

    fun featuredArtists(title: String): List<String> {
        val found = mutableListOf<String>()
        val bracket = Regex("(?iu)[\\[(](?:feat\\.?|ft\\.?|with|при участии)\\s+([^\\])]+)[\\])]")
        bracket.findAll(title).forEach { found.addAll(splitArtists(it.groupValues[1])) }
        // Search the tail outside brackets so malformed "(feat. X" text is not
        // captured twice, and stop at the " - Title" separator so the track
        // title never becomes part of the artist list.
        val withoutBrackets = bracket.replace(title, " ")
        val tail = Regex("(?iu)\\s+(?:feat\\.?|ft\\.?|при участии)\\s+([^\\n]+)$")
            .find(withoutBrackets)
        tail?.let { m ->
            val captured = m.groupValues[1]
            val cut = artistDashTail.find(captured)
            val artistPart = if (cut != null) captured.substring(0, cut.range.first) else captured
            found.addAll(splitArtists(artistPart))
        }
        return found.distinctBy { it.lowercase() }
    }

    fun cleanTitle(title: String): String {
        var t = title.replace(coverBracket, " ")
        t = stripLeadingNoiseBrackets(t)
        t = t.replace(junkBrackets, " ")
        t = t.replace(featBrackets, " ")
        t = t.replace(featTail, " ")
        t = t.replace(unclosedBracket, " ")
        t = t.replace(searchNoiseWords, " ")
        t = t.replace(emptyBrackets, " ")
        return spaces.replace(sanitize(t), " ").trim()
    }

    fun isFileNameLike(title: String, displayName: String): Boolean {
        val base = displayName.substringBeforeLast('.').replace('_', ' ')
            .replace(Regex("\\s+"), " ").trim()
        val t = title.replace(Regex("\\s+"), " ").trim()
        return t.equals(base, true)
    }

    fun isJunk(s: String): Boolean {
        val v = s.trim()
        if (v.isBlank()) return true
        val lower = v.lowercase()
        if (lower in junkValues) return true
        if (lower.startsWith("telegram") || lower.startsWith("audiocutter") ||
            lower.startsWith("audio format") || lower.startsWith("audioformat")
        ) return true
        if (lower.matches(Regex("^[0-9\\s._\\-#]+$"))) return true
        return false
    }

    fun isGenericTitle(s: String): Boolean {
        val v = s.trim()
        if (v.isBlank()) return true
        if (isJunk(v)) return true
        val lower = v.lowercase()
        if (lower in setOf(
                "unknown", "<unknown>", "unknown artist", "unknown title",
                "неизвестный исполнитель", "без названия", "untitled",
                "track", "трек", "audio", "aud", "song", "recording", "file", "music", "музыка"
            )
        ) return true
        if (Regex("^(track|трек|audio|aud|song|recording|file|mp3|music|музыка)[\\s._\\-#]*\\d+$",
                RegexOption.IGNORE_CASE).matches(v)
        ) return true
        if (Regex("^[0-9\\s._\\-#]+$").matches(v)) return true
        if (Regex("^[0-9a-fA-F]{8,}$").matches(v)) return true
        return false
    }

    fun looksBad(s: String): Boolean {
        val lower = s.lowercase()
        if (lower == "без названия" || lower == "<unknown>" || lower.isBlank()) return true
        if (isJunk(s)) return true
        if (lower.contains("official video") || lower.contains("official audio")) return true
        if (lower.contains("bass boosted") || lower.contains("slowed + reverb")) return true
        if (lower.contains("lyric video") || lower.contains("lyrics video")) return true
        if (Regex("(?iu).*\\.(mp3|flac|wav|ogg|m4a|aac|opus)$").matches(s.trim())) return true
        return false
    }
}
