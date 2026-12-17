package com.xiyue.aichatpractice

import com.google.gson.JsonParser
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import java.net.URL
import java.util.Base64
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object SeedreamClient {
    private const val ENDPOINT = "https://ark.cn-beijing.volces.com/api/v3/images/generations"
    private const val MODEL = "doubao-seedream-5-0-pro-260628"
    private const val MAX_RESPONSE_BYTES = 24 * 1024 * 1024
    private const val MAX_IMAGE_BYTES = 16 * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 120_000

    suspend fun generate(apiKey: String, prompt: String): ByteArray {
        if (apiKey.isBlank()) throw SeedreamFailure("请先填写 Seedream API Key")
        if (prompt.isBlank()) throw SeedreamFailure("请输入图片描述")

        return suspendCancellableCoroutine { continuation ->
            val connection = AtomicReference<HttpURLConnection?>(null)
            continuation.invokeOnCancellation { connection.getAndSet(null)?.disconnect() }

            thread(name = "seedream-generate", isDaemon = true) {
                var stage = "连接并发送请求"
                try {
                    val requestJson = buildString {
                        append('{')
                        append("\"model\":").append(jsonString(MODEL)).append(',')
                        append("\"prompt\":").append(jsonString(prompt)).append(',')
                        append("\"size\":\"2K\",")
                        append("\"response_format\":\"b64_json\",")
                        append("\"output_format\":\"jpeg\"")
                        append('}')
                    }
                    val request = requestJson.toByteArray(Charsets.UTF_8)
                    val activeConnection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        requestMethod = "POST"
                        connectTimeout = CONNECT_TIMEOUT_MS
                        readTimeout = READ_TIMEOUT_MS
                        doOutput = true
                        setRequestProperty("Authorization", "Bearer $apiKey")
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("Accept", "application/json")
                        setFixedLengthStreamingMode(request.size)
                    }
                    connection.set(activeConnection)
                    if (!continuation.isActive) {
                        connection.getAndSet(null)?.disconnect()
                        return@thread
                    }

                    activeConnection.outputStream.use { it.write(request) }
                    stage = "等待服务响应"
                    val status = activeConnection.responseCode
                    if (status in 300..399) {
                        throw SeedreamFailure("图片生成服务返回了不安全的跳转，请稍后重试")
                    }
                    if (status !in 200..299) throw statusException(status)

                    stage = "接收图片数据"
                    val response = activeConnection.inputStream.use {
                        readBounded(it, MAX_RESPONSE_BYTES)
                    }
                    val root = try {
                        JsonParser.parseString(response.toString(Charsets.UTF_8)).asJsonObject
                    } catch (_: Exception) {
                        throw SeedreamFailure("图片生成服务返回了无法识别的数据")
                    }
                    val encoded = root.getAsJsonArray("data")
                        ?.firstOrNull()
                        ?.asJsonObject
                        ?.get("b64_json")
                        ?.takeUnless { it.isJsonNull }
                        ?.asString
                        ?.takeIf { it.isNotBlank() }
                        ?: throw SeedreamFailure("图片生成服务没有返回图片")
                    if (encoded.length > MAX_IMAGE_BYTES * 4L / 3L + 16L) {
                        throw SeedreamFailure("生成的图片数据过大，无法安全处理")
                    }

                    val image = try {
                        Base64.getDecoder().decode(encoded)
                    } catch (_: IllegalArgumentException) {
                        throw SeedreamFailure("图片生成服务返回了损坏的图片数据")
                    }
                    activeConnection.disconnect()
                    validateJpeg(image)
                    if (continuation.isActive) continuation.resume(image)
                } catch (e: SeedreamFailure) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                } catch (e: IOException) {
                    val reason = when (e) {
                        is UnknownHostException -> "无法解析方舟服务地址"
                        is SocketTimeoutException -> "连接或响应超时"
                        is SSLException -> "无法建立安全连接，请检查手机网络和系统时间"
                        else -> "网络连接中断，请检查手机网络"
                    }
                    if (continuation.isActive) {
                        continuation.resumeWithException(SeedreamFailure("Seedream 生图失败（$stage）：$reason。未自动重试。"))
                    }
                } catch (_: Exception) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(IOException("图片生成失败，请稍后重试"))
                    }
                } finally {
                    connection.getAndSet(null)?.disconnect()
                }
            }
        }
    }

    private fun jsonString(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
        append('"')
    }

    private fun readBounded(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > limit) throw SeedreamFailure("图片生成服务返回的数据过大")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun validateJpeg(bytes: ByteArray) {
        if (bytes.size < 4 ||
            bytes[0] != 0xFF.toByte() ||
            bytes[1] != 0xD8.toByte() ||
            bytes[bytes.lastIndex - 1] != 0xFF.toByte() ||
            bytes[bytes.lastIndex] != 0xD9.toByte()
        ) {
            throw SeedreamFailure("图片生成服务返回的不是有效 JPEG 图片")
        }
        if (bytes.size > MAX_IMAGE_BYTES) {
            throw SeedreamFailure("生成的图片过大，无法安全处理")
        }
    }

    private class SeedreamFailure(message: String) : IOException(message)

    private fun statusException(status: Int): SeedreamFailure = when (status) {
        401, 403 -> SeedreamFailure("Seedream API Key 无效或没有该模型权限")
        408, 504 -> SeedreamFailure("Seedream 服务响应超时。未自动重试。")
        429 -> SeedreamFailure("Seedream 请求过于频繁或额度不足")
        else -> SeedreamFailure("Seedream 生图失败（服务状态码 $status）")
    }
}
