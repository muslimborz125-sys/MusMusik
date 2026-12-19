package com.musmusik.app

/**
 * Universal AI provider router.
 *
 * The user stores only a key in Settings; when [PROVIDER] is "auto" the
 * provider (and therefore the endpoint + default model) is detected from the
 * key prefix. Explicit providers can override the base URL and model.
 *
 * Every URL is always HTTPS. [baseUrl] is the API root (for example
 * `https://api.groq.com/openai/v1`); [chatUrl] appends `/chat/completions` and
 * [modelsUrl] is used to recover from HTTP 404 `model_not_found`.
 */
data class AiEndpoint(
    val baseUrl: String,
    val model: String,
    val provider: String = AiRouter.AUTO
) {
    val chatUrl: String
        get() = AiRouter.normalizeBaseUrl(baseUrl) + "/chat/completions"

    val modelsUrl: String
        get() = AiRouter.normalizeBaseUrl(baseUrl) + "/models"

    fun withModel(newModel: String): AiEndpoint = copy(model = newModel)
}

object AiRouter {

    const val AUTO = "auto"
    const val CUSTOM = "custom"
    const val DEFAULT_MODEL = "deepseek/deepseek-chat"

    const val PROVIDER = "ai_provider"
    const val API_KEY = "ai_api_key"
    const val BASE_URL = "ai_base_url"
    const val MODEL = "ai_model"

    /** Ordered list shown in Settings: id -> human readable label. */
    val providers: List<Pair<String, String>> = listOf(
        AUTO to "Авто по ключу",
        "proxyapi" to "ProxyAPI",
        "vsegpt" to "VseGPT",
        "deepseek" to "DeepSeek",
        "qwen" to "Qwen",
        "openrouter" to "OpenRouter",
        "groq" to "Groq",
        "openai" to "OpenAI",
        CUSTOM to "Свой URL"
    )

    private data class Preset(val baseUrl: String, val model: String)

    private val presets: Map<String, Preset> = mapOf(
        "proxyapi" to Preset("https://api.proxyapi.ru/v1", DEFAULT_MODEL),
        "vsegpt" to Preset("https://api.vsegpt.ru/v1", DEFAULT_MODEL),
        "deepseek" to Preset("https://api.deepseek.com/v1", DEFAULT_MODEL),
        "qwen" to Preset("https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
        "openrouter" to Preset("https://openrouter.ai/api/v1", DEFAULT_MODEL),
        "groq" to Preset("https://api.groq.com/openai/v1", "llama-3.1-8b-instant"),
        "openai" to Preset("https://api.openai.com/v1", "gpt-4o-mini"),
        "cerebras" to Preset("https://api.cerebras.ai/v1", "llama-3.3-70b"),
        "xai" to Preset("https://api.x.ai/v1", "grok-3-mini"),
        "perplexity" to Preset("https://api.perplexity.ai", "sonar"),
        "fireworks" to Preset("https://api.fireworks.ai/inference/v1", "accounts/fireworks/models/llama-v3p3-70b-instruct")
    )

    /** Forces HTTPS and a canonical URL root (no trailing slash, no chat suffix). */
    fun normalizeBaseUrl(raw: String): String {
        var url = raw.trim()
        if (url.isBlank()) return "https://api.proxyapi.ru/v1"
        url = url.replace(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
        if (!url.startsWith("https://", ignoreCase = true)) url = "https://$url"
        url = url.substringBefore('?').substringBefore('#').trimEnd('/')
        url = url.removeSuffix("/chat/completions").trimEnd('/')
        return url
    }

    /** Detects the provider id from the key prefix (order matters). */
    fun detectProvider(apiKey: String): String {
        val key = apiKey.trim()
        return when {
            key.startsWith("sk-or-vv-") -> "vsegpt"
            key.startsWith("sk-or-") -> "openrouter"
            key.startsWith("sk-proj-") -> "openai"
            key.startsWith("gsk_") -> "groq"
            key.startsWith("csk-") -> "cerebras"
            key.startsWith("xai-") -> "xai"
            key.startsWith("pplx-") -> "perplexity"
            key.startsWith("fw_") -> "fireworks"
            key.startsWith("sk-") -> "proxyapi"
            else -> "proxyapi"
        }
    }

    /**
     * Resolves the effective endpoint. [providerId] is one of [providers] ids;
     * an empty/unknown value is treated as "auto".
     */
    fun resolve(
        apiKey: String,
        providerId: String = AUTO,
        customBaseUrl: String = "",
        customModel: String = ""
    ): AiEndpoint {
        val requested = providerId.trim().lowercase()
        val effective = when {
            requested.isBlank() || requested == AUTO -> detectProvider(apiKey)
            requested == CUSTOM -> CUSTOM
            presets.containsKey(requested) -> requested
            else -> detectProvider(apiKey)
        }
        val modelOverride = customModel.trim()
        if (effective == CUSTOM) {
            val base = normalizeBaseUrl(customBaseUrl)
            return AiEndpoint(base, modelOverride.ifBlank { DEFAULT_MODEL }, CUSTOM)
        }
        val preset = presets.getValue(effective)
        val base = if (customBaseUrl.isNotBlank()) normalizeBaseUrl(customBaseUrl) else preset.baseUrl
        return AiEndpoint(base, modelOverride.ifBlank { preset.model }, effective)
    }

    fun label(providerId: String): String =
        providers.firstOrNull { it.first == providerId }?.second ?: providerId
}
