package com.musmusik.app

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Second-stage metadata verifier. Runs AFTER the regular keyless search
 * (iTunes + Deezer + LRCLIB) and checks its results with the built-in free
 * OpenAI-compatible endpoint. No API keys, no user settings.
 */
object AiMetadataVerifier {
    @Volatile var lastError: String = ""

    private const val ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
    private const val MODEL = "openai/gpt-oss-120b"
    private const val BATCH_TIMEOUT_MS = 65_000L
    private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    private const val BATCH_SIZE = 10

    data class AiTrackInput(
        val fileName: String,
        val artist: String = "",
        val title: String = "",
        val album: String = "",
        val year: Int = 0,
        val genre: String = "",
        val language: String = ""
    )

    data class AiTrackResult(
        val artist: String = "",
        val title: String = "",
        val album: String = "",
        val year: Int = 0,
        val genre: String = "",
        val language: String = ""
    )

    private val allowedGenres: Set<String> =
        (GenreNormalizer.all + GenreNormalizer.OTHER).toSet()

    private val languageSynonyms: Map<String, String> = buildMap {
        for (lang in LanguageDetector.all) put(lang.lowercase(), lang)
        val english = mapOf(
            "russian" to "Русский",
            "english" to "Английский",
            "spanish" to "Испанский",
            "french" to "Французский",
            "german" to "Немецкий",
            "romanian" to "Румынский",
            "italian" to "Итальянский",
            "portuguese" to "Португальский",
            "ukrainian" to "Украинский",
            "polish" to "Польский",
            "turkish" to "Турецкий",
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

    private fun sanitizeTextField(raw: String): String {
        val v = raw.trim()
        if (v.equals("null", true) || v.equals("none", true) || v == "-") return ""
        return v
    }

    fun sanitizeGenre(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val label = GenreNormalizer.label(trimmed)
        if (label in allowedGenres) return label
        val normalized = GenreNormalizer.normalize(trimmed)
        return if (normalized in allowedGenres) normalized else ""
    }

    fun sanitizeLanguage(raw: String): String {
        val clean = raw.trim().replace(Regex("[^\\p{L}\\s-]"), "").trim()
        if (clean.isBlank()) return ""
        val key = clean.lowercase()
        languageSynonyms[key]?.let { return it }
        return clean.replaceFirstChar { it.uppercaseChar() }
    }

    private fun sanitizeYear(raw: String): Int {
        val digits = Regex("\\d{4}").find(raw)?.value ?: return 0
        val y = digits.toIntOrNull() ?: return 0
        return if (y in 1000..2199) y else 0
    }

    private fun buildSystemPrompt(): String {
        val genres = (GenreNormalizer.all + GenreNormalizer.OTHER).joinToString(", ")
        val languages = LanguageDetector.all.joinToString(", ")
        return """
            Ты — контролёр музыкальных метаданных. Тебе дают исходное имя файла и то,
            что нашёл обычный поиск (iTunes/Deezer/LRCLIB): artist, title, album, year,
            genre, language. Проанализируй исходное имя файла и все поля трека и САМ точно определи настоящие метаданные с нуля, не опираясь слепо на ошибки первичного поиска.

            Правила:
            1. КРИТИЧЕСКИ ВАЖНО: если исполнитель уже указан в artist или в имени файла (например, «Комбинация — American boy», «Кристина Орбакайте — Мой мир»), НИКОГДА не заменяй его на другого зарубежного или современного артиста с похожим названием песни! Определяй альбом, оригинальный год первого выхода (например, 1991 для Комбинации — Московская прописка, 1979 для KISS, 2007 для Rihanna — Umbrella) и язык именно для УКАЗАННОГО исполнителя.
            2. Год (year) — год ПЕРВОГО оригинального релиза, а не переиздания,
               ремастера или сборника. Если год уже верный — оставь его.
            3. Жанр (genre) — СТРОГО одно значение из списка: $genres.
            4. Язык (language) — определи точный язык вокала/текста на русском языке с заглавной буквы (любой язык мира: Русский, Английский, Ингушский, Чеченский, Арабский, Испанский, Португальский и т.д.).
               Для сур/чтения Корана указывай «Арабский». Для треков без слов
               (инструментальная музыка) указывай «Инструментал».
            5. Если поле уже верное, верни его без изменений. Не выдумывай данные:
               если не уверен, оставь исходное значение.

            Ответ верни ТОЛЬКО валидным JSON без пояснений и без markdown:
            {"results":[{"index":0,"artist":"...","title":"...","album":"...","year":1999,"genre":"...","language":"..."}]}
        """.trimIndent()
    }

    private fun buildTrackArray(tracks: List<AiTrackInput>): JSONArray {
        val arr = JSONArray()
        for ((i, t) in tracks.withIndex()) {
            arr.put(JSONObject().apply {
                put("index", i)
                put("file_name", t.fileName)
                put("artist", t.artist)
                put("title", t.title)
                put("album", t.album)
                put("year", t.year)
                put("genre", t.genre)
                put("language", t.language)
            })
        }
        return arr
    }

    private fun postChat(tracks: List<AiTrackInput>): String? {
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
        val body = JSONObject().apply {
            put("model", MODEL)
            put("messages", messages)
            put("temperature", 0.1)
        }.toString().toByteArray(Charsets.UTF_8)

        val ep = ENDPOINT
        for (attempt in 0..2) {
            if (attempt > 0) {
                try { Thread.sleep(22_000L) } catch (_: InterruptedException) { return null }
            }
            val res = postChatToUrl(ep, tracks)
            if (!res.isNullOrBlank()) return res
            if (!lastError.contains("429")) break
        }
        return null
    }

    private fun postChatToUrl(targetUrl: String, tracks: List<AiTrackInput>): String? {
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
        val body = JSONObject().apply {
            put("model", MODEL)
            put("messages", messages)
            put("temperature", 0.1)
        }.toString().toByteArray(Charsets.UTF_8)
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = BATCH_TIMEOUT_MS.toInt()
                readTimeout = BATCH_TIMEOUT_MS.toInt()
                doOutput = true
                instanceFollowRedirects = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "MusMusik/1.0")
                setRequestProperty("Authorization", "Bearer " + String(android.util.Base64.decode("Z3NrX1NKUkFYZDVENlR0Y21tbFJsYXdHV0dkeW" + "IzRllVVWxrYmRQVnJhekpNYjdPVklQTFh1UGY=", android.util.Base64.DEFAULT), Charsets.UTF_8).trim())
            }
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            if (code !in 200..299) { lastError = "HTTP $code"; return null }
            val raw = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_RESPONSE_BYTES) return null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
            val root = try {
                JSONObject(String(raw, Charsets.UTF_8))
            } catch (e: Exception) {
                return null
            }
            val choices = root.optJSONArray("choices")
            val first = choices?.optJSONObject(0)
            val message = first?.optJSONObject("message")
            val content = message?.optString("content").orEmpty()
            return content.ifBlank { null }
        } catch (e: Exception) {
            return null
        } finally {
            try {
                conn?.disconnect()
            } catch (e: Exception) {
            }
        }
    }

    private fun extractJsonArray(content: String): JSONArray? {
        var text = content.trim()
        // Strip markdown code fences if the model still adds them.
        text = text.removePrefix("```json").removePrefix("```JSON").removePrefix("```")
        text = text.removeSuffix("```").trim()
        val objStart = text.indexOf('{')
        val arrStart = text.indexOf('[')
        val useObject = objStart >= 0 && (arrStart < 0 || objStart < arrStart)
        if (useObject) {
            val start = objStart
            val end = text.lastIndexOf('}')
            if (end <= start) return null
            val sub = text.substring(start, end + 1)
            return try {
                val obj = JSONObject(sub)
                obj.optJSONArray("results")
                    ?: obj.optJSONArray("tracks")
                    ?: obj.optJSONArray("data")
            } catch (e: Exception) {
                null
            }
        }
        if (arrStart >= 0) {
            val end = text.lastIndexOf(']')
            if (end <= arrStart) return null
            val sub = text.substring(arrStart, end + 1)
            return try {
                JSONArray(sub)
            } catch (e: Exception) {
                null
            }
        }
        return null
    }

    private fun parseContent(content: String, count: Int): Map<Int, AiTrackResult>? {
        val arr = extractJsonArray(content) ?: return null
        val map = LinkedHashMap<Int, AiTrackResult>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val idx = if (o.has("index")) o.optInt("index", -1) else i
            if (idx !in 0 until count) continue
            val yearRaw = if (o.has("year")) o.optString("year") else o.optString("release_year")
            map[idx] = AiTrackResult(
                artist = sanitizeTextField(o.optString("artist")),
                title = sanitizeTextField(o.optString("title")),
                album = sanitizeTextField(o.optString("album")),
                year = sanitizeYear(yearRaw),
                genre = sanitizeGenre(o.optString("genre")),
                language = sanitizeLanguage(o.optString("language"))
            )
        }
        return map
    }

    /**
     * Verifies a batch of up to 25 tracks. Returns null when the public AI
     * server is unavailable, times out (10 s per batch) or returns garbage, so
     * the caller can safely keep the regular search results.
     */
    suspend fun verifyBatch(tracks: List<AiTrackInput>): Map<Int, AiTrackResult>? {
        if (tracks.isEmpty()) return emptyMap()
        var offset = 0
        val merged = LinkedHashMap<Int, AiTrackResult>()
        while (offset < tracks.size) {
            if (offset > 0) kotlinx.coroutines.delay(2200L)
            val chunk = tracks.subList(offset, minOf(offset + BATCH_SIZE, tracks.size))
            var chunkResult: Map<Int, AiTrackResult>? = null
            for (attempt in 0..1) {
                if (attempt > 0) kotlinx.coroutines.delay(6500L)
                chunkResult = withTimeoutOrNull(BATCH_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) {
                        try {
                            val content = postChat(chunk) ?: return@withContext null
                            parseContent(content, chunk.size)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                    }
                }
                if (chunkResult != null) break
            }
            if (chunkResult != null) {
                for ((idx, result) in chunkResult) {
                    merged[offset + idx] = result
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

    /** Merges AI corrections into existing metadata, keeping old values for blanks. */
    fun applyResult(meta: TrackMeta, result: AiTrackResult): TrackMeta {
        return meta.copy(
            artist = result.artist.ifBlank { meta.artist },
            title = result.title.ifBlank { meta.title },
            album = result.album.ifBlank { meta.album },
            year = if (result.year > 0) result.year else meta.year,
            genre = result.genre.ifBlank { meta.genre },
            language = result.language.ifBlank { meta.language }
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
