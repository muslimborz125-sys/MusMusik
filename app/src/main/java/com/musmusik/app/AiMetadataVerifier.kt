package com.musmusik.app

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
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
import java.util.concurrent.ConcurrentHashMap

/**
 * Universal AI metadata verifier. Works with any OpenAI-compatible provider
 * (see [AiRouter]) and in two modes:
 *
 * - AI-first: only local tags, file name, duration, hints and manually locked
 *   fields are sent; the model identifies the track and fills the metadata.
 * - Catalog-grounded: real iTunes/Deezer/MusicBrainz candidates are attached
 *   and the model may only choose among them or fill missing fields.
 *
 * Every returned value is validated locally before it can replace anything.
 * This stage is optional and disabled unless the user supplies their own API
 * key in Settings. No shared/embedded key ships in the APK.
 */
object AiMetadataVerifier {
    private const val TAG = "AiMetadataVerifier"
    @Volatile var lastError: String = ""

    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 60_000
    private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    const val BATCH_SIZE = 15
    private const val MAX_RETRIES_429 = 3
    private const val MAX_WAIT_PER_REQUEST_MS = 45_000L
    private const val MAX_SPLIT_DEPTH = 1

    /** Model recovered from GET /models after a 404, keyed by base URL. */
    private val modelCache = ConcurrentHashMap<String, String>()

    data class AiCandidate(
        val title: String,
        val artist: String,
        val album: String = "",
        val year: Int = 0,
        val genre: String = "",
        val durationMs: Long = 0L,
        val source: String = "",
        val releaseType: String = ""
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
        val candidates: List<AiCandidate> = emptyList(),
        /** Free-form user hint, e.g. "под эту песню спортсмен выходит на бои". */
        val hint: String = "",
        /** Field keys the user edited by hand; they must never be overwritten. */
        val manualFields: Set<String> = emptySet()
    )

    data class AiTrackResult(
        val artist: String = "",
        val title: String = "",
        val album: String = "",
        val year: Int = 0,
        val genre: String = "",
        val genres: List<String> = emptyList(),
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
            Ты — музыкальный эксперт по метаданным. На вход приходит JSON-массив треков.
            Поля каждого трека: index, file_name, duration_ms, hint (подсказка пользователя),
            manual_fields (поля, уже заполненные вручную), текущие artist/title/album/year/genre/language
            и необязательный список РЕАЛЬНЫХ кандидатов каталога candidates (у каждого есть номер "c").

            Поля artist/title/album/year/genre/language во входе — это ЧЕРНОВИК из локальных ID3-тегов.
            Они могут содержать опечатки, названия сборников ("The Best", "50 лучших песен", "Хиты 2018"),
            ложный жанр "Саундтреки", пустой год или язык. Проверяй черновик и исправляй его.

            Заполни канонические метаданные для каждого трека:
            - title: официальное название песни, без исполнителя, без расширения файла и мусорных префиксов.
            - artist: каноническое имя основного исполнителя. Несколько исполнителей — через запятую.
              Исправляй опечатки в имени исполнителя и названии песни.
            - album: только ОРИГИНАЛЬНЫЙ студийный альбом или сингл, к которому относится трек.
              НЕ сборник (compilation, greatest hits, "The Best", "50 лучших песен", "Хиты 2018"),
              не "Single", не "Unknown Album", не имя папки. Заменяй сборник настоящим студийным альбомом.
            - year: год ПЕРВОГО выхода именно этой песни (не переиздания, не ремастера, не сборника).
              Заполняй год, если он пуст или 0.
            - genre: 1–2 жанра через запятую строго из списка: $genres.
              Если в черновике стоит "Саундтреки" и песня не является саундтреком, замени на реальный жанр.
            - language: язык вокала строго из списка: $languages. Если вокала нет — "Инструментал".
              Заполняй язык, если он пуст или неизвестен.

            Правила:
            1. "index" должен ТОЧНО совпадать с index из входного массива. Верни результат для КАЖДОГО
               index, без пропусков, дублей и сдвигов.
            2. Версии сохраняй: если в имени файла или скобках указано Remix, Cover, Live, Radio Edit,
               Slowed, Speed Up, OST, Acoustic и т.п., отрази это в title (например "Song (Live)")
               и укажи год именно этой версии/релиза.
            3. Если file_name состоит только из случайных цифр/разделителей без слов
               (например 2_5417831713231383371.flac) и НЕТ hint и manual_fields — верни пустые
               строки и 0. Ничего не выдумывай.
            4. manual_fields неприкосновенны: не меняй эти поля. Верни их пустыми, но заполни
               остальные поля, которые пусты или сомнительны.
            5. hint используй как контекст, чтобы определить композицию (например
               "под эту песню Мовсар Евлоев выходит на бои").
            6. candidates (если есть) — реальные результаты каталога: используй их как основную опору
               и укажи номер в "candidate". Не подменяй исполнителя более известным однофамильцем.
            7. Не переписывай уже правильные поля, но исправляй опечатки, названия сборников и
               ложный жанр "Саундтреки". Если сомневаешься — оставь поле пустым.
            8. "candidate" — номер "c" выбранного кандидата или -1. "confidence" — "high", "medium" или "low".

            Ответ верни ТОЛЬКО валидным JSON без пояснений и markdown:
            {"results":[{"index":0,"candidate":-1,"confidence":"medium","artist":"...","title":"...","album":"...","year":0,"genre":"Rock, Pop","language":"..."}]}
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
                if (t.hint.isNotBlank()) put("hint", t.hint.take(500))
                if (t.manualFields.isNotEmpty()) {
                    put("manual_fields", JSONArray(t.manualFields.sorted()))
                }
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

    private fun buildRequestBody(tracks: List<AiTrackInput>, model: String): ByteArray {
        val messages = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", buildSystemPrompt())
            })
            put(JSONObject().apply {
                put("role", "user")
                put("content", "Определи метаданные треков (JSON): " + buildTrackArray(tracks).toString())
            })
        }
        return JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("temperature", 0.1)
            put("max_tokens", 4000)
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
            Log.w(TAG, "Failed to read HTTP response stream", e)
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

    /**
     * GET {baseUrl}/models after a 404 model_not_found. Returns the first
     * available chat model (embedding/tts/image models are skipped).
     */
    private fun listFirstChatModel(modelsUrl: String, apiKey: String): String {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(modelsUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "MusMusik/1.0")
                setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            }
            if (conn.responseCode !in 200..299) return ""
            val raw = readLimited(conn.inputStream, MAX_RESPONSE_BYTES)
            if (raw.isBlank()) return ""
            val root = JSONObject(raw)
            val data = root.optJSONArray("data") ?: root.optJSONArray("models") ?: return ""
            for (i in 0 until data.length()) {
                val o = data.optJSONObject(i) ?: continue
                val id = o.optString("id").trim().ifBlank { o.optString("name").trim() }
                if (id.isNotBlank() && isChatModel(id)) return id
            }
            ""
        } catch (e: Exception) {
            Log.w(TAG, "Failed to list models from $modelsUrl", e)
            ""
        } finally {
            try {
                conn?.disconnect()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to disconnect models connection", e)
            }
        }
    }

    private fun isChatModel(id: String): Boolean {
        val l = id.lowercase()
        val nonChat = listOf(
            "embed", "whisper", "tts", "moderation", "dall", "image",
            "audio", "rerank", "guard", "transcribe", "speech"
        )
        return nonChat.none { l.contains(it) }
    }

    private fun postChatOnce(
        tracks: List<AiTrackInput>,
        apiKey: String,
        endpoint: AiEndpoint,
        allowModelRecovery: Boolean = true
    ): HttpOutcome {
        if (apiKey.isBlank()) return HttpOutcome(null, "Ключ ИИ не настроен", retryable = false)
        var conn: HttpURLConnection? = null
        try {
            val model = modelCache[endpoint.baseUrl] ?: endpoint.model
            val body = buildRequestBody(tracks, model)
            conn = (URL(endpoint.chatUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                instanceFollowRedirects = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "MusMusik/1.0")
                setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            }
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            val retryAfterHeaderMs = parseDurationMs(conn.getHeaderField("retry-after"))
            if (code !in 200..299) {
                val errBody = readLimited(conn.errorStream, 32 * 1024)
                val apiMsg = apiErrorMessage(errBody)
                val modelNotFound = code == 404 ||
                    (code == 400 && apiMsg.contains("model", true) &&
                        apiMsg.contains("not found", true))
                if (modelNotFound && allowModelRecovery) {
                    val recovered = listFirstChatModel(endpoint.modelsUrl, apiKey)
                    if (recovered.isNotBlank()) {
                        modelCache[endpoint.baseUrl] = recovered
                        Log.w(TAG, "Model ${endpoint.model} unavailable, retrying with $recovered")
                        return postChatOnce(tracks, apiKey, endpoint, allowModelRecovery = false)
                    }
                }
                val msg = if (apiMsg.isBlank()) "HTTP $code" else "HTTP $code: $apiMsg"
                return HttpOutcome(
                    content = null,
                    error = msg,
                    retryable = code == 429,
                    retryAfterMs = if (code == 429) retryAfterHeaderMs else 0L
                )
            }
            val raw = readLimited(conn.inputStream, MAX_RESPONSE_BYTES)
            if (raw.isBlank()) return HttpOutcome(null, "Пустой ответ ИИ", retryable = false)
            val root = try {
                JSONObject(raw)
            } catch (e: Exception) {
                return HttpOutcome(null, "Некорректный ответ сервера ИИ", retryable = false)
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
            Log.w(TAG, "AI request failed", e)
            return HttpOutcome(null, "Ошибка сети ИИ: ${e.message ?: e.javaClass.simpleName}", retryable = false)
        } finally {
            try {
                conn?.disconnect()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to disconnect AI HTTP connection", e)
            }
        }
    }

    /**
     * Sends one chunk. Retries with exponential backoff ONLY for HTTP 429
     * (rate limit), honouring Retry-After. Every other error is final.
     */
    private suspend fun postChat(
        tracks: List<AiTrackInput>,
        apiKey: String,
        endpoint: AiEndpoint
    ): HttpOutcome {
        if (apiKey.isBlank()) return HttpOutcome(null, "Ключ ИИ не настроен", retryable = false)
        var last = HttpOutcome(null, "ИИ недоступен", retryable = false)
        for (attempt in 0..MAX_RETRIES_429) {
            currentCoroutineContext().ensureActive()
            last = withContext(Dispatchers.IO) { postChatOnce(tracks, apiKey, endpoint) }
            if (last.content != null) {
                lastError = ""
                return last
            }
            lastError = last.error
            if (!last.retryable) return last
            if (attempt < MAX_RETRIES_429) {
                val requested = last.retryAfterMs.takeIf { it > 0L }
                    ?.coerceAtMost(MAX_WAIT_PER_REQUEST_MS)
                val pause = requested ?: minOf(2_000L shl attempt, 30_000L)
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

    /** Splits "Rock, Pop" / "Rock / Pop" into 1–2 valid normalized genres. */
    private fun sanitizeGenres(raw: String): List<String> {
        val out = LinkedHashSet<String>()
        for (part in raw.split(',', ';', '|', '/')) {
            val g = sanitizeGenre(part)
            if (g.isNotBlank()) out.add(g)
            if (out.size >= 2) break
        }
        if (out.isEmpty()) {
            val single = sanitizeGenre(raw)
            if (single.isNotBlank()) out.add(single)
        }
        return out.toList()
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
        val genres = sanitizeGenres(o.optString("genre"))
        return AiTrackResult(
            artist = sanitizeTextField(o.optString("artist")),
            title = sanitizeTextField(o.optString("title")),
            album = sanitizeAlbum(o.optString("album")),
            year = sanitizeYear(yearRaw),
            genre = genres.firstOrNull().orEmpty(),
            genres = genres,
            language = sanitizeLanguage(o.optString("language")),
            confidence = confidence,
            candidateIndex = candidateIndex
        )
    }

    /**
     * Parses the model response leniently: valid entries with unique in-range
     * indices are kept, missing/invalid entries are reported by omission so the
     * caller can retry/mark exactly those tracks instead of skipping a whole
     * chunk silently.
     */
    private fun parseContent(content: String, count: Int): Map<Int, AiTrackResult>? {
        if (count <= 0) return null
        val arr = extractJsonArray(content) ?: return null
        if (arr.length() == 0) return null
        var anyExplicitIndex = false
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.has("index")) anyExplicitIndex = true
        }
        val map = LinkedHashMap<Int, AiTrackResult>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val idx = if (anyExplicitIndex) {
                if (!o.has("index")) continue
                o.optInt("index", -1)
            } else {
                i
            }
            if (idx !in 0 until count) continue
            if (map.containsKey(idx)) continue
            map[idx] = parseResultObject(o)
        }
        if (map.isEmpty()) return null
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

    private fun candidateBelongsToTrack(
        candidate: AiCandidate?,
        currentTitle: String,
        currentArtist: String,
        fileName: String
    ): Boolean {
        if (candidate == null) return false
        if (candidate.title.isBlank() || candidate.artist.isBlank()) return false
        val parsed = FileNameParser.parse(fileName, "")
        val titleEvidence = ArrayList<String>()
        if (!isUnknownTitle(currentTitle)) titleEvidence.add(currentTitle)
        if (!isUnknownTitle(parsed.first)) titleEvidence.add(parsed.first)
        val artistEvidence = ArrayList<String>()
        if (!isUnknownArtist(currentArtist)) artistEvidence.add(currentArtist)
        if (!isUnknownArtist(parsed.second)) artistEvidence.add(parsed.second)
        val titleOk = titleEvidence.any { TrackMatcher.titleMatches(it, candidate.title) }
        val artistOk = artistEvidence.isEmpty() ||
            artistEvidence.any { TrackMatcher.artistMatches(it, candidate.artist) }
        return titleOk && artistOk
    }

    private fun shouldAcceptArtist(
        current: String,
        proposed: String,
        fileName: String,
        candidate: AiCandidate?,
        high: Boolean,
        manual: Boolean,
        aiFirst: Boolean
    ): Boolean {
        if (manual) return false
        if (proposed.isBlank()) return false
        if (sameText(current, proposed)) return true
        if (isUnknownArtist(current)) {
            // Empty/placeholder artist: AI may fill it, but a candidate that
            // clearly belongs to another track must not be used.
            if (candidate != null && !candidateBelongsToTrack(candidate, "", current, fileName)) {
                return false
            }
            return true
        }
        if (aiFirst) {
            // Local ID3 tags are only a draft: accept a confident correction or
            // a close spelling fix (typo) even without a catalog candidate.
            if (high) return true
            val cur = TrackMatcher.normalize(current)
            val prop = TrackMatcher.normalize(proposed)
            return cur.isNotBlank() && prop.isNotBlank() &&
                TrackMatcher.similarity(cur, prop) >= 0.6
        }
        // Replacing a real value in catalog mode needs a grounded candidate.
        val c = candidate ?: return false
        if (!candidateBelongsToTrack(c, "", current, fileName)) return false
        if (!TrackMatcher.artistMatches(c.artist, proposed)) return false
        return high
    }

    private fun shouldAcceptTitle(
        current: String,
        proposed: String,
        artist: String,
        fileName: String,
        candidate: AiCandidate?,
        high: Boolean,
        manual: Boolean,
        aiFirst: Boolean
    ): Boolean {
        if (manual) return false
        if (proposed.isBlank()) return false
        if (sameText(current, proposed)) return true
        if (isUnknownTitle(current)) {
            if (candidate != null && !candidateBelongsToTrack(candidate, current, artist, fileName)) {
                return false
            }
            return true
        }
        if (aiFirst) {
            if (high) return true
            val cur = TrackMatcher.normalize(current)
            val prop = TrackMatcher.normalize(proposed)
            return cur.isNotBlank() && prop.isNotBlank() &&
                TrackMatcher.similarity(cur, prop) >= 0.6
        }
        val c = candidate ?: return false
        if (!candidateBelongsToTrack(c, current, artist, fileName)) return false
        if (!TrackMatcher.titleMatches(c.title, proposed)) return false
        if (artist.isNotBlank() && c.artist.isNotBlank() &&
            !TrackMatcher.artistMatches(artist, c.artist)
        ) return false
        return high
    }

    private fun shouldAcceptAlbum(
        current: String,
        proposed: String,
        title: String,
        artist: String,
        fileName: String,
        candidate: AiCandidate?,
        high: Boolean,
        manual: Boolean,
        aiFirst: Boolean
    ): Boolean {
        if (manual) return false
        if (proposed.isBlank()) return false
        val cleanProposed = sanitizeAlbum(proposed)
        if (cleanProposed.isBlank()) return false
        val candidateAlbum = candidate?.album?.let { sanitizeAlbum(it) }.orEmpty()
        val candidateOk = candidate != null &&
            candidateBelongsToTrack(candidate, title, artist, fileName) &&
            candidateAlbum.isNotBlank() &&
            sameText(candidateAlbum, cleanProposed) &&
            TrackMatcher.titleMatches(title, candidate.title) &&
            (artist.isBlank() || candidate.artist.isBlank() ||
                TrackMatcher.artistMatches(artist, candidate.artist))
        if (isUnknownAlbum(current)) {
            if (TrackMatcher.isCompilationAlbum(cleanProposed)) return false
            return candidate == null || candidateOk
        }
        if (sameText(current, cleanProposed)) return true
        if (TrackMatcher.isCompilationAlbum(cleanProposed) &&
            !TrackMatcher.isCompilationAlbum(current)
        ) return false
        if (aiFirst) {
            // Replace compilation titles ("The Best", "50 лучших песен",
            // "Хиты 2018") with the real studio album from the AI draft check.
            if (TrackMatcher.isCompilationAlbum(current)) return true
            if (high) return true
            val cur = TrackMatcher.normalize(current)
            val prop = TrackMatcher.normalize(cleanProposed)
            return cur.isNotBlank() && prop.isNotBlank() &&
                TrackMatcher.similarity(cur, prop) >= 0.5
        }
        return high && candidateOk
    }

    private fun shouldAcceptYear(
        current: Int,
        proposed: Int,
        candidate: AiCandidate?,
        fileName: String,
        title: String,
        artist: String,
        high: Boolean,
        manual: Boolean
    ): Boolean {
        if (manual) return false
        if (proposed !in 1850..(currentYear() + 1)) return false
        val candidateConfirms = candidate != null && candidate.year == proposed &&
            candidateBelongsToTrack(candidate, title, artist, fileName)
        if (current <= 0) return true
        if (proposed == current) return true
        // Never move a known year forward to a later reissue. An earlier year
        // (original release) is accepted when the AI is confident or a catalog
        // candidate confirms it.
        if (proposed >= current) return false
        return high || candidateConfirms
    }

    private fun shouldAcceptGenre(
        current: String,
        proposed: String,
        candidate: AiCandidate?,
        manual: Boolean
    ): Boolean {
        if (manual) return false
        if (proposed.isBlank()) return false
        if (proposed !in allowedGenres) return false
        if (!GenreNormalizer.isReal(proposed)) return false
        val currentNorm = GenreNormalizer.normalize(current)
        // "Саундтреки" is often a false tag on local files: let AI replace it
        // with the real genre of the song.
        if (currentNorm == GenreNormalizer.SOUNDTRACK) {
            return proposed != GenreNormalizer.SOUNDTRACK
        }
        // Only fill a missing/invalid genre; never replace another real one.
        if (GenreNormalizer.isReal(currentNorm)) return false
        return true
    }

    private fun shouldAcceptLanguage(
        current: String,
        currentInfo: FieldInfo,
        proposed: String,
        high: Boolean,
        title: String,
        artist: String,
        album: String,
        genre: String,
        candidate: AiCandidate?,
        manual: Boolean
    ): Boolean {
        if (manual) return false
        if (proposed.isBlank() || proposed !in LanguageDetector.all) return false
        if (proposed == LanguageDetector.UNKNOWN) return false
        if (current == proposed) return true
        val currentKnown = current.isNotBlank() && current != LanguageDetector.UNKNOWN
        // Never replace a reliable/confirmed known language from weak model output.
        if (currentKnown && currentInfo.isReliable) return false
        if (currentKnown && currentInfo.confidence >= 0.65) return false
        if (!currentKnown) {
            // AI-first: fill the missing language (vocal language or
            // "Инструментал"); it is stored as NEEDS_REVIEW by the caller.
            if (proposed == LanguageDetector.INSTRUMENTAL) {
                return high || LanguageDetector.isInstrumental(title, album, genre)
            }
            return true
        }
        if (!high) return false
        // Replacing a detected language: require local heuristic agreement.
        val heuristic = LanguageDetector.detectWithConfidence(title, artist, album, genre)
        return heuristic.language == proposed && heuristic.confidence >= 0.80 ||
            (proposed == LanguageDetector.INSTRUMENTAL &&
                LanguageDetector.isInstrumental(title, album, genre))
    }

    data class BatchOutcome(
        val results: Map<Int, AiTrackResult>,
        val failedIndices: Set<Int>,
        val fatal: Boolean,
        val error: String = ""
    )

    internal data class ChunkValidation(
        val accepted: Map<Int, AiTrackResult>,
        val error: String
    )

    /**
     * Validates a parsed chunk response: only in-range track indices and valid
     * candidate indices are accepted. Missing/invalid entries remain errors so
     * the scanner can mark those exact tracks for retry.
     */
    internal fun validateChunkResults(
        chunk: List<AiTrackInput>,
        parsed: Map<Int, AiTrackResult>
    ): ChunkValidation {
        val out = LinkedHashMap<Int, AiTrackResult>()
        var error = ""
        for ((idx, result) in parsed) {
            if (idx !in chunk.indices) {
                if (error.isBlank()) error = "ИИ вернул результат для чужого трека"
                continue
            }
            val candidateCount = chunk[idx].candidates.size
            if (result.candidateIndex < -1 || result.candidateIndex >= candidateCount) {
                if (error.isBlank()) error = "ИИ сослался на несуществующего кандидата"
                continue
            }
            val input = chunk[idx]
            // Opaque file names (only random digits/separators) carry no usable
            // evidence. Without a user hint or manual anchor the model must not
            // invent metadata, so every field is discarded.
            if (isOpaqueNumericName(input.fileName) &&
                input.manualFields.isEmpty() && input.hint.isBlank()
            ) {
                out[idx] = AiTrackResult(confidence = result.confidence)
                continue
            }
            out[idx] = result
        }
        if (error.isBlank() && chunk.indices.any { it !in out.keys }) {
            error = "Ответ ИИ неполный для части треков"
        }
        return ChunkValidation(out, error)
    }

    internal fun parseContentForTests(content: String, count: Int): Map<Int, AiTrackResult>? =
        parseContent(content, count)

    /**
     * True for names like "2_5417831713231383371.flac": no words, only digits
     * and separators (at least four digits). Such names must never produce
     * guessed metadata.
     */
    internal fun isOpaqueNumericName(fileName: String): Boolean {
        val stem = fileName.substringBeforeLast('.').trim()
        if (stem.isEmpty()) return false
        if (stem.any { it.isLetter() }) return false
        val digits = stem.count { it.isDigit() }
        return digits >= 4
    }

    private data class ChunkAttempt(
        val results: Map<Int, AiTrackResult>,
        val error: String,
        val fatal: Boolean
    )

    /**
     * Sends one chunk and retries it once on parsing/network errors or an
     * incomplete response. Accepted entries from a partial response are kept.
     */
    private suspend fun requestChunkWithRetry(
        chunk: List<AiTrackInput>,
        apiKey: String,
        endpoint: AiEndpoint
    ): ChunkAttempt {
        val accepted = LinkedHashMap<Int, AiTrackResult>()
        var lastError = ""
        var fatal = false
        for (attempt in 0 until 2) {
            currentCoroutineContext().ensureActive()
            val out = postChat(chunk, apiKey, endpoint)
            if (out.content == null) {
                lastError = out.error.ifBlank { lastError.ifBlank { "ИИ недоступен" } }
                if (isFatalError(lastError)) {
                    fatal = true
                    break
                }
                if (attempt == 0) delay(800L)
                continue
            }
            val parsed = parseContent(out.content, chunk.size)
            if (parsed == null) {
                lastError = "Ответ ИИ не соответствует запросу (JSON/индексы)"
                if (attempt == 0) delay(800L)
                continue
            }
            val validation = validateChunkResults(chunk, parsed)
            accepted.putAll(validation.accepted)
            val missing = chunk.indices.any { it !in accepted.keys }
            if (!missing) {
                lastError = ""
                break
            }
            lastError = validation.error.ifBlank { "Ответ ИИ неполный для части треков" }
            if (attempt == 0) delay(800L)
        }
        return ChunkAttempt(accepted, lastError, fatal)
    }

    /**
     * Verifies tracks in batches of [BATCH_SIZE]. A failed batch is retried
     * once and, if it still fails, split in half so one bad response never
     * silently drops all 15 tracks. Partial responses are returned and every
     * missing/invalid track index is reported in [BatchOutcome.failedIndices].
     * Fatal errors (auth/quota/not configured) are flagged so the scanner can
     * stop immediately without silently pretending the rest were checked.
     */
    suspend fun verifyBatchDetailed(
        tracks: List<AiTrackInput>,
        apiKey: String,
        endpoint: AiEndpoint? = null
    ): BatchOutcome {
        if (tracks.isEmpty()) return BatchOutcome(emptyMap(), emptySet(), false, "")
        lastError = ""
        if (apiKey.isBlank()) {
            lastError = "Ключ ИИ не настроен (необязательно)"
            return BatchOutcome(emptyMap(), tracks.indices.toSet(), true, lastError)
        }
        val ep = endpoint ?: AiRouter.resolve(apiKey)
        val merged = LinkedHashMap<Int, AiTrackResult>()
        var fatal = false
        var error = ""
        val indexed = tracks.mapIndexed { index, input -> index to input }
        val pending = java.util.ArrayDeque<Pair<List<Pair<Int, AiTrackInput>>, Int>>()
        for (batch in indexed.chunked(BATCH_SIZE)) {
            pending.addLast(batch to 0)
        }
        while (pending.isNotEmpty() && !fatal) {
            currentCoroutineContext().ensureActive()
            val (batch, depth) = pending.removeFirst()
            val inputs = batch.map { it.second }
            val attempt = requestChunkWithRetry(inputs, apiKey, ep)
            for ((localIdx, result) in attempt.results) {
                val originalIdx = batch.getOrNull(localIdx)?.first ?: continue
                merged[originalIdx] = result
            }
            if (attempt.fatal) {
                if (attempt.error.isNotBlank()) {
                    error = attempt.error
                    lastError = attempt.error
                }
                fatal = true
                break
            }
            val failedItems = batch.filterIndexed { localIdx, _ ->
                localIdx !in attempt.results.keys
            }
            if (failedItems.isEmpty()) continue
            error = attempt.error.ifBlank { "Ответ ИИ неполный для части треков" }
            lastError = error
            if (failedItems.size > 1 && depth < MAX_SPLIT_DEPTH) {
                val mid = failedItems.size / 2
                pending.addLast(failedItems.subList(0, mid).toList() to depth + 1)
                pending.addLast(failedItems.subList(mid, failedItems.size).toList() to depth + 1)
            }
        }
        val failed = tracks.indices.filter { it !in merged.keys }.toSet()
        if (failed.isNotEmpty() && error.isBlank()) {
            error = "Не все треки проверены ИИ"
            lastError = error
        }
        if (merged.isEmpty()) return BatchOutcome(emptyMap(), failed, fatal, error)
        return BatchOutcome(merged, failed, fatal, error)
    }

    private fun isFatalError(message: String): Boolean =
        message.contains("Ключ ИИ") ||
            message.contains("Лимит запросов") ||
            message.contains("HTTP 401") ||
            message.contains("HTTP 403") ||
            message.contains("HTTP 429")

    suspend fun verifyBatch(
        tracks: List<AiTrackInput>,
        apiKey: String = "",
        endpoint: AiEndpoint? = null
    ): Map<Int, AiTrackResult>? {
        val outcome = verifyBatchDetailed(tracks, apiKey, endpoint)
        return if (outcome.results.isEmpty()) null else outcome.results
    }

    /**
     * Single-track check used by the manual metadata editor button. The
     * [AiTrackInput] may carry a free-form [AiTrackInput.hint] (song context)
     * and the track duration so the model can identify the composition.
     */
    suspend fun verifySingle(
        track: AiTrackInput,
        apiKey: String = "",
        endpoint: AiEndpoint? = null
    ): AiTrackResult? {
        val map = verifyBatch(listOf(track), apiKey, endpoint) ?: return null
        return map[0]
    }

    /**
     * Conservative merge of an AI result into existing metadata. Values are
     * only replaced when they are blank/placeholder or pass an explicit
     * validation against the current tags, file name and chosen candidate.
     *
     * Manually edited fields are hard anchors: they are never overwritten, but
     * the rest of the metadata is still filled from the AI result.
     */
    fun applyResult(
        meta: TrackMeta,
        result: AiTrackResult,
        fileName: String = "",
        inputCandidates: List<AiMetadataVerifier.AiCandidate> = emptyList()
    ): TrackMeta {
        val locked = meta.manualFields
        // No catalog candidates means AI-first mode: existing local tags are
        // only a draft and may be corrected by the model.
        val aiFirst = inputCandidates.isEmpty()
        val candidate = if (result.candidateIndex in inputCandidates.indices) {
            inputCandidates[result.candidateIndex]
        } else null
        val candidateConfirmed = candidate != null &&
            candidateBelongsToTrack(candidate, meta.title, meta.artist, fileName)
        // A selected candidate that does not belong to this concrete track is a
        // grounding failure: reject the whole result.
        if (result.candidateIndex >= 0 && !candidateConfirmed) return meta
        val useCandidate = if (candidateConfirmed) candidate else null
        val high = isHighConfidence(result)

        val proposedArtist = result.artist.ifBlank { useCandidate?.artist.orEmpty() }
        val proposedTitle = result.title.ifBlank { useCandidate?.title.orEmpty() }
        val proposedAlbum = result.album.ifBlank {
            sanitizeAlbum(useCandidate?.album.orEmpty())
        }
        val proposedYear = if (result.year > 0) result.year else useCandidate?.year ?: 0
        val proposedGenres = (result.genres.ifEmpty {
            listOf(result.genre).filter { it.isNotBlank() }
        } + listOfNotNull(sanitizeGenre(useCandidate?.genre.orEmpty()).takeIf { it.isNotBlank() }))
            .distinct()
        val proposedGenre = proposedGenres.firstOrNull().orEmpty()

        var artist = meta.artist
        var artistInfo = meta.artistInfo
        if (proposedArtist.isNotBlank() &&
            shouldAcceptArtist(
                meta.artist, proposedArtist, fileName, useCandidate, high,
                ManualFields.ARTIST in locked, aiFirst
            )
        ) {
            if (!sameText(meta.artist, proposedArtist)) {
                artist = proposedArtist
                artistInfo = FieldInfo(
                    "ai", if (high) 0.88 else 0.68,
                    if (high) FieldStatus.HIGH else FieldStatus.NEEDS_REVIEW,
                    if (useCandidate != null) "ai_candidate" else "ai_verifier"
                )
            }
        }

        var title = meta.title
        var titleInfo = meta.titleInfo
        if (proposedTitle.isNotBlank() &&
            shouldAcceptTitle(
                meta.title, proposedTitle, artist, fileName, useCandidate, high,
                ManualFields.TITLE in locked, aiFirst
            )
        ) {
            if (!sameText(meta.title, proposedTitle)) {
                title = proposedTitle
                titleInfo = FieldInfo(
                    "ai", if (high) 0.88 else 0.68,
                    if (high) FieldStatus.HIGH else FieldStatus.NEEDS_REVIEW,
                    if (useCandidate != null) "ai_candidate" else "ai_verifier"
                )
            }
        }

        var album = meta.album
        var albumInfo = meta.albumInfo
        var releaseType = meta.releaseType
        if (proposedAlbum.isNotBlank() &&
            shouldAcceptAlbum(
                meta.album, proposedAlbum, title, artist, fileName, useCandidate, high,
                ManualFields.ALBUM in locked, aiFirst
            )
        ) {
            val clean = sanitizeAlbum(proposedAlbum)
            if (clean.isNotBlank() && !sameText(meta.album, clean)) {
                album = clean
                albumInfo = FieldInfo(
                    "ai", if (high) 0.84 else 0.66,
                    if (high) FieldStatus.HIGH else FieldStatus.NEEDS_REVIEW,
                    "ai_candidate"
                )
                if (useCandidate != null) {
                    val fromRaw = ReleaseType.fromRaw(useCandidate.releaseType)
                    releaseType = if (fromRaw != ReleaseType.UNKNOWN) fromRaw else {
                        val classified = MetadataPolicy.classifyReleaseType(
                            Candidate(
                                title = useCandidate.title,
                                artist = useCandidate.artist,
                                album = useCandidate.album,
                                year = useCandidate.year,
                                releaseType = useCandidate.releaseType
                            )
                        )
                        if (classified != ReleaseType.UNKNOWN) classified else meta.releaseType
                    }
                }
            }
        }

        var year = meta.year
        var yearInfo = meta.yearInfo
        var originalYear = meta.originalYear
        var editionYear = meta.editionYear
        if (proposedYear > 0 &&
            shouldAcceptYear(
                meta.year, proposedYear, useCandidate, fileName, title, artist, high,
                ManualFields.YEAR in locked
            )
        ) {
            if (proposedYear != meta.year) {
                year = proposedYear
                originalYear = proposedYear
                if (editionYear <= 0) editionYear = meta.editionYear
                yearInfo = FieldInfo(
                    "ai", if (high) 0.84 else 0.66,
                    if (high) FieldStatus.HIGH else FieldStatus.NEEDS_REVIEW,
                    "ai_candidate_year"
                )
            }
        }

        var genre = meta.genre
        var genreInfo = meta.genreInfo
        if (proposedGenre.isNotBlank() &&
            shouldAcceptGenre(meta.genre, proposedGenre, useCandidate, ManualFields.GENRE in locked)
        ) {
            if (GenreNormalizer.normalize(meta.genre) != proposedGenre) {
                genre = proposedGenre
                genreInfo = FieldInfo("ai", 0.78, FieldStatus.HIGH, "ai_candidate_genre")
            }
        }

        var language = meta.language
        var languageInfo = meta.languageInfo
        if (result.language.isNotBlank() &&
            shouldAcceptLanguage(
                meta.language, meta.languageInfo, result.language, high,
                title, artist, album, genre, useCandidate,
                ManualFields.LANGUAGE in locked
            )
        ) {
            if (result.language != meta.language) {
                language = result.language
                languageInfo = FieldInfo("ai", 0.58, FieldStatus.NEEDS_REVIEW, "ai_unverified_language")
            }
        }

        if (artist == meta.artist && title == meta.title && album == meta.album &&
            year == meta.year && genre == meta.genre && language == meta.language
        ) return meta

        val genres = LinkedHashSet<String>()
        if (GenreNormalizer.isReal(GenreNormalizer.normalize(genre))) genres.add(GenreNormalizer.normalize(genre))
        if (ManualFields.GENRE !in locked) {
            for (g in proposedGenres) {
                if (genres.size >= 2) break
                if (GenreNormalizer.isReal(GenreNormalizer.normalize(g))) genres.add(g)
            }
        }
        val genreReplacedSoundtrack = GenreNormalizer.normalize(meta.genre) == GenreNormalizer.SOUNDTRACK &&
            GenreNormalizer.normalize(genre) != GenreNormalizer.SOUNDTRACK
        for (g in meta.genres) {
            if (genreReplacedSoundtrack && GenreNormalizer.normalize(g) == GenreNormalizer.SOUNDTRACK) continue
            genres.add(g)
        }
        val languages = LinkedHashSet<String>()
        if (language.isNotBlank() && language != LanguageDetector.UNKNOWN) languages.add(language)
        languages.addAll(meta.languages)

        return meta.copy(
            artist = artist,
            title = title,
            album = album,
            year = year,
            genre = genre,
            language = language,
            artistInfo = artistInfo,
            titleInfo = titleInfo,
            albumInfo = albumInfo,
            yearInfo = yearInfo,
            genreInfo = genreInfo,
            languageInfo = languageInfo,
            genres = genres.toList(),
            languages = languages.toList(),
            originalYear = originalYear,
            editionYear = editionYear,
            releaseType = releaseType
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
            Log.w(TAG, "Failed to resolve display name", e)
        }
        return Uri.parse(uri).lastPathSegment.orEmpty()
    }
}
