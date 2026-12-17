package com.xiyue.aichatpractice

import com.google.gson.*
import kotlinx.coroutines.*
import java.io.*
import java.net.*
import java.util.UUID

internal object VideoRequest {
    private val action = Regex("""^(?:(?:请|再|麻烦|给我|帮我|为我|替我|直接|我想|我想要|你|来个)\s*){0,6}(?:做|制作|生成|创作|拍|来|输出|出)(?:出|一)?[^。！？?]{0,120}?(?:视频|短片|影片)|^(?:please )?(?:make|generate|create) .{0,80}video\b""",RegexOption.IGNORE_CASE)
    private val exclude = Regex("""不要|别再|别帮|取消|不用|先不|不需要|如何|怎么|为什么|意思|教程|费用|收费|多少钱|规则|能力|能不能|提示词|脚本|文案|分镜|大纲|封面|海报|剪辑|[吗么？?]|\b(?:script|prompt|tutorial|poster|cover)\b""",RegexOption.IGNORE_CASE)
    fun matches(text:String) = action.containsMatchIn(text.trim()) && !exclude.containsMatchIn(text)
}

internal class VideoClientFailure(message:String):IOException(message)
internal object VideoClient {
    private fun fail(s:String):Nothing = throw VideoClientFailure(s)
    private fun JsonObject.str(k:String) = get(k)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
    private suspend fun call(url:String, key:String?, post:ByteArray?=null, type:String="", file:File?=null, asyncDashscope:Boolean=false):JsonObject = withContext(Dispatchers.IO) {
        val uri = URI(url)
        require(uri.scheme == "https" && uri.host != null && uri.rawUserInfo == null && uri.fragment == null)
        val c=uri.toURL().openConnection() as HttpURLConnection
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { Dispatchers.IO.dispatch(cont.context, Runnable { runCatching { c.disconnect() } }) }
            cont.resumeWith(runCatching {
                try {
                    cont.context.ensureActive()
                    c.instanceFollowRedirects=false
                    c.useCaches=false
                    c.connectTimeout=15000
                    c.readTimeout=45000
                    c.setRequestProperty("Accept-Encoding", "identity")
                    if(key!=null) c.setRequestProperty("Authorization", "Bearer $key")
                    if(asyncDashscope) c.setRequestProperty("X-DashScope-Async", "enable")
                    if(post!=null) {
                        c.requestMethod="POST"
                        c.doOutput=true
                        c.setFixedLengthStreamingMode(post.size)
                        c.setRequestProperty("Content-Type",type)
                        c.outputStream.use { it.write(post) }
                    }
                    val code=c.responseCode
                    if(code !in 200..299 || file!=null && code!=200) fail(when(code){
                        401,403 -> "视频服务未授权，请检查密钥和模型权限"
                        404,405,410 -> "该接口或模型不支持此视频任务，请检查视频供应商"
                        429 -> "视频服务限流或额度不足"
                        else -> "视频请求失败（HTTP $code）"
                    })
                    val max=if(file==null) 524288L else 128L*1024*1024
                    val size=c.contentLengthLong
                    if(size>max) fail("视频服务返回数据过大")
                    val bytes=ByteArrayOutputStream()
                    var total=0L
                    c.inputStream.use { source ->
                        (file?.outputStream() ?: bytes).use { sink ->
                            val buf=ByteArray(32768)
                            while(true){
                                cont.context.ensureActive()
                                val n=source.read(buf)
                                if(n<0) break
                                total+=n
                                if(total>max) fail("视频服务返回数据过大")
                                sink.write(buf,0,n)
                            }
                        }
                    }
                    if(size>=0 && size!=total) fail("视频响应不完整")
                    if(file==null) JsonParser.parseString(bytes.toString("UTF-8")).asJsonObject else {
                        RandomAccessFile(file,"r").use { f ->
                            val tags=mutableSetOf<Int>()
                            var boxes=0
                            while(f.filePointer<f.length()) {
                                val start=f.filePointer
                                require(++boxes<=4096)
                                var n=f.readInt().toLong() and 0xffffffffL
                                val tag=f.readInt()
                                if(n==1L) n=f.readLong() else if(n==0L) n=f.length()-start
                                require(n>=f.filePointer-start && n<=f.length()-start)
                                if(n>=16) tags.add(tag)
                                f.seek(start+n)
                            }
                            if(!tags.containsAll(listOf(0x66747970,0x6d6f6f76,0x6d646174))) fail("下载内容不是有效 MP4")
                        }
                        JsonObject()
                    }
                } finally { c.disconnect() }
            })
        }
    }

    internal fun supportsWanModel(model: String) = model in setOf("wan2.7-t2v", "wan2.7-t2v-2026-06-12")

    suspend fun generate(base:String, model:String, apiKey:String, ark:Boolean, prompt:String, destination:File, onStatus:(String)->Unit, dashscope:Boolean=false) {
        val boundary="Tide-${UUID.randomUUID()}"
        val endpoint=base.trimEnd('/')+when { dashscope -> "/services/aigc/video-generation/video-synthesis"; ark -> "/contents/generations/tasks"; else -> "/videos" }
        val type=if(ark || dashscope) "application/json" else "multipart/form-data; boundary=$boundary"
        val payload=when {
            dashscope -> Gson().toJson(mapOf(
                "model" to model,
                "input" to mapOf("prompt" to prompt),
                "parameters" to mapOf("duration" to 5,"resolution" to "720P","ratio" to "16:9","prompt_extend" to true,"watermark" to true)
            ))
            ark -> Gson().toJson(mapOf("model" to model,"content" to listOf(mapOf("type" to "text","text" to prompt))))
            else -> buildString {
                for((name,value) in listOf("model" to model,"prompt" to prompt)) append("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")
                append("--$boundary--\r\n")
            }
        }
        try {
            if (dashscope) {
                if (!VideoProvider.validRoot(base, ark, true) || !supportsWanModel(model)) fail("请检查百炼北京业务空间和万相 2.7 文生视频模型")
                if (prompt.length > 5000) fail("万相提示词不能超过 5000 字符，未提交")
            }
            require(URI(base).query==null && apiKey.isNotBlank() && model.isNotBlank() && prompt.length in 1..16000)
            withTimeoutOrNull(900000L) {
                onStatus("正在提交视频任务…")
                var task=call(endpoint,apiKey,payload.toByteArray(),type, asyncDashscope=dashscope)
                val id=(if(dashscope) task.getAsJsonObject("output")?.str("task_id") else task.str("id"))?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,200}")) } ?: fail("未获得视频任务编号，请核对视频接口和订单")
                val path=if(dashscope) base.trimEnd('/')+"/tasks/$id" else "$endpoint/$id"
                var first=true
                while(true) {
                    val reportedId=if(dashscope) task.getAsJsonObject("output")?.str("task_id") else task.str("id")
                    if(reportedId!=null && reportedId!=id) fail("视频任务编号不一致")
                    val status=if(dashscope) task.getAsJsonObject("output")?.str("task_status") else task.str("status")
                    when(status?.lowercase()) {
                        "succeeded","completed" -> break
                        "queued","running","in_progress","pending" -> onStatus(if(status.equals("PENDING",true)||status=="queued") "视频排队中…" else "视频生成中…")
                        null -> if(!first) fail("缺少视频任务状态")
                        else -> fail("视频任务失败、已取消或状态不兼容，请核对供应商记录")
                    }
                    if(dashscope || !first) delay(if(dashscope) 15000 else 8000)
                    first=false
                    task=call(path,apiKey)
                }
                onStatus("正在下载视频…")
                val download=when {
                    dashscope -> task.getAsJsonObject("output")?.str("video_url") ?: fail("万相任务已完成但没有视频地址")
                    ark -> task.getAsJsonObject("content")?.str("video_url") ?: fail("缺少视频地址")
                    else -> "$path/content"
                }
                call(download,if(dashscope||ark) null else apiKey,file=destination)
                true
            } ?: fail("视频任务超时，请核对云端记录")
        } catch(e:CancellationException){ throw e }
        catch(e:VideoClientFailure){ throw e }
        catch(_:Exception){ fail("视频请求或下载失败，请检查网络、接口协议和云端记录") }
    }
}
