package com.musmusik.app

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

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

/**
 * Small dependency-free HTTP client (pure JDK, JVM-testable).
 *
 * Properties:
 *  - strict connect/read timeouts;
 *  - bounded response size;
 *  - one soft retry for 429/503 with a short pause;
 *  - MusicBrainz throttle (<= 1 req/sec);
 *  - API keys/fingerprints are redacted from diagnostics.
 */
object PipelineHttp {
    const val USER_AGENT = "MusMusik/1.0 (https://github.com/musmusik-app/musmusik)"
    private val secretQuery = safeRegex(
        "(?i)(api_key|client|key|token|access_token|fingerprint)=([^&]+)"
    )
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 9000
    private const val MAX_RESPONSE_BYTES = 12 * 1024 * 1024
    private const val SOFT_RETRY_DELAY_MS = 1200L

    internal fun redactUrl(url: String): String =
        secretQuery.replace(url) { m -> "${m.groupValues[1]}=***" }

    fun encodeQuery(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    fun getBytes(
        url: String,
        accept: String = "application/json",
        throttle: Boolean = false,
        headers: Map<String, String> = emptyMap()
    ): ByteArray? {
        if (url.isBlank()) return null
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
                    for ((name, value) in headers) {
                        if (name.isNotBlank() && value.isNotBlank()) {
                            setRequestProperty(name, value)
                        }
                    }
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
                                throw IOException("Response too large for ${redactUrl(url)}")
                            }
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                }
                if (code == 400 || code == 404 || code == 410) return null
                // Soft one-time retry for rate limits (429/503): pause and try again.
                if ((code == 429 || code == 503) && attempt == 0) {
                    retry = true
                } else if (code == 403 || code == 429 || code >= 500) {
                    // Rate limits and transient server errors must not be cached as "not found".
                    throw IOException("HTTP $code for ${redactUrl(url)}")
                } else {
                    return null
                }
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                throw IOException("Network error for ${redactUrl(url)}: ${e.message}", e)
            } finally {
                try {
                    conn?.disconnect()
                } catch (_: Exception) {
                }
            }
            if (retry) {
                attempt++
                try {
                    Thread.sleep(SOFT_RETRY_DELAY_MS)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("Interrupted while retrying ${redactUrl(url)}", e)
                }
                continue
            }
        }
    }

    fun getJson(
        url: String,
        throttle: Boolean = false,
        headers: Map<String, String> = emptyMap()
    ): org.json.JSONObject? {
        val bytes = getBytes(url, "application/json", throttle, headers) ?: return null
        return try {
            org.json.JSONObject(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            null
        }
    }

    fun getJsonArray(
        url: String,
        throttle: Boolean = false,
        headers: Map<String, String> = emptyMap()
    ): org.json.JSONArray? {
        val bytes = getBytes(url, "application/json", throttle, headers) ?: return null
        return try {
            org.json.JSONArray(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            null
        }
    }
}
