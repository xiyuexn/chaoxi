package com.xiyue.aichatpractice

import android.content.Context
import android.util.AtomicFile
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal data class ChatMessage @JvmOverloads constructor(
    val text: String,
    val fromUser: Boolean,
    val reasoning: String = "",
    val reasoningTail: String? = null,
    val reasoningCheckpoint: Int = 0,
    val serverToolCalls: String? = null,
    val annotations: String? = null,
    val displayOnly: Boolean = false,
    val searchStatus: String = "",
    val attachments: List<UploadedAttachment> = emptyList(),
    val generatedImagePath: String? = null,
    val generatedFile: String? = null
)
internal data class ConversationOptions(val thinking: Boolean = true, val search: Boolean = false)

internal data class Conversation @JvmOverloads constructor(
    val id: String,
    val messages: List<ChatMessage>,
    val updatedAt: Long,
    val options: ConversationOptions = ConversationOptions(),
    val providerId: String? = null,
    val simulated: Boolean = false,
    val useDeepSeek: Boolean? = null,
    val customTitle: String? = null
) {
    val isDeepSeekMode: Boolean
        get() = useDeepSeek ?: (!simulated && (providerId == null || providerId == DeepSeekArchiveImporter.IMPORT_PROVIDER_ID))

    val title: String get() = customTitle?.takeIf { it.isNotBlank() }
        ?: messages.firstOrNull { it.fromUser }?.text?.lineSequence()?.firstOrNull()?.ifBlank { null } ?: "对话"

    fun matches(query: String): Boolean {
        val keyword = query.trim()
        return keyword.isEmpty() || messages.any { it.text.contains(keyword, ignoreCase = true) }
    }
}

internal data class ConversationHistory @JvmOverloads constructor(
    val conversations: List<Conversation>,
    val selectedId: String?,
    val draftOptions: ConversationOptions = ConversationOptions()
) {
    val currentOptions: ConversationOptions
        get() = conversations.firstOrNull { it.id == selectedId }?.options ?: draftOptions

    fun withCurrentOptions(options: ConversationOptions): ConversationHistory = if (selectedId == null) {
        copy(draftOptions = options)
    } else {
        copy(conversations = conversations.map { if (it.id == selectedId) it.copy(options = options) else it })
    }

    fun selectConversation(id: String?): ConversationHistory = copy(selectedId = id, draftOptions = ConversationOptions())

    fun withMessages(
        id: String,
        messages: List<ChatMessage>,
        now: Long = System.currentTimeMillis(),
        providerId: String? = null,
        simulated: Boolean = false,
        useDeepSeek: Boolean? = null
    ): ConversationHistory {
        val saved = messages.filterNot { it.displayOnly && it.text.isNotBlank() || it.text.isBlank() && it.attachments.isEmpty() }
        val existing = conversations.firstOrNull { it.id == id }
        val options = existing?.options ?: if (selectedId == null) draftOptions else ConversationOptions()
        val fixedMode = existing?.useDeepSeek ?: useDeepSeek
        return copy(conversations = listOf(Conversation(id, saved, now, options,
            providerId ?: existing?.providerId, simulated || existing?.simulated == true,
            fixedMode, existing?.customTitle)) + conversations.filterNot { it.id == id },
            selectedId = id, draftOptions = ConversationOptions())
    }

    fun withConversationTitle(id: String, title: String): ConversationHistory = copy(
        conversations = conversations.map { conversation ->
            if (conversation.id == id) conversation.copy(customTitle = title.trim()) else conversation
        }
    )

    fun withConversationMode(id: String, useDeepSeek: Boolean): ConversationHistory = copy(
        conversations = conversations.map { conversation ->
            if (conversation.id == id && conversation.useDeepSeek == null) conversation.copy(useDeepSeek = useDeepSeek)
            else conversation
        }
    )

    fun customConversations(): List<Conversation> = conversations.filter { conversation ->
        conversation.useDeepSeek?.not() ?: (!conversation.simulated && conversation.providerId != null)
    }

    fun withImportedConversations(imported: List<Conversation>): ConversationHistory {
        val known = conversations.associateBy { it.id }.toMutableMap()
        val unique = mutableListOf<Conversation>()
        for (incoming in imported) {
            val existing = known[incoming.id]
            when {
                existing == null -> {
                    known[incoming.id] = incoming
                    unique += incoming
                }
                existing.messages == incoming.messages -> Unit
                else -> {
                    val copy = incoming.copy(id = java.util.UUID.randomUUID().toString())
                    known[copy.id] = copy
                    unique += copy
                }
            }
        }
        return copy(conversations = unique + conversations)
    }

    fun withoutConversations(ids: Set<String>): ConversationHistory = copy(
        conversations = conversations.filterNot { it.id in ids },
        selectedId = selectedId?.takeUnless { it in ids }
    )
}

internal enum class ConversationPeriod(val label: String) {
    TODAY("今天"), YESTERDAY("昨天"), LAST_SEVEN_DAYS("7 天内"), OLDER("更早");

    companion object {
        fun of(updatedAt: Long, today: LocalDate, zone: ZoneId): ConversationPeriod {
            val date = Instant.ofEpochMilli(updatedAt).atZone(zone).toLocalDate()
            return when (ChronoUnit.DAYS.between(date, today)) {
                in Long.MIN_VALUE..0L -> TODAY
                1L -> YESTERDAY
                in 2L..6L -> LAST_SEVEN_DAYS
                else -> OLDER
            }
        }
    }
}

internal object ChatHistory {
    private fun file(context: Context) = AtomicFile(File(context.filesDir, "conversations.json"))

    fun load(context: Context): ConversationHistory {
        val storage = file(context)
        val now = System.currentTimeMillis()
        val current = read(storage)
        if (current != null) {
            val root = JsonParser.parseString(current).asJsonObject
            val history = decode(current, fallbackUpdatedAt = now)
            val entries = root.getAsJsonArray("conversations")
            val missingTime = entries.filter { it.asJsonObject.activityTime() == null }
            if (missingTime.isNotEmpty()) {
                missingTime.forEach { it.asJsonObject.addProperty("updatedAt", now) }
                // Keep the stored interrupted-reply state intact when adding dates.
                try { write(storage, root.toString()) } catch (_: IOException) { /* Retry on the next successful save. */ }
            }
            return history
        }
        val legacy = read(AtomicFile(File(context.filesDir, "chat-history.json")))
        if (legacy == null) return ConversationHistory(emptyList(), null)
        val history = decode(legacy, legacy = true, fallbackUpdatedAt = now)
        try { save(context, history, generating = false) } catch (_: IOException) { /* Leave the legacy archive readable. */ }
        return history
    }

    private fun JsonObject.activityTime(): Long? = get("updatedAt")?.takeUnless { it.isJsonNull }
        ?.let { runCatching { it.asLong }.getOrNull() }?.takeIf { it > 0 }

    private fun read(file: AtomicFile): String? = try {
        file.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (error: FileNotFoundException) {
        if (file.baseFile.exists()) throw error
        null
    }

    fun save(context: Context, history: ConversationHistory, generating: Boolean) {
        write(file(context), encode(history, generating))
    }

    private fun write(storage: AtomicFile, json: String) {
        val output = storage.startWrite()
        try {
            output.write(json.toByteArray(Charsets.UTF_8))
            storage.finishWrite(output)
        } catch (error: Exception) {
            storage.failWrite(output)
            throw error
        }
    }

    @JvmStatic internal fun decode(json: String, legacy: Boolean = false, fallbackUpdatedAt: Long = System.currentTimeMillis()): ConversationHistory {
        val root = JsonParser.parseString(json).asJsonObject
        val interrupted = root.getAsJsonPrimitive("generating").asBoolean
        val notice = ChatMessage("上次回复已中断", fromUser = false)
        if (legacy) {
            val messages = readMessages(root) + if (interrupted) listOf(notice) else emptyList()
            return if (messages.isEmpty()) ConversationHistory(emptyList(), null)
            else ConversationHistory(listOf(Conversation("legacy", messages, fallbackUpdatedAt)), "legacy")
        }
        val selected = root.get("selectedId")?.takeUnless { it.isJsonNull }?.asString
        val conversations = root.getAsJsonArray("conversations").map { entry ->
            val item = entry.asJsonObject
            val id = item.getAsJsonPrimitive("id").asString
            val messages = readMessages(item)
            val legacySimulation = item.get("simulated")?.asBoolean ?: messages.any { !it.fromUser && it.text.contains("模拟助手") }
            Conversation(id, if (interrupted && selected == id) messages + notice else messages,
                item.activityTime() ?: fallbackUpdatedAt, item.readOptions(), item.get("providerId")?.takeUnless { it.isJsonNull }?.asString,
                legacySimulation, item.get("useDeepSeek")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean,
                item.get("customTitle")?.takeUnless { it.isJsonNull }?.asString)
        }
        require(conversations.map { it.id }.toSet().size == conversations.size)
        require(selected == null || conversations.any { it.id == selected })
        require(!interrupted || selected != null)
        return ConversationHistory(conversations, selected, root.readOptions())
    }

    private fun JsonObject.readOptions(): ConversationOptions = ConversationOptions(
        thinking = get("thinkingEnabled")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean ?: true,
        search = get("searchEnabled")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean ?: false
    )

    private fun JsonObject.writeOptions(options: ConversationOptions) {
        addProperty("thinkingEnabled", options.thinking)
        addProperty("searchEnabled", options.search)
    }

    private fun readMessages(item: JsonObject): List<ChatMessage> = item.getAsJsonArray("messages").mapNotNull { entry ->
        val message = entry.asJsonObject
        val text = message.getAsJsonPrimitive("text").asString
        val reasoning = message.get("reasoning")?.asString.orEmpty()
        if (text.isBlank() && reasoning.isBlank() && (message.getAsJsonArray("attachments")?.isEmpty ?: true) && (message.get("generatedImagePath")?.isJsonNull ?: true)) null else ChatMessage(
            text, message.getAsJsonPrimitive("fromUser").asBoolean, reasoning,
            message.get("reasoningTail")?.asString,
            message.get("reasoningCheckpoint")?.asInt ?: 0,
            message.get("serverToolCalls")?.asString,
            message.get("annotations")?.asString,
            message.get("displayOnly")?.asBoolean ?: false,
            message.get("searchStatus")?.asString.orEmpty(),
            message.getAsJsonArray("attachments")?.map { item ->
                val attachment = item.asJsonObject
                UploadedAttachment(attachment.get("fileId").asString, attachment.get("filename").asString)
            }.orEmpty(),
            message.get("generatedImagePath")?.takeUnless { it.isJsonNull }?.asString,
            message.get("generatedFile")?.takeUnless { it.isJsonNull }?.asString
        )
    }

    fun encodeBackup(history: ConversationHistory, customOnly: Boolean): String {
        val conversations = if (customOnly) history.customConversations() else history.conversations
        val scrubbed = conversations.map { conversation ->
            conversation.copy(messages = conversation.messages.map { it.copy(generatedImagePath = null, generatedFile = null) })
        }
        return encode(ConversationHistory(scrubbed, selectedId = null), generating = false)
    }

    @JvmStatic internal fun encode(history: ConversationHistory, generating: Boolean): String {
        val conversations = JsonArray()
        for (conversation in history.conversations) {
            val messages = JsonArray()
            for (message in conversation.messages) {
                messages.add(JsonObject().apply {
                    addProperty("text", message.text)
                    addProperty("fromUser", message.fromUser)
                    if (message.reasoning.isNotEmpty()) addProperty("reasoning", message.reasoning)
                    message.reasoningTail?.let { addProperty("reasoningTail", it) }
                    if (message.reasoningCheckpoint > 0) addProperty("reasoningCheckpoint", message.reasoningCheckpoint)
                    message.serverToolCalls?.let { addProperty("serverToolCalls", it) }
                    message.annotations?.let { addProperty("annotations", it) }
                    if (message.displayOnly) addProperty("displayOnly", true)
                    if (message.searchStatus.isNotEmpty()) addProperty("searchStatus", message.searchStatus)
                    if (message.attachments.isNotEmpty()) add("attachments", JsonArray().apply {
                        message.attachments.forEach { attachment -> add(JsonObject().apply {
                            addProperty("fileId", attachment.fileId)
                            addProperty("filename", attachment.filename)
                        }) }
                    })
                    message.generatedImagePath?.let { addProperty("generatedImagePath", it) }
                    message.generatedFile?.let { addProperty("generatedFile", it) }
                })
            }
            conversations.add(JsonObject().apply {
                addProperty("id", conversation.id)
                conversation.providerId?.let { addProperty("providerId", it) }
                if (conversation.simulated) addProperty("simulated", true)
                conversation.useDeepSeek?.let { addProperty("useDeepSeek", it) }
                conversation.customTitle?.let { addProperty("customTitle", it) }
                addProperty("updatedAt", conversation.updatedAt)
                writeOptions(conversation.options)
                add("messages", messages)
            })
        }
        return JsonObject().apply {
            addProperty("selectedId", history.selectedId)
            writeOptions(history.draftOptions)
            addProperty("generating", generating)
            add("conversations", conversations)
        }.toString()
    }
}
