package com.xiyue.aichatpractice

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Instant
import java.util.zip.ZipInputStream

internal object DeepSeekArchiveImporter {
    fun parseArchive(bytes: ByteArray): Pair<List<Conversation>, String> {
        if (bytes.isEmpty() || bytes.size > MAX_ARCHIVE_BYTES) throw IOException("导入文件为空或超出 64 MiB 限制。")
        val entries = linkedMapOf<String, ByteArray>()
        var totalBytes = 0L
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val name = entry.name
                    if (name.startsWith("/") || name.contains("..") || name.contains('\\') || name.length > 512) {
                        throw IOException("导入包包含无效路径。")
                    }
                    if (entries.size >= MAX_ENTRIES) throw IOException("导入包文件数量过多。")
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        totalBytes += read
                        if (totalBytes > MAX_UNCOMPRESSED_BYTES) throw IOException("解压后的导入文件超出 64 MiB 限制。")
                        output.write(buffer, 0, read)
                    }
                    if (entries.put(name, output.toByteArray()) != null) throw IOException("导入包中有重复文件。")
                    zip.closeEntry()
                }
            }
        } catch (error: IOException) {
            throw error
        } catch (_: Exception) {
            throw IOException("无法读取 DeepSeek 导出 ZIP 文件。")
        }
        val manifest = json(entries["manifest.json"], "导出清单")
        if (manifest.get("export_format_version")?.asInt != SUPPORTED_VERSION) {
            throw IOException("当前仅支持 DeepSeek 官方格式 v3 导出包。")
        }
        val index = try { JsonParser.parseString(requiredText(entries, "chat_session_index.json")).asJsonArray } catch (_: Exception) {
            throw IOException("导出包缺少有效的会话索引。")
        }
        val ids = mutableSetOf<String>()
        val conversations = mutableListOf<Conversation>()
        for (entry in index) {
            val sessionIndex = entry.asJsonObject
            val id = sessionIndex.get("id")?.asString?.takeIf { it.isNotBlank() }
                ?: throw IOException("会话 ID 无效。")
            if (!ids.add(id) || id.contains('/') || id.contains('\\') || id.contains("..")) {
                throw IOException("会话索引包含重复或无效 ID。")
            }
            val session = json(entries["chat_sessions/$id.json"], "会话数据")
            val currentId = session.get("current_message_id")?.asLong
            val messageArray = session.getAsJsonArray("messages") ?: throw IOException("会话缺少消息列表。")
            val byId = messageArray.mapNotNull { node ->
                val message = node.asJsonObject
                val messageId = message.get("id")?.asLong ?: return@mapNotNull null
                messageId to message
            }.toMap()
            val path = mutableListOf<JsonObject>()
            val visited = mutableSetOf<Long>()
            var current = currentId
            while (current != null) {
                if (!visited.add(current)) throw IOException("会话消息链存在循环。")
                val message = byId[current] ?: throw IOException("会话消息链不完整。")
                path.add(message)
                current = message.get("parent_id")?.takeUnless { it.isJsonNull }?.asLong
            }
            path.reverse()
            val chat = path.mapNotNull { message ->
                val role = message.get("role")?.asString?.uppercase() ?: return@mapNotNull null
                if (role != "USER" && role != "ASSISTANT") return@mapNotNull null
                val fragments = message.getAsJsonArray("fragments") ?: return@mapNotNull null
                fun textOf(type: String): String = fragments.mapNotNull { fragmentNode ->
                    val fragment = fragmentNode.asJsonObject
                    if (fragment.get("type")?.asString?.uppercase() != type) null
                    else fragment.get("content")?.takeIf { it.isJsonPrimitive }?.asString
                }.joinToString("\n\n").trim()
                val text = textOf(if (role == "USER") "REQUEST" else "RESPONSE")
                val reasoning = if (role == "ASSISTANT") textOf("THINK") else ""
                if (text.isBlank() && reasoning.isBlank()) null
                else ChatMessage(text, fromUser = role == "USER", reasoning = reasoning)
            }
            if (chat.isEmpty()) continue
            val updatedAt = sequenceOf(session.get("updated_at"), sessionIndex.get("updated_at"))
                .filterNotNull().mapNotNull { runCatching { Instant.parse(it.asString).toEpochMilli() }.getOrNull() }
                .firstOrNull() ?: 0L
            conversations += Conversation(id, chat, updatedAt, ConversationOptions(), providerId = IMPORT_PROVIDER_ID)
        }
        if (conversations.isEmpty()) throw IOException("没有找到可导入的用户与助手对话。")
        val fingerprint = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        return conversations to fingerprint
    }

    private fun json(bytes: ByteArray?, label: String): JsonObject {
        if (bytes == null) throw IOException("导出包缺少$label。")
        return try { JsonParser.parseString(bytes.toString(Charsets.UTF_8)).asJsonObject } catch (_: Exception) {
            throw IOException("DeepSeek ${label}格式无效。")
        }
    }

    private fun requiredText(entries: Map<String, ByteArray>, name: String): String =
        entries[name]?.toString(Charsets.UTF_8) ?: throw IOException("导出包缺少会话索引。")

    const val IMPORT_PROVIDER_ID = "deepseek-import-v3"
    private const val SUPPORTED_VERSION = 3
    private const val MAX_ARCHIVE_BYTES = 64 * 1024 * 1024
    private const val MAX_UNCOMPRESSED_BYTES = 64L * 1024 * 1024
    private const val MAX_ENTRIES = 4096
}
