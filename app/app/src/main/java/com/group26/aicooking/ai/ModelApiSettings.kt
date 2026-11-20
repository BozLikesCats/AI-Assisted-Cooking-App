package com.group26.aicooking.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

const val DEFAULT_MODEL_BASE_URL = "https://dashscope.aliyuncs.com/compatible-mode/v1/"
const val DEFAULT_MODEL_NAME = "qwen3.8-flash"
const val LEGACY_COOKING_PROMPT_VERSION = "alpha-direct-ask-v1"
const val DIRECT_COOKING_PROMPT_VERSION = "alpha-direct-ask-v2"

/** 临时凭据只驻留进程内存；普通字符串输出始终隐藏密钥。 */
class ModelApiConfiguration(
    val baseUrl: String = DEFAULT_MODEL_BASE_URL,
    val model: String = DEFAULT_MODEL_NAME,
    val apiKey: String = "",
    val expiresAtSeconds: Long = 0,
    val revision: Long = 0,
) {
    val configured get() = apiKey.isNotEmpty()
    fun expired(nowSeconds: Long) = configured && expiresAtSeconds <= nowSeconds
    override fun toString() = "ModelApiConfiguration(model=$model, configured=$configured, apiKey=<redacted>)"
}

/** 北京官方直连配置；保存时仅校验格式，不测试连接或申请新凭据。 */
class ModelApiSettings(private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 }) {
    private val mutable = MutableStateFlow(ModelApiConfiguration())
    val state = mutable.asStateFlow()

    fun configure(baseUrl: String, model: String, apiKey: String, expiresAtSeconds: Long) {
        val normalizedUrl = validateModelBaseUrl(baseUrl)
        val name = model.trim()
        require(name.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}"))) { "Enter a valid model name." }
        val key = apiKey.trim()
        require(key.startsWith("st-") && key.length > 3 && key.all { it in '!'..'~' }) {
            "Use a temporary API key (st-), not a permanent key or gateway access code."
        }
        val now = nowSeconds()
        require(expiresAtSeconds > now && expiresAtSeconds - now <= 1800) {
            "Enter expires_at in Unix seconds, within the next 30 minutes. Check the device clock."
        }
        mutable.value = ModelApiConfiguration(normalizedUrl, name, key, expiresAtSeconds, state.value.revision + 1)
    }

    fun clear() { mutable.value = ModelApiConfiguration(revision = state.value.revision + 1) }

    fun requireUsable(): ModelApiConfiguration {
        val current = state.value
        if (!current.configured) throw AiFailure("NOT_CONFIGURED", "Direct model API is not configured. Add a temporary key in Settings or continue manually.")
        if (current.expired(nowSeconds())) throw AiFailure("KEY_EXPIRED", "The temporary API key has expired. Generate a new key on your trusted computer and update Settings.")
        return current
    }
}

internal fun validateModelBaseUrl(value: String): String {
    val url = value.trim().toHttpUrlOrNull()
    require(url != null && url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
        url.query == null && url.fragment == null && url.encodedPath.trimEnd('/') == "/compatible-mode/v1" &&
        (url.host == "dashscope.aliyuncs.com" || url.host.matches(Regex("[a-z0-9-]+\\.cn-beijing\\.maas\\.aliyuncs\\.com")))) {
        "Use the official Beijing Model Studio Base URL ending in /compatible-mode/v1/."
    }
    return url.toString().trimEnd('/') + "/"
}
