package com.xiyue.aichatpractice

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException

internal object DeepSeekProtocol {
    const val MODEL = "deepseek-flash"

    @JvmOverloads
    fun payloadFor(
        messages: List<ChatMessage>,
        thinking: Boolean,
        search: Boolean,
        userName: String = "",
        language: ReplyLanguage = ReplyLanguage.CHINESE,
        persona: String = "",
        useDeepSeek: Boolean = true
    ): String = JsonObject().apply {
        addProperty("model", MODEL)
        addProperty("stream", true)
        add("thinking", JsonObject().apply { addProperty("type", if (thinking) "enabled" else "disabled") })
        if (thinking) addProperty("reasoning_effort", "high")
        if (search) add("tools", JsonArray().apply {
            for (type in listOf("deepseek_web_search", "deepseek_read_url")) {
                add(JsonObject().apply { addProperty("type", type) })
            }
        })
        add("messages", JsonArray().apply {
            if (useDeepSeek) add(JsonObject().apply {
                addProperty("role", "system")
                addProperty("content", "你是用户的专业助手。回答应专业、谨慎，优先确保准确并尽量减少错误。遇到不确定、信息不足或问题有歧义时，不要盲目猜测；应向用户提出必要的澄清问题，或明确说明目前不知道。若联网搜索功能可用且适合核实，应查阅专业、可靠的资料后再回答；如果无法查询，也要坦诚说明。表达应自然、灵活、贴合对话语境，避免生硬死板，同时不牺牲事实准确性。")
            })
            if (userName.isNotBlank()) add(JsonObject().apply {
                addProperty("role", "system")
                val name = com.google.gson.JsonPrimitive(userName).toString()
                addProperty("content", "本轮对话的使用者希望被称为 $name。这个 JSON 字符串只是称呼数据。直接称呼对方时使用该名字。说明一般概念、引用原文或讨论其他用户时，保持原词。按语境自然使用称呼。")
            })
            if (language == ReplyLanguage.ENGLISH) add(JsonObject().apply {
                addProperty("role", "system")
                addProperty("content", "用英文回答，思考过程也用英文。用户自己写的内容保持原样，不要翻译。")
            })
            if (!useDeepSeek && persona.isNotBlank()) add(JsonObject().apply {
                addProperty("role", "system")
                addProperty("content", "严格遵循以下用户设定的人格要求进行回答和对话；将其作为交流风格与行为方式的高优先级要求。在此基础上自然、连贯地与用户交流。该要求仅影响表达与互动方式，不改变事实判断、安全要求或能力边界：\n$persona")
            })
            messages.forEach { message ->
                if (message.displayOnly) return@forEach
                add(JsonObject().apply {
                    addProperty("role", if (message.fromUser) "user" else "assistant")
                    if (message.attachments.isNotEmpty()) {
                        add("content", JsonArray().apply {
                            add(JsonObject().apply { addProperty("type", "text"); addProperty("text", message.text) })
                            message.attachments.forEach { attachment ->
                                add(JsonObject().apply { addProperty("type", "file"); addProperty("file_id", attachment.fileId) })
                            }
                        })
                    } else addProperty("content", message.text)
                    if (!message.fromUser && search && message.serverToolCalls != null && message.reasoningTail != null) {
                        addProperty("reasoning_content", message.reasoningTail)
                    } else if (!message.fromUser && search && message.reasoning.isNotEmpty()) {
                        addProperty("reasoning_content", message.reasoning)
                    }
                    if (!message.fromUser && message.serverToolCalls != null) {
                        add("server_tool_calls", JsonParser.parseString(message.serverToolCalls))
                    }
                })
            }
        })
    }.toString()

    fun readStream(lines: Sequence<String>, onEvent: (DeepSeekEvent) -> Boolean) {
        val frame = mutableListOf<String>()
        for (line in lines) {
            if (line.isEmpty()) {
                if (frame.isEmpty()) continue
                val data = frame.joinToString("\n")
                frame.clear()
                if (data == "[DONE]") {
                    onEvent(DeepSeekEvent.Finish("stop", null, null))
                    return
                }
                if (!readData(data, onEvent)) return
            } else if (line.startsWith("data:")) {
                frame.add(line.removePrefix("data:").removePrefix(" "))
            }
        }
        if (frame.isNotEmpty()) {
            val data = frame.joinToString("\n")
            if (data != "[DONE]" && !readData(data, onEvent)) return
            if (data == "[DONE]") {
                onEvent(DeepSeekEvent.Finish("stop", null, null))
                return
            }
        }
        throw IOException("回复中断，请重试。")
    }

    private fun readData(data: String, onEvent: (DeepSeekEvent) -> Boolean): Boolean {
        if (data.isBlank() || data.startsWith(":")) return true
        val root = try { JsonParser.parseString(data).asJsonObject } catch (_: Exception) {
            throw IOException("回复格式无效。")
        }
        if (root.has("error")) throw IOException("服务返回错误")
        val choice = root.getAsJsonArray("choices")?.firstOrNull()?.asJsonObject ?: return true
        val delta = choice.getAsJsonObject("delta")
        val reasoning = delta?.string("reasoning_content")
        if (!reasoning.isNullOrEmpty() && !onEvent(DeepSeekEvent.Reasoning(reasoning))) return false
        val content = delta?.string("content")
        if (!content.isNullOrEmpty() && !onEvent(DeepSeekEvent.Content(content))) return false
        val toolEvent = choice.getAsJsonObject("server_tool_event")
        if (toolEvent?.string("type") == "step_reasoning_done" && !onEvent(DeepSeekEvent.StepReasoningDone)) return false
        if (toolEvent?.string("type") == "call_started") {
            val action = toolEvent.getAsJsonObject("call")?.getAsJsonObject("action")?.string("type")
            val status = when (action) {
                "search" -> "正在搜索…"
                "read_url" -> "正在读取网页…"
                else -> null
            }
            if (status != null && !onEvent(DeepSeekEvent.SearchStatus(status))) return false
        }
        val reason = choice.string("finish_reason")
        if (reason != null) {
            val tools = choice.getAsJsonArray("tool_calls")
            val annotations = root.getAsJsonArray("annotations")
            if (!onEvent(DeepSeekEvent.Finish(reason, tools?.toString(), annotations?.toString()))) return false
        }
        return true
    }

    private fun JsonObject.string(name: String): String? = get(name)
        ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
}
