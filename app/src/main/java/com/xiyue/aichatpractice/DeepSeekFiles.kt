package com.xiyue.aichatpractice

import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

internal data class UploadedAttachment(val fileId: String, val filename: String)

internal object DeepSeekFiles {
    private const val ENDPOINT = "https://api.deepseek.com/files"

    private val defaultConnectionFactory: (URL) -> HttpURLConnection = { url -> url.openConnection() as HttpURLConnection }
    private var connectionFactory: (URL) -> HttpURLConnection = defaultConnectionFactory

    internal fun installConnectionFactoryForSmoke(factory: (URL) -> HttpURLConnection) { connectionFactory = factory }
    internal fun restoreConnectionFactoryForSmoke() { connectionFactory = defaultConnectionFactory }

    fun upload(apiKey: String, file: File, purpose: String, originalName: String = file.name): UploadedAttachment {
        require(purpose in setOf("user_data", "text_recognition", "rich_layout_recognition"))
        val boundary = "DSH-${UUID.randomUUID()}"
        val connection = connectionFactory(URL(ENDPOINT)).apply {
            instanceFollowRedirects = false
            setChunkedStreamingMode(64 * 1024)
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { output ->
                fun write(text: String) = output.write(text.toByteArray(Charsets.UTF_8))
                write("--$boundary\r\nContent-Disposition: form-data; name=\"purpose\"\r\n\r\n$purpose\r\n")
                write("--$boundary\r\nContent-Disposition: form-data; name=\"expires_after[anchor]\"\r\n\r\ncreated_at\r\n")
                write("--$boundary\r\nContent-Disposition: form-data; name=\"expires_after[seconds]\"\r\n\r\n2592000\r\n")
                val safeName = originalName.replace('\\', '_').replace('/', '_').replace('"', '_').replace('\r', '_').replace('\n', '_')
                write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$safeName\"\r\nContent-Type: application/octet-stream\r\n\r\n")
                FileInputStream(file).use { it.copyTo(output) }
                write("\r\n--$boundary--\r\n")
            }
            val status = connection.responseCode
            if (status !in 200..299) throw DeepSeekHttpError(status)
            val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = com.google.gson.JsonParser.parseString(response).asJsonObject
            val id = json.get("id")?.asString?.takeIf { it.isNotBlank() } ?: throw IOException("文件上传响应缺少 file_id")
            return UploadedAttachment(id, originalName)
        } finally {
            connection.disconnect()
        }
    }
}
