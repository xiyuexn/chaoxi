package com.xiyue.aichatpractice

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** API roots retain reverse-proxy prefixes. Endpoint paths are appended to this root. */
internal fun providerBaseUrl(protocol: ProviderProtocol, input: String): String {
    val uri = try { URI(input.trim()) } catch (_: Exception) {
        throw IllegalArgumentException("供应商地址无效")
    }
    require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() &&
        uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
        (uri.port == -1 || uri.port in 1..65535)) { "供应商地址须为有效 HTTPS 地址，且不含凭证、查询或片段" }
    require(uri.rawPath.orEmpty().split('/').none {
        it.equals(".", true) || it.equals("..", true) || it.contains("%2e", true) ||
            it.contains("%2f", true) || it.contains("%5c", true)
    }) { "供应商地址路径无效" }
    val path = uri.rawPath.orEmpty().trimEnd('/')
    val apiPath = when {
        path.endsWith("/v1") -> path
        protocol == ProviderProtocol.DEEPSEEK && path.isEmpty() -> ""
        path.isEmpty() -> "/v1"
        else -> path
    }
    return "https://${uri.rawAuthority}$apiPath"
}

internal data class ProviderRoute(val provider: CustomProvider?, val apiKey: String)

internal object CustomProviderClient {
    fun route(preferProvider: Boolean, selected: CustomProvider?, officialKey: String): ProviderRoute =
        if (preferProvider) ProviderRoute(selected, selected?.apiKey.orEmpty().trim())
        else ProviderRoute(null, officialKey.trim())

    fun activeProvider(preferProvider: Boolean, selected: CustomProvider?): CustomProvider? =
        if (preferProvider) selected else null

    fun supportsSearch(provider: CustomProvider): Boolean = officialHost(provider)

    /** Only official DeepSeek accepts the uploaded file IDs this app sends. */
    fun supportsAttachments(provider: CustomProvider): Boolean = officialHost(provider)

    /** Only the official DeepSeek endpoint may fall back to the separately saved official API Key. */
    fun officialEndpoint(protocol: ProviderProtocol, base: String): Boolean {
        if (protocol != ProviderProtocol.DEEPSEEK) return false
        val uri = URI(base)
        return uri.host.equals("api.deepseek.com", true) && (uri.port == -1 || uri.port == 443) &&
            uri.path in listOf("", "/v1")
    }

    /** A provider keeps its own key; official DeepSeek may borrow the key saved for DeepSeek mode. */
    fun apiKeyFor(provider: CustomProvider, officialKey: String): String =
        provider.apiKey.ifBlank { if (officialHost(provider)) officialKey else "" }

    private fun officialHost(provider: CustomProvider): Boolean = runCatching {
        officialEndpoint(provider.protocol, providerBaseUrl(provider.protocol, provider.baseUrl))
    }.getOrDefault(false)

    suspend fun models(provider: CustomProvider, officialKey: String): List<String> {
        val base = providerBaseUrl(provider.protocol, provider.baseUrl)
        val key = apiKeyFor(provider, officialKey)
        val ids = linkedSetOf<String>()
        val cursors = mutableSetOf<String>()
        var cursor: String? = null
        do {
            val query = if (provider.protocol == ProviderProtocol.ANTHROPIC) {
                "?limit=1000" + (cursor?.let { "&after_id=${URLEncoder.encode(it, "UTF-8")}" } ?: "")
            } else ""
            val root = getModels(provider, "$base/models$query", key)
            val data = root.getAsJsonArray("data") ?: throw IOException("模型列表格式无效")
            data.forEach { entry ->
                val id = entry.asJsonObject.string("id") ?: throw IOException("模型列表格式无效")
                if (id.isNotBlank()) ids.add(id)
            }
            cursor = if (provider.protocol == ProviderProtocol.ANTHROPIC &&
                root.get("has_more")?.asBoolean == true) {
                val next = root.string("last_id")?.takeIf { it.isNotBlank() }
                    ?: throw IOException("模型分页格式无效")
                if (!cursors.add(next)) throw IOException("模型分页未前进")
                next
            } else null
        } while (cursor != null)
        return ids.toList()
    }

    fun stream(
        provider: CustomProvider,
        messages: List<ChatMessage>,
        thinking: Boolean,
        search: Boolean,
        userName: String,
        language: ReplyLanguage,
        persona: String,
        apiKey: String,
        useDeepSeek: Boolean
    ): Flow<DeepSeekEvent> = callbackFlow {
        require(apiKey.isNotBlank()) { "请填写供应商 API Key" }
        val base = providerBaseUrl(provider.protocol, provider.baseUrl)
        val official = officialEndpoint(provider.protocol, base)
        val payload = payload(provider, messages, thinking, search, userName, language, persona, official, useDeepSeek)
        val endpoint = if (provider.protocol == ProviderProtocol.ANTHROPIC) "messages" else "chat/completions"
        val connection = connection(provider, "$base/$endpoint", apiKey).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "text/event-stream")
        }
        val worker = Thread({
            try {
                val bytes = payload.toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                try {
                    connection.outputStream.use { it.write(bytes) }
                } finally {
                    bytes.fill(0)
                }
                val status = connection.responseCode
                if (status != 200) throw DeepSeekHttpError(status)
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val lines = generateSequence { reader.readLine() }
                    val emit: (DeepSeekEvent) -> Boolean = { trySendBlocking(it).isSuccess }
                    if (provider.protocol == ProviderProtocol.ANTHROPIC) readAnthropic(lines, emit)
                    else DeepSeekProtocol.readStream(lines, emit)
                }
                close()
            } catch (error: Exception) {
                close(safeError(error))
            } finally {
                connection.disconnect()
            }
        }, "custom-provider-stream").apply { isDaemon = true }
        worker.start()
        awaitClose {
            connection.disconnect()
            worker.interrupt()
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun getModels(provider: CustomProvider, url: String, apiKey: String): JsonObject =
        suspendCancellableCoroutine { continuation ->
            val connection = connection(provider, url, apiKey)
            val worker = Thread({
                try {
                    val status = connection.responseCode
                    if (status != 200) throw DeepSeekHttpError(status)
                    val root = connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                        JsonParser.parseReader(it).asJsonObject
                    }
                    continuation.resume(root)
                } catch (error: Exception) {
                    continuation.resumeWithException(safeError(error))
                } finally {
                    connection.disconnect()
                }
            }, "custom-provider-models").apply { isDaemon = true }
            continuation.invokeOnCancellation {
                connection.disconnect()
                worker.interrupt()
            }
            worker.start()
        }

    private fun connection(provider: CustomProvider, url: String, apiKey: String): HttpURLConnection =
        (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 45_000
            if (provider.protocol == ProviderProtocol.ANTHROPIC) {
                setRequestProperty("x-api-key", apiKey)
                setRequestProperty("anthropic-version", "2023-06-01")
            } else setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Accept", "application/json")
        }

    private fun payload(
        provider: CustomProvider,
        messages: List<ChatMessage>,
        thinking: Boolean,
        search: Boolean,
        userName: String,
        language: ReplyLanguage,
        persona: String,
        official: Boolean,
        useDeepSeek: Boolean
    ): String {
        require(provider.model.isNotBlank()) { "请先选择模型" }
        if (search && !official) throw IOException("当前自定义模式尚未实现此供应商的联网搜索")
        if (thinking && provider.protocol != ProviderProtocol.DEEPSEEK) {
            throw IOException("当前自定义模式尚未实现此供应商的思考开关")
        }
        if (!official && messages.any { !it.displayOnly && it.attachments.isNotEmpty() }) {
            throw IOException("当前自定义模式尚未实现此供应商的附件传输")
        }
        val root = JsonParser.parseString(DeepSeekProtocol.payloadFor(
            messages, thinking, official && search, userName, language, persona, useDeepSeek
        )).asJsonObject
        root.addProperty("model", provider.model)
        val history = root.getAsJsonArray("messages")
        if (official) return root.toString()
        // Uploaded file IDs and server tool state belong to the original DeepSeek account.
        root.getAsJsonArray("messages").forEach { entry ->
            entry.asJsonObject.remove("server_tool_calls")
            entry.asJsonObject.remove("reasoning_content")
        }
        if (provider.protocol != ProviderProtocol.DEEPSEEK) {
            root.remove("thinking")
            root.remove("reasoning_effort")
        }
        if (provider.protocol == ProviderProtocol.ANTHROPIC) {
            val system = mutableListOf<String>()
            val chat = JsonArray()
            root.getAsJsonArray("messages").forEach { entry ->
                val message = entry.asJsonObject
                if (message.string("role") == "system") system.add(message.string("content").orEmpty())
                else chat.add(message)
            }
            root.add("messages", chat)
            if (system.isNotEmpty()) root.addProperty("system", system.joinToString("\n\n"))
            root.addProperty("max_tokens", 4096)
        }
        return root.toString()
    }

    private fun readAnthropic(lines: Sequence<String>, emit: (DeepSeekEvent) -> Boolean) {
        val data = mutableListOf<String>()
        var reason = "stop"
        fun frame(): Boolean {
            if (data.isEmpty()) return true
            val encoded = data.joinToString("\n")
            if (encoded == "[DONE]") return false
            val root = JsonParser.parseString(encoded).asJsonObject
            data.clear()
            when (root.string("type")) {
                "error" -> throw IOException("服务返回错误")
                "content_block_start" -> {
                    val block = root.getAsJsonObject("content_block")
                    if (block?.string("type") == "text") {
                        val text = block.string("text").orEmpty()
                        if (text.isNotEmpty() && !emit(DeepSeekEvent.Content(text))) return false
                    }
                }
                "content_block_delta" -> {
                    val delta = root.getAsJsonObject("delta") ?: return true
                    val event = when (delta.string("type")) {
                        "text_delta" -> delta.string("text")?.let { DeepSeekEvent.Content(it) }
                        "thinking_delta" -> delta.string("thinking")?.let { DeepSeekEvent.Reasoning(it) }
                        else -> null
                    }
                    if (event != null && !emit(event)) return false
                }
                "message_delta" -> reason = root.getAsJsonObject("delta")?.string("stop_reason") ?: reason
                "message_stop" -> {
                    emit(DeepSeekEvent.Finish(reason, null, null))
                    return false
                }
            }
            return true
        }
        for (line in lines) {
            if (line.isEmpty()) {
                if (!frame()) return
            } else if (line.startsWith("data:")) data.add(line.substring(5).removePrefix(" "))
        }
        if (data.isNotEmpty()) {
            if (data.joinToString("\n") == "[DONE]") return
            if (!frame()) return
        }
        throw IOException("回复中断，请重试。")
    }

    private fun safeError(error: Exception): IOException =
        if (error is DeepSeekHttpError) error else IOException("供应商请求失败，请检查网络或协议配置")

    private fun JsonObject.string(name: String): String? = get(name)
        ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
}
