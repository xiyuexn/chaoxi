package com.xiyue.aichatpractice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal class DeepSeekHttpError(val status: Int) : IOException()

internal object DeepSeekClient {
    private const val ENDPOINT = "https://api.deepseek.com/chat/completions"

    fun stream(
        apiKey: String,
        messages: List<ChatMessage>,
        thinking: Boolean,
        search: Boolean,
        userName: String = "",
        language: ReplyLanguage = ReplyLanguage.CHINESE,
        persona: String = "",
        useDeepSeek: Boolean = true
    ): Flow<DeepSeekEvent> = callbackFlow {
        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "text/event-stream")
        }
        val worker = Thread({
            try {
                val body = DeepSeekProtocol.payloadFor(messages, thinking, search, userName, language, persona, useDeepSeek).toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
                val status = connection.responseCode
                if (status != 200) throw DeepSeekHttpError(status)
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    DeepSeekProtocol.readStream(generateSequence { reader.readLine() }) { event ->
                        trySendBlocking(event).isSuccess
                    }
                }
                close()
            } catch (error: Exception) {
                close(error)
            } finally {
                connection.disconnect()
            }
        }, "deepseek-stream").apply { isDaemon = true }
        worker.start()
        awaitClose {
            worker.interrupt()
            connection.disconnect()
        }
    }.flowOn(Dispatchers.IO)
}

internal sealed interface DeepSeekEvent {
    data class Reasoning(val text: String) : DeepSeekEvent
    data class Content(val text: String) : DeepSeekEvent
    data object StepReasoningDone : DeepSeekEvent
    data class SearchStatus(val text: String) : DeepSeekEvent
    data class Finish(val reason: String, val toolCallsJson: String?, val annotationsJson: String?) : DeepSeekEvent
}
