package com.musmusik.app

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import kotlin.math.max

/**
 * Grounded second-stage metadata verifier. The regular keyless search
 * (iTunes + Deezer + MusicBrainz + LRCLIB) runs first; its real catalog
 * candidates are then passed to the model together with the file name,
 * duration and current tags. The model may only choose among those candidates
 * or fill missing fields, and every returned value is validated locally
 * before it can replace anything.
 *
 * The endpoint uses the built-in free Groq key. Requests are globally paced
 * according to the rate-limit response headers so a full library scan does
 * not burn through the request quota with retries.
 */
object AiMetadataVerifier {
    @Volatile var lastError: String = ""

    private const val ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
    private const val MODEL = "openai/gpt-oss-120b"
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 50_000
    private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    const val BATCH_SIZE = 12
    private const val MAX_RETRIES_PER_CHUNK = 2
    private const val MIN_REQUEST_INTERVAL_MS = 1200L
    private const val MAX_WAIT_PER_REQUEST_MS = 45_000L

    private val rateLock = Any()
    private var nextAllowedAt = 0L

    data class AiCandidate(
        val title: String,
        val artist: String,
        val album: String = "",
        val year: Int = 0,
        val genre: String = "",
        val durationMs: Long = 0L,
        val source: String = ""
    )

    data class AiTrackInput(
        val fileName: String,
        val artist: String = "",
        val title: String = "",
        val album: String = "",
        val year: Int = 0,
        val genre: String = "",
        val language: String = "",
        val durationMs: Long = 0L,
        val candidates: List<AiCandidate> = emptyList()
    )

    data class AiTrackResult(
        val artist: String = "",
        val title: String = "",
        val album: String = "",
        val year: Int = 0,
        val genre: String = "",
        val language: String = "",
        val confidence: String = "",
        val candidateIndex: Int = -1
    )

    private data class HttpOutcome(
        val content: String?,
        val error: String = "",
        val retryable: Boolean = false,
        val retryAfterMs: Long = 0L
    )

    private val allowedGenres: Set<String> = GenreNormalizer.all.toSet()

    private val languageSynonyms: Map<String, String> = buildMap {
        for (lang in LanguageDetector.all) put(lang.lowercase(), lang)
        val english = mapOf(
            "russian" to "Русский",
            "english" to "Английский",
            "spanish" to "Испанский",
            "french" to "Французский",
            "german" to "Немецкий",
            "romanian" to "Румынский",
            "moldovan" to "Молдавский",
            "italian" to "Итальянский",
            "portuguese" to "Португальский",
            "ukrainian" to "Украинский",
            "belarusian" to "Белорусский",
            "polish" to "Польский",
            "turkish" to "Турецкий",
            "tatar" to "Татарский",
            "bashkir" to "Башкирский",
            "kyrgyz" to "Киргизский",
            "tajik" to "Таджикский",
            "persian" to "Персидский",
            "farsi" to "Персидский",
            "korean" to "Корейский",
            "japanese" to "Японский",
            "chinese" to "Китайский",
            "arabic" to "Арабский",
            "greek" to "Греческий",
            "hebrew" to "Иврит",
            "dutch" to "Нидерландский",
            "swedish" to "Шведский",
            "norwegian" to "Норвежский",
            "danish" to "Датский",
            "finnish" to "Финский",
            "czech" to "Чешский",
            "hungarian" to "Венгерский",
            "bulgarian" to "Болгарский",
            "serbian" to "Сербский",
            "croatian" to "Хорватский",
            "slovak" to "Словацкий",
            "slovenian" to "Словенский",
            "lithuanian" to "Литовский",
            "latvian" to "Латышский",
            "estonian" to "Эстонский",
            "georgian" to "Грузинский",
            "armenian" to "Армянский",
            "azerbaijani" to "Азербайджанский",
            "kazakh" to "Казахский",
            "uzbek" to "Узбекский",
            "thai" to "Тайский",
            "hindi" to "Хинди",
            "vietnamese" to "Вьетнамский",
            "indonesian" to "Индонезийский",
            "instrumental" to "Инструментал",
            "unknown" to LanguageDetector.UNKNOWN
        )
        putAll(english)
    }

    private val placeholderValues = setOf(
        "null", "none", "-", "—", "n/a", "na", "unknown", "неизвестно",
        "неизвестен", "без названия", "untitled", "various artists",
        "various", "va", "<unknown>", "unknown artist", "неизвестный исполнитель",
        "без альбома", "unknown album", "no album", "other", "другое"
    )

    private fun sanitizeTextField(raw: String): String {
        var v = raw.replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('"', '\'', '`')
            .trim()
        if (v.length > 180) v = v.substring(0, 180).trim()
        if (v.isBlank()) return ""
        val lower = v.lowercase()
        if (lower in placeholderValues) return ""
        if (Regex("^[\\p{Punct}\\s]+$").matches(v)) return ""
        if (lower.startsWith("http://") || lower.startsWith("https://")) return ""
        return v
    }

    fun sanitizeGenre(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val normalized = GenreNormalizer.normalize(trimmed)
        if (normalized in allowedGenres) return normalized
        val label = GenreNormalizer.label(trimmed)
        if (label in allowedGenres) return label
        return ""
    }

    fun sanitizeLanguage(raw: String): String {
        val clean = raw.trim().replace(Regex("[^\\p{L}\\s-]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        if (clean.isBlank()) return ""
        val key = clean.lowercase()
        languageSynonyms[key]?.let { return it }
        return ""
    }

    private fun currentYear(): Int =
        Calendar.getInstance().get(Calendar.YEAR)

    private fun sanitizeYear(raw: String): Int {
        val match = Regex("(?<!\\d)(\\d{4})(?!\\d)").find(raw) ?: return 0
        val y = match.groupValues[1].toIntOrNull() ?: return 0
        return if (y in 1850..(currentYear() + 1)) y else 0
    }

    private fun sanitizeAlbum(raw: String): String {
        val s = FileNameParser.sanitize(sanitizeTextField(raw))
        if (s.isBlank()) return ""
        if (FileNameParser.isBadAlbum(s, "", rejectFolders = false)) return ""
        if (FileNameParser.isGenericTitle(s)) return ""
        return s
    }

    private fun buildSystemPrompt(): String {
        val genres = GenreNormalizer.all.joinToString(", ")
        val languages = LanguageDetector.all.joinToString(", ")
        return """
            Ты — строгий верификатор музыкальных метаданных. На вход приходит JSON-массив треков.
            Для каждого трека даны: имя файла, длительность, текущие поля и список РЕАЛЬНЫХ кандидатов
            из каталогов iTunes/Deezer/MusicBrainz (поле candidates, у каждого есть номер "c").
            Твоя задача — выбрать правильного кандидата и/или заполнить пустые поля, а НЕ придумывать
            данные по памяти.

            Правила:
            1. Если подходящего кандидата нет и ты не уверен — верни пустые строки/0 в полях, которые
               не можешь подтвердить. Пустое поле сохранит текущее значение.
            2. Индекс "index" — это ровно значение index из входного массива (с нуля). Верни результат
               для КАЖДОГО входного index, без пропусков, дублей и сдвигов.
            3. "candidate" — номер "c" выбранного кандидата или -1, если кандидат не выбран.
               "confidence" — "high", "medium" или "low".
            4. Поля выбранного кандидата используй как основу: artist, title, album, year, genre.
               Не заменяй исполнителя, если кандидат относится к другому артисту или другой песне.
               Не подменяй указанного исполнителя более известным однофамильцем.
            5. Год — год ПЕРВОГО оригинального релиза (не переиздания, не ремастера, не сборника).
            6. Жанр — строго одно значение из списка: $genres. Если жанр неизвестен — пустая строка.
            7. Язык — строго одно значение из списка: $languages. Если вокала нет — "Инструментал".
               Если язык не определяется — пустая строка.
            8. Альбом не может быть "Single", "Unknown Album", "Без альбома", названием папки или
               сборником, если у трека есть обычный студийный релиз.
            9. Не переписывай уже правильные поля. Если сомневаешься — оставь поле пустым.

            Ответ верни ТОЛЬКО валидным JSON без пояснений и markdown:
            {"results":[{"index":0,"candidate":-1,"confidence":"medium","artist":"...","title":"...","album":"...","year":0,"genre":"...","language":"..."}]}
        """.trimIndent()
    }

    private fun buildTrackArray(tracks: List<AiTrackInput>): JSONArray {
        val arr = JSONArray()
        for ((i, t) in tracks.withIndex()) {
            arr.put(JSONObject().apply {
                put("index", i)
                put("file_name", t.fileName.take(240))
                put("duration_ms", t.durationMs)
                put("artist", t.artist.take(160))
                put("title", t.title.take(160))
                put("album", t.album.take(160))
                put("year", t.year)
                put("genre", t.genre.take(80))
                put("language", t.language.take(60))
                if (t.candidates.isNotEmpty()) {
                    val cands = JSONArray()
                    for ((ci, c) in t.candidates.withIndex()) {
                        cands.put(JSONObject().apply {
                            put("c", ci)
                            put("artist", c.artist.take(160))
                            put("title", c.title.take(160))
                            put("album", c.album.take(160))
                            put("year", c.year)
                            put("genre", c.genre.take(80))
                            put("duration_ms", c.durationMs)
                            put("source", c.source.take(40))
                        })
                    }
                    put("candidates", cands)
                }
            })
        }
        return arr
    }

    private fun buildRequestBody(tracks: List<AiTrackInput>): ByteArray {
        val messages = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", buildSystemPrompt())
            })
            put(JSONObject().apply {
                put("role", "user")
                put("content", "Проверь треки (JSON): " + buildTrackArray(tracks).toString())
            })
        }
        return JSONObject().apply {
            put("model", MODEL)
            put("messages", messages)
            put("temperature", 0.1)
            put("max_tokens", 2600)
            put("reasoning_effort", "low")
            put("response_format", JSONObject().put("type", "json_object"))
        }.toString().toByteArray(Charsets.UTF_8)
    }

    private fun readLimited(stream: InputStream?, limit: Int): String {
        if (stream == null) return ""
        return try {
            stream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > limit) break
                    out.write(buf, 0, n)
                }
                out.toByteArray().toString(Charsets.UTF_8)
            }
        } catch (e: Exception) {
            ""
        }
    }

    private fun apiErrorMessage(body: String): String {
        if (body.isBlank()) return ""
        return try {
            val root = JSONObject(body)
            val err = root.optJSONObject("error")
            err?.optString("message")?.trim().orEmpty()
                .ifBlank { root.optString("message").trim() }
                .take(180)
        } catch (e: Exception) {
            body.trim().take(120)
        }
    }

    private fun parseDurationMs(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val text = raw.trim().lowercase()
        var total = 0.0
        val re = Regex("(\\d+(?:\\.\\d+)?)(ms|s|m|h|d)")
        var found = false
        for (m in re.findAll(text)) {
            found = true
            val value = m.groupValues[1].toDoubleOrNull() ?: continue
            total += when (m.groupValues[2]) {
                "ms" -> value
                "s" -> value * 1000.0
                "m" -> value * 60_000.0
                "h" -> value * 3_600_000.0
                "d" -> value * 86_400_000.0
                else -> 0.0
            }
        }
        if (!found) {
            val seconds = text.toDoubleOrNull() ?: return 0L
            total = seconds * 1000.0
        }
        return total.toLong().coerceAtLeast(0L)
    }

    private fun updatePacingFromHeaders(conn: HttpURLConnection, retryAfterHeaderMs: Long) {
        val now = System.currentTimeMillis()
        val remainingTokens = conn.getHeaderField("x-ratelimit-remaining-tokens")?.trim()?.toLongOrNull()
        val resetTokens = parseDurationMs(conn.getHeaderField("x-ratelimit-reset-tokens"))
        val remainingRequests = conn.getHeaderField("x-ratelimit-remaining-requests")?.trim()?.toLongOrNull()
        val resetRequests = parseDurationMs(conn.getHeaderField("x-ratelimit-reset-requests"))
        var wait = retryAfterHeaderMs.coerceAtLeast(0L)
        if (remainingTokens != null && remainingTokens < 3500L && resetTokens > 0L) {
            wait = max(wait, resetTokens + 250L)
        }
        if (remainingRequests != null && remainingRequests <= 0L && resetRequests > 0L) {
            wait = max(wait, resetRequests + 250L)
        }
        if (wait > 0L) {
            synchronized(rateLock) {
                nextAllowedAt = max(nextAllowedAt, now + wait)
            }
        }
    }

    /**
     * Waits until the global pacing window opens. Returns false with a clear
     * error when the quota would require waiting longer than one request may
     * reasonably sleep (so the scan does not appear frozen for hours).
     */
    private suspend fun waitForRateSlot(): Boolean {
        val wait = synchronized(rateLock) {
            val now = System.currentTimeMillis()
            val waitMs = max(0L, nextAllowedAt - now)
            nextAllowedAt = max(now, nextAllowedAt) + MIN_REQUEST_INTERVAL_MS
            waitMs
        }
        if (wait > MAX_WAIT_PER_REQUEST_MS) {
            val minutes = ((wait + 59_999L) / 60_000L).coerceAtLeast(1L)
            lastError = "Лимит запросов ИИ исчерпан, попробуйте через ~$minutes мин"
            return false
        }
        if (wait > 0L) delay(wait)
        return true
    }

    private fun postChatOnce(tracks: List<AiTrackInput>): HttpOutcome {
        var conn: HttpURLConnection? = null
        try {
            val body = buildRequestBody(tracks)
            conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                instanceFollowRedirects = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "MusMusik/1.0")
                setRequestProperty(
                    "Authorization",
                    "Bearer " + String(
                        android.util.Base64.decode(
                            "Z3NrX1NKUkFYZDVENlR0Y21tbFJsYXdHV0dkeW" +
                                "IzRllVVWxrYmRQVnJhekpNYjdPVklQTFh1UGY=",
                            android.util.Base64.DEFAULT
                        ),
                        Charsets.UTF_8
                    ).trim()
                )
            }
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            val retryAfterHeaderMs = parseDurationMs(conn.getHeaderField("retry-after"))
            if (code !in 200..299) {
                val errBody = readLimited(conn.errorStream, 32 * 1024)
                val apiMsg = apiErrorMessage(errBody)
                val msg = if (apiMsg.isBlank()) "HTTP $code" else "HTTP $code: $apiMsg"
                updatePacingFromHeaders(conn, retryAfterHeaderMs)
                return HttpOutcome(
                    content = null,
                    error = msg,
                    retryable = code == 408 || code == 429 || code in 500..599,
                    retryAfterMs = retryAfterHeaderMs
                )
            }
            val raw = readLimited(conn.inputStream, MAX_RESPONSE_BYTES)
            updatePacingFromHeaders(conn, retryAfterHeaderMs)
            if (raw.isBlank()) return HttpOutcome(null, "Пустой ответ ИИ", retryable = true)
            val root = try {
                JSONObject(raw)
            } catch (e: Exception) {
                return HttpOutcome(null, "Некорректный ответ сервера ИИ", retryable = true)
            }
            val choices = root.optJSONArray("choices")
            val first = choices?.optJSONObject(0)
            val message = first?.optJSONObject("message")
            val content = message?.optString("content").orEmpty()
            val finish = first?.optString("finish_reason").orEmpty()
            if (content.isBlank()) {
                return HttpOutcome(
                    null,
                    if (finish.isNotBlank()) "Пустой ответ модели (finish_reason=$finish)" else "Пустой ответ модели",
                    retryable = false
                )
            }
            return HttpOutcome(content = content)
        } catch (e: Exception) {
            return HttpOutcome(null, "Ошибка сети ИИ: ${e.message ?: e.javaClass.simpleName}", retryable = true)
        } finally {
            try {
                conn?.disconnect()
            } catch (e: Exception) {
            }
        }
    }

    private suspend fun postChat(tracks: List<AiTrackInput>): HttpOutcome {
        var last = HttpOutcome(null, "ИИ недоступен", retryable = false)
        for (attempt in 0..MAX_RETRIES_PER_CHUNK) {
            currentCoroutineContext().ensureActive()
            if (!waitForRateSlot()) return HttpOutcome(null, lastError, retryable = false)
            last = withContext(Dispatchers.IO) { postChatOnce(tracks) }
            if (last.content != null) {
                lastError = ""
                return last
            }
            lastError = last.error
            if (!last.retryable) return last
            if (attempt < MAX_RETRIES_PER_CHUNK) {
                val pause = max(last.retryAfterMs.coerceAtMost(15_000L), 1500L + attempt * 1500L)
                delay(pause)
            }
        }
        return last
    }

    /** Extracts the first complete JSON object/array, respecting strings and escapes. */
    private fun extractJsonValue(text: String): String? {
        val startObj = text.indexOf('{')
        val startArr = text.indexOf('[')
        val start = when {
            startObj < 0 -> startArr
            startArr < 0 -> startObj
            else -> minOf(startObj, startArr)
        }
        if (start < 0) return null
        val open = text[start]
        val close = if (open == '{') '}' else ']'
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val ch = text[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
                continue
            }
            if (ch == '"') {
                inString = true
                continue
            }
            if (ch == open) depth++
            if (ch == close) {
                depth--
                if (depth == 0) return text.substring(start, i + 1)
            }
        }
        return null
    }

    private fun extractJsonArray(content: String): JSONArray? {
        var text = content.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            if (text.endsWith("```")) text = text.removeSuffix("```")
            text = text.trim()
        }
        val candidate = extractJsonValue(text) ?: return null
        return try {
            if (candidate.startsWith("{")) {
                val obj = JSONObject(candidate)
                obj.optJSONArray("results")
                    ?: obj.optJSONArray("tracks")
                    ?: obj.optJSONArray("data")
            } else {
                JSONArray(candidate)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun parseResultObject(o: JSONObject): AiTrackResult {
        val yearRaw = if (o.has("year")) o.optString("year") else o.optString("release_year")
        val confidence = o.optString("confidence").trim().lowercase()
        val candidateIndex = when {
            o.has("candidate") -> o.optInt("candidate", -1)
            o.has("candidate_index") -> o.optInt("candidate_index", -1)
            o.has("source_index") -> o.optInt("source_index", -1)
            else -> -1
        }
        return AiTrackResult(
            artist = sanitizeTextField(o.optString("artist")),
            title = sanitizeTextField(o.optString("title")),
            album = sanitizeAlbum(o.optString("album")),
            year = sanitizeYear(yearRaw),
            genre = sanitizeGenre(o.optString("genre")),
            language = sanitizeLanguage(o.optString("language")),
            confidence = confidence,
            candidateIndex = candidateIndex
        )
    }

    private fun parseContent(content: String, count: Int): Map<Int, AiTrackResult>? {
        if (count <= 0) return null
        val arr = extractJsonArray(content) ?: return null
        if (arr.length() != count) return null
        val map = LinkedHashMap<Int, AiTrackResult>()
        var anyExplicitIndex = false
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: return null
            if (o.has("index")) anyExplicitIndex = true
        }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: return null
            val idx = if (anyExplicitIndex) {
                if (!o.has("index")) return null
                o.optInt("index", -1)
            } else {
                i
            }
            if (idx !in 0 until count) return null
            if (map.containsKey(idx)) return null
            map[idx] = parseResultObject(o)
        }
        if (map.size != count) return null
        return map
    }

    fun isHighConfidence(result: AiTrackResult): Boolean =
        result.confidence == "high" || result.confidence == "высокая" ||
            result.confidence == "высокий" || result.confidence == "certain"

    private fun isUnknownArtist(value: String): Boolean {
        val v = value.trim()
        if (v.isBlank()) return true
        val lower = v.lowercase()
        if (lower in placeholderValues) return true
        return FileNameParser.isJunk(v) || FileNameParser.looksBad(v) ||
            FileNameParser.isGenericTitle(v)
    }

    private fun isUnknownTitle(value: String): Boolean {
        val v = value.trim()
        if (v.isBlank()) return true
        val lower = v.lowercase()
        if (lower in placeholderValues) return true
        return FileNameParser.isJunk(v) || FileNameParser.looksBad(v) ||
            FileNameParser.isGenericTitle(v)
    }

    private fun isUnknownAlbum(value: String): Boolean =
        value.isBlank() || FileNameParser.isBadAlbum(value, "", rejectFolders = false) ||
            FileNameParser.isGenericTitle(value)

    private fun sameText(a: String, b: String): Boolean =
        TrackMatcher.normalize(a) == TrackMatcher.normalize(b) &&
            TrackMatcher.normalize(a).isNotBlank()

    private fun shouldAcceptArtist(
        current: String,
        proposed: String,
        fileName: String,
        candidate: AiCandidate?,
        high: Boolean
    ): Boolean {
        if (proposed.isBlank()) return false
        if (isUnknownArtist(current)) return true
        if (sameText(current, proposed)) return true
        if (TrackMatcher.artistMatches(current, proposed)) return true
        if (TrackMatcher.bagOfWordsSimilarity(current, proposed) >= 0.75) return true
        val parsedArtist = FileNameParser.parse(fileName, "").second
        val inFileName = parsedArtist.isNotBlank() &&
            (TrackMatcher.artistMatches(parsedArtist, proposed) ||
                TrackMatcher.bagOfWordsSimilarity(parsedArtist, proposed) >= 0.75)
        if (inFileName) return true
        val candidateOk = candidate != null &&
            TrackMatcher.artistMatches(candidate.artist, proposed)
        return high && candidateOk
    }

    private fun shouldAcceptTitle(
        current: String,
        proposed: String,
        artist: String,
        fileName: String,
        candidate: AiCandidate?,
        high: Boolean
    ): Boolean {
        if (proposed.isBlank()) return false
        if (isUnknownTitle(current)) return true
        if (sameText(current, proposed)) return true
        if (TrackMatcher.titleMatches(current, proposed)) return true
        if (TrackMatcher.bagOfWordsSimilarity(current, proposed) >= 0.75) return true
        val parsedTitle = FileNameParser.parse(fileName, "").first
        val inFileName = parsedTitle.isNotBlank() &&
            (TrackMatcher.titleMatches(parsedTitle, proposed) ||
                TrackMatcher.bagOfWordsSimilarity(parsedTitle, proposed) >= 0.75)
        if (inFileName) return true
        val candidateOk = candidate != null &&
            TrackMatcher.titleMatches(candidate.title, proposed) &&
            (artist.isBlank() || candidate.artist.isBlank() ||
                TrackMatcher.artistMatches(artist, candidate.artist))
        return high && candidateOk
    }

    private fun shouldAcceptAlbum(
        current: String,
        proposed: String,
        title: String,
        artist: String,
        candidate: AiCandidate?,
        high: Boolean
    ): Boolean {
        if (proposed.isBlank()) return false
        val cleanProposed = sanitizeAlbum(proposed)
        if (cleanProposed.isBlank()) return false
        val candidateAlbum = candidate?.album?.let { sanitizeAlbum(it) }.orEmpty()
        val candidateOk = candidate != null && candidateAlbum.isNotBlank() &&
            sameText(candidateAlbum, cleanProposed) &&
            TrackMatcher.titleMatches(title, candidate.title) &&
            (artist.isBlank() || candidate.artist.isBlank() ||
                TrackMatcher.artistMatches(artist, candidate.artist))
        if (isUnknownAlbum(current)) return candidateOk || (high && candidate == null)
        if (sameText(current, cleanProposed)) return true
        if (TrackMatcher.isCompilationAlbum(cleanProposed) &&
            !TrackMatcher.isCompilationAlbum(current)
        ) return false
        return high && candidateOk
    }

    private fun shouldAcceptYear(
        current: Int,
        proposed: Int,
        candidate: AiCandidate?,
        high: Boolean
    ): Boolean {
        if (proposed !in 1850..(currentYear() + 1)) return false
        if (current <= 0) return high || candidate?.year == proposed
        if (proposed == current) return true
        // Earlier year = original release versus a remaster/compilation year.
        // Never move a known year forward to a later reissue.
        if (proposed >= current) return false
        return high || candidate?.year == proposed
    }

    private fun shouldAcceptGenre(current: String, proposed: String): Boolean {
        if (proposed.isBlank()) return false
        if (proposed !in allowedGenres) return false
        if (!GenreNormalizer.isReal(proposed)) return false
        if (current.isBlank()) return true
        return !GenreNormalizer.isReal(GenreNormalizer.normalize(current))
    }

    private fun shouldAcceptLanguage(current: String, proposed: String, high: Boolean): Boolean {
        if (proposed.isBlank() || proposed !in LanguageDetector.all) return false
        if (proposed == LanguageDetector.UNKNOWN) return false
        if (current.isBlank() || current == LanguageDetector.UNKNOWN) return true
        if (current == proposed) return true
        // Allow a confident model to correct a script/heuristic guess, but only
        // when it names a concrete supported language.
        return high
    }

    suspend fun verifyBatch(tracks: List<AiTrackInput>): Map<Int, AiTrackResult>? {
        if (tracks.isEmpty()) return emptyMap()
        lastError = ""
        var offset = 0
        val merged = LinkedHashMap<Int, AiTrackResult>()
        while (offset < tracks.size) {
            currentCoroutineContext().ensureActive()
            val chunk = tracks.subList(offset, minOf(offset + BATCH_SIZE, tracks.size))
            var chunkResult: Map<Int, AiTrackResult>? = null
            var error = ""
            var parseAttempt = 0
            while (parseAttempt < 2) {
                currentCoroutineContext().ensureActive()
                val out = postChat(chunk)
                if (out.content == null) {
                    error = out.error
                    break
                }
                val parsed = parseContent(out.content, chunk.size)
                if (parsed != null) {
                    chunkResult = parsed
                    break
                }
                error = "Ответ ИИ не соответствует запросу (JSON/индексы)"
                parseAttempt++
                if (parseAttempt < 2) delay(800L)
            }
            if (chunkResult != null) {
                for ((idx, result) in chunkResult) {
                    merged[offset + idx] = result
                }
            } else {
                lastError = error.ifBlank { "ИИ недоступен" }
                if (lastError.contains("Лимит запросов") || lastError.contains("HTTP 401") ||
                    lastError.contains("HTTP 403")
                ) {
                    break
                }
            }
            offset += chunk.size
        }
        if (merged.isEmpty()) return null
        return merged
    }

    /** Single-track check used by the manual metadata editor button. */
    suspend fun verifySingle(track: AiTrackInput): AiTrackResult? {
        val map = verifyBatch(listOf(track)) ?: return null
        return map[0]
    }

    /**
     * Conservative merge of an AI result into existing metadata. Values are
     * only replaced when they are blank/placeholder or pass an explicit
     * validation against the current tags, file name and chosen candidate.
     */
    fun applyResult(
        meta: TrackMeta,
        result: AiTrackResult,
        fileName: String = "",
        inputCandidates: List<AiCandidate> = emptyList()
    ): TrackMeta {
        val candidate = inputCandidates.getOrNull(result.candidateIndex)
        val high = isHighConfidence(result)
        val proposedArtist = result.artist.ifBlank { candidate?.artist.orEmpty() }
        val proposedTitle = result.title.ifBlank { candidate?.title.orEmpty() }
        val proposedAlbum = result.album.ifBlank {
            sanitizeAlbum(candidate?.album.orEmpty())
        }
        val proposedYear = if (result.year > 0) result.year else candidate?.year ?: 0
        val proposedGenre = result.genre.ifBlank {
            sanitizeGenre(candidate?.genre.orEmpty())
        }

        var artist = meta.artist
        if (proposedArtist.isNotBlank() &&
            shouldAcceptArtist(meta.artist, proposedArtist, fileName, candidate, high)
        ) {
            artist = if (sameText(meta.artist, proposedArtist)) meta.artist else proposedArtist
        }
        if (artist.isBlank() && proposedArtist.isNotBlank()) artist = proposedArtist

        var title = meta.title
        if (proposedTitle.isNotBlank() &&
            shouldAcceptTitle(meta.title, proposedTitle, artist, fileName, candidate, high)
        ) {
            title = if (sameText(meta.title, proposedTitle)) meta.title else proposedTitle
        }
        if (title.isBlank() && proposedTitle.isNotBlank()) title = proposedTitle

        val album = when {
            proposedAlbum.isNotBlank() &&
                shouldAcceptAlbum(meta.album, proposedAlbum, title, artist, candidate, high) ->
                sanitizeAlbum(proposedAlbum)
            else -> meta.album
        }

        val year = if (proposedYear > 0 &&
            shouldAcceptYear(meta.year, proposedYear, candidate, high)
        ) {
            proposedYear
        } else {
            meta.year
        }

        val genre = if (proposedGenre.isNotBlank() &&
            shouldAcceptGenre(meta.genre, proposedGenre)
        ) {
            proposedGenre
        } else {
            meta.genre
        }

        val language = if (result.language.isNotBlank() &&
            shouldAcceptLanguage(meta.language, result.language, high)
        ) {
            result.language
        } else {
            meta.language
        }

        return meta.copy(
            artist = artist,
            title = title,
            album = album,
            year = year,
            genre = genre,
            language = language
        )
    }

    /** Re-fetches cover art from Deezer/iTunes after artist/title correction. */
    fun downloadCorrectedCover(
        context: Context,
        uri: String,
        artist: String,
        title: String,
        durationMs: Long
    ): String {
        if (title.isBlank() && artist.isBlank()) return ""
        val bytes = try {
            CoverFinder.findBytes(title, artist, durationMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return ""
        return MetadataStore.saveCover(context, uri, bytes)
    }

    /** Resolves a human-readable file name for the editor's track URI. */
    fun displayName(context: Context, uri: String): String {
        try {
            context.contentResolver.query(
                Uri.parse(uri),
                arrayOf(MediaStore.Audio.Media.DISPLAY_NAME),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)?.trim().orEmpty()
                    if (name.isNotBlank()) return name
                }
            }
        } catch (e: Exception) {
        }
        return Uri.parse(uri).lastPathSegment.orEmpty()
    }
}
