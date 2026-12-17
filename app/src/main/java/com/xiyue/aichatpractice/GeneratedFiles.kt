package com.xiyue.aichatpractice

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

internal fun videoRoute(config: CustomConfiguration): VideoProvider? {
    val route = if (config.videoEnabled) config.selectedVideo ?: return null else {
        val p = config.selected?.takeIf { config.preferProvider && it.protocol == ProviderProtocol.OPENAI } ?: return null
        val base = runCatching { providerBaseUrl(p.protocol, p.baseUrl) }.getOrNull() ?: return null
        VideoProvider(p.id, p.name, base.endsWith("/api/v3"), base, p.apiKey, p.model)
    }
    if (!VideoProvider.validRoot(route.baseUrl, route.ark, route.dashscope) || route.apiKey.isBlank() || route.model.isBlank()) return null
    if (!route.dashscope && java.net.URI(route.baseUrl).host.lowercase().trimEnd('.') in setOf("api.openai.com", "api.deepseek.com")) return null
    return route
}

private val types = mapOf("mp4" to "video/mp4", "pdf" to "application/pdf",
    "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation")
internal fun newOutput(context: Context, format: String): File {
    require(format in types)
    return File(context.filesDir, "generated-${UUID.randomUUID()}.$format")
}
private fun resolveOutput(context: Context, ref: String): File {
    require(ref.substringAfterLast('.') in types && ref.substringBeforeLast('.') == "generated-${UUID.fromString(ref.substringBeforeLast('.').removePrefix("generated-"))}")
    return File(context.filesDir.canonicalFile, ref).also { require(it.canonicalFile == it && it.isFile) }
}

@Composable
internal fun rememberFileSaver(): (String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val ref = pending
        pending = null
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && ref != null && uri?.scheme == "content") scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching {
                resolveOutput(context, ref).inputStream().use { source ->
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { sink ->
                        source.copyTo(sink)
                        sink.flush()
                    }
                }
            }.isSuccess }
            Toast.makeText(context, if (ok) "文件已保存" else "写入保存位置失败；生成文件仍保留，请重新选择位置。", Toast.LENGTH_LONG).show()
        }
    }
    return save@{ ref ->
        if (pending != null) return@save
        val file = try {
            resolveOutput(context,ref)
        } catch (_: Exception) {
            Toast.makeText(context,"生成文件已不存在或不可读取，请重新生成。",Toast.LENGTH_LONG).show()
            return@save
        }
        pending = ref
        try {
            picker.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = types.getValue(file.extension)
                putExtra(Intent.EXTRA_TITLE,"潮汐-${file.name.takeLast(13)}")
            })
        } catch (_: Exception) {
            pending = null
            Toast.makeText(context,"无法启动系统保存窗口；文件仍保留，请稍后重试。",Toast.LENGTH_LONG).show()
        }
    }
}
