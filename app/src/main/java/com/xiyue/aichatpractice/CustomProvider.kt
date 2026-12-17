package com.xiyue.aichatpractice

internal enum class ProviderProtocol { DEEPSEEK, OPENAI, ANTHROPIC }

internal class VideoProvider(
    val id: String,
    val name: String,
    val ark: Boolean,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val dashscope: Boolean = false
) {
    companion object {
        fun validRoot(url: String, ark: Boolean, dashscope: Boolean = false): Boolean {
            val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
            if (dashscope) return !ark && uri.scheme == "https" && uri.port in listOf(-1, 443) &&
                uri.rawPath == "/api/v1" && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
                uri.host?.matches(Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.cn-beijing\\.maas\\.aliyuncs\\.com", RegexOption.IGNORE_CASE)) == true
            val suffix = if (ark) "/api/v3" else "/v1"
            val hostOk = !uri.host.isNullOrBlank()
            return uri.scheme.equals("https", ignoreCase = true) && hostOk &&
                (uri.port == -1 || uri.port in 1..65535) && uri.rawUserInfo == null &&
                uri.rawQuery == null && uri.rawFragment == null && uri.rawPath.endsWith(suffix)
        }
    }
}

internal class CustomProvider(
    val id: String,
    val name: String,
    val protocol: ProviderProtocol,
    val baseUrl: String,
    val apiKey: String,
    val models: List<String>,
    val model: String
)

internal data class CustomConfiguration(
    val providers: List<CustomProvider> = emptyList(),
    val selectedId: String? = null,
    val persona: String = "",
    val preferProvider: Boolean = false,
    val videoProviders: List<VideoProvider> = emptyList(),
    val selectedVideoId: String? = null,
    val videoEnabled: Boolean = false
) {
    val selectedVideo: VideoProvider? get() = videoProviders.firstOrNull { it.id == selectedVideoId }
    val selected: CustomProvider? get() = providers.firstOrNull { it.id == selectedId }
}
