package com.xiyue.aichatpractice

import android.content.Context
import android.util.AtomicFile
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

internal class ConversationBackupStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "conversation_backups_v1.json"))

    fun loadFingerprints(): Set<String> {
        val json = try {
            file.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (error: FileNotFoundException) {
            if (file.baseFile.exists()) throw error
            return emptySet()
        }
        val fingerprints = JsonParser.parseString(json).asJsonObject.getAsJsonArray("fingerprints") ?: return emptySet()
        return fingerprints.map { it.asString }.toSet()
    }

    fun saveFingerprints(fingerprints: Set<String>) {
        val json = JsonObject().apply {
            add("fingerprints", JsonArray().apply { fingerprints.forEach(::add) })
        }.toString().toByteArray(Charsets.UTF_8)
        val output = file.startWrite()
        try {
            output.write(json)
            output.fd.sync()
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
    }
}
