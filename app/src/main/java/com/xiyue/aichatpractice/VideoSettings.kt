package com.xiyue.aichatpractice

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.util.UUID

private fun videoProtocol(provider: VideoProvider) = when {
    provider.dashscope -> "阿里云百炼 · 万相"
    provider.ark -> "火山方舟 Seedance"
    else -> "OpenAI 兼容视频 API"
}
private fun videoDefaultRoot(ark: Boolean) = if (ark) "https://ark.cn-beijing.volces.com/api/v3" else ""
private fun workspaceIdFrom(url: String): String = runCatching {
    java.net.URI(url).host?.removeSuffix(".cn-beijing.maas.aliyuncs.com").orEmpty()
}.getOrDefault("")

@Composable
internal fun VideoProviderSettings(
    configuration: CustomConfiguration,
    enabled: Boolean,
    save: suspend (CustomConfiguration) -> Boolean
) {
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(configuration)
    val selected = configuration.selectedVideo
    val colors = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf<VideoProvider?>(null) }
    var deleting by remember { mutableStateOf<VideoProvider?>(null) }
    fun edit(provider: VideoProvider?) { menu = false; original = provider; editor = true }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("视频供应商", style = MaterialTheme.typography.titleMedium)
        Box {
            Surface(onClick = { menu = true }, enabled = enabled, shape = RoundedCornerShape(24.dp),
                color = colors.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(painterResource(R.drawable.lucide_globe), null, Modifier.size(22.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(selected?.name ?: "添加视频供应商")
                        Text(selected?.let { "${videoProtocol(it)} · ${providerHost(it.baseUrl)} · ${it.model}" }
                            ?: "配置视频接口、模型和独立 API Key", style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(painterResource(R.drawable.lucide_chevron_down), "切换视频供应商", Modifier.size(20.dp))
                }
            }
            DropdownMenu(expanded = menu && enabled, onDismissRequest = { menu = false }) {
                configuration.videoProviders.forEach { p ->
                    DropdownMenuItem(text = { Column { Text(p.name); Text("${videoProtocol(p)} · ${p.model}", style = MaterialTheme.typography.bodySmall) } },
                        onClick = { menu = false; scope.launch { save(current.copy(selectedVideoId = p.id)) } },
                        trailingIcon = { if (selected?.id == p.id) Icon(painterResource(R.drawable.lucide_list_checks), "当前视频供应商", Modifier.size(18.dp)) })
                }
                if (configuration.videoProviders.isNotEmpty()) HorizontalDivider()
                DropdownMenuItem(text = { Text("添加视频供应商") }, onClick = { edit(null) })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(enabled = enabled, onClick = { edit(null) }) { Text("添加自定义") }
            TextButton(enabled = enabled && selected != null, onClick = { edit(selected) }) { Text("编辑") }
            TextButton(enabled = enabled && selected != null, onClick = { deleting = selected }) { Text("删除", color = if (enabled && selected != null) colors.error else colors.onSurfaceVariant) }
        }
        val canToggle = enabled && selected != null
        Row(Modifier.fillMaxWidth().clickable(enabled = canToggle) { scope.launch { save(current.copy(videoEnabled = !current.videoEnabled)) } },
            verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = configuration.videoEnabled, enabled = canToggle, onCheckedChange = { checked -> scope.launch { save(current.copy(videoEnabled = checked)) } })
            Column { Text("启用视频供应商"); Text(if (selected == null) "关闭时使用当前模型，需支持视频任务接口。" else "仅用于明确要求生成视频的请求；可能计费，发送前会再次确认。", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
        }
    }
    if (editor) VideoProviderEditor(original, enabled, onDismiss = { editor = false; original = null }) { provider ->
        val config = current
        val list = config.videoProviders.toMutableList()
        val i = list.indexOfFirst { it.id == provider.id }
        if (i < 0) list.add(provider) else list[i] = provider
        save(config.copy(videoProviders = list, selectedVideoId = provider.id))
    }
    deleting?.let { target ->
        AlertDialog(onDismissRequest = { if (enabled) deleting = null }, title = { Text("删除视频供应商？") },
            text = { Text("将删除“${target.name}”的独立接口配置和密钥。") },
            dismissButton = { TextButton(enabled = enabled, onClick = { deleting = null }) { Text("取消") } },
            confirmButton = { TextButton(enabled = enabled, onClick = { scope.launch {
                val config = current
                val rest = config.videoProviders.filterNot { it.id == target.id }
                if (save(config.copy(videoProviders = rest, selectedVideoId = rest.firstOrNull()?.id, videoEnabled = false))) deleting = null
            } }) { Text("删除", color = colors.error) } })
    }
}

@Composable
private fun VideoProviderEditor(original: VideoProvider?, enabled: Boolean, onDismiss: () -> Unit, onSave: suspend (VideoProvider) -> Boolean) {
    val scope = rememberCoroutineScope()
    val id = remember { original?.id ?: UUID.randomUUID().toString() }
    var name by remember { mutableStateOf(original?.name.orEmpty()) }
    var ark by remember { mutableStateOf(original?.ark ?: false) }
    var dashscope by remember { mutableStateOf(original?.dashscope ?: false) }
    var workspace by remember { mutableStateOf(original?.let { workspaceIdFrom(it.baseUrl) }.orEmpty()) }
    var url by remember { mutableStateOf(original?.baseUrl ?: videoDefaultRoot(false)) }
    var model by remember { mutableStateOf(original?.model.orEmpty()) }
    var key by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val same = original != null && original.ark == ark && original.dashscope == dashscope && original.baseUrl == url.trim().trimEnd('/')
    val suffix = when { dashscope -> "/api/v1"; ark -> "/api/v3"; else -> "/v1" }
    AlertDialog(properties = androidx.compose.ui.window.DialogProperties(securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn),
        onDismissRequest = { if (enabled) onDismiss() }, title = { Text(if (original == null) "添加视频供应商" else "编辑视频供应商") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ProviderTextField("名称", name, { name = it; error = null }, enabled)
            listOf("aliyun", "ark", "openai").forEach { option ->
                val selectedProtocol = when (option) { "aliyun" -> dashscope; "ark" -> ark && !dashscope; else -> !ark && !dashscope }
                val title = when (option) { "aliyun" -> "阿里云百炼 · 万相"; "ark" -> "火山方舟 Seedance"; else -> "OpenAI 兼容视频 API" }
                Row(Modifier.fillMaxWidth().clickable(enabled = enabled) {
                    if (!selectedProtocol) {
                        dashscope = option == "aliyun"
                        ark = option == "ark"
                        workspace = if (option == "aliyun") workspace else ""
                        url = when (option) { "aliyun" -> ""; "ark" -> videoDefaultRoot(true); else -> "" }
                        key = ""
                        model = when (option) { "aliyun" -> "wan2.7-t2v"; else -> "" }
                        error = null
                    }
                }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = selectedProtocol, onClick = null, enabled = enabled)
                    Text(title, Modifier.padding(10.dp))
                }
            }
            if (dashscope) {
                ProviderTextField("百炼业务空间 ID", workspace, { value ->
                    workspace = value.filterNot(Char::isWhitespace)
                    url = workspace.takeIf { it.isNotBlank() }?.let { "https://$it.cn-beijing.maas.aliyuncs.com/api/v1" }.orEmpty()
                    key = ""
                    error = null
                }, enabled, "在百炼控制台的业务空间详情查看")
                Text("模型必须与 API Key 属于同一地域。此设置固定使用北京地域；只接收文生视频提示词。", style = MaterialTheme.typography.bodySmall)
            } else {
                ProviderTextField("HTTPS API 根地址", url, { url = it; key = ""; error = null }, enabled, videoDefaultRoot(ark))
                Text("地址以 ${if (ark) "/api/v3" else "/v1"} 结尾。OpenAI 官方视频 API 已停服，此项仅适用于兼容服务。", style = MaterialTheme.typography.bodySmall)
            }
            ProviderTextField(if (dashscope) "万相视频模型" else if (ark) "模型 ID 或接入点 ID" else "视频模型 ID", model, { model = it; error = null }, enabled,
                if (dashscope) "例如 wan2.7-t2v" else "")
            Text(if (dashscope) "阿里云百炼 API Key" else "视频 API Key")
            ApiKeyInput(key, { key = it; error = null }, Modifier.fillMaxWidth(), enabled, if (same) "留空保留原密钥" else "点击安全键盘填写")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        } }, dismissButton = { TextButton(enabled = enabled, onClick = onDismiss) { Text("取消") } },
        confirmButton = { Button(enabled = enabled, onClick = {
            val base = url.trim().trimEnd('/')
            val secret = key.trim().ifEmpty { if (same) original?.apiKey.orEmpty() else "" }
            error = when {
                name.isBlank() -> "请填写视频供应商名称。"
                dashscope && workspaceIdFrom(base).isBlank() -> "请填写百炼业务空间 ID。"
                !VideoProvider.validRoot(base, ark, dashscope) -> if (dashscope) "百炼地址无效，请检查业务空间 ID 和地域。" else "请填写以 $suffix 结尾的 HTTPS 根地址。"
                dashscope && !VideoClient.supportsWanModel(model.trim()) -> "当前仅支持万相 2.7 文生视频模型。"
                model.isBlank() -> "请填写视频模型 ID。"
                secret.isBlank() -> "请填写视频 API Key。"
                else -> null
            }
            if (error == null) scope.launch {
                val provider = VideoProvider(id, name.trim(), ark, base, secret, model.trim(), dashscope)
                if (onSave(provider)) onDismiss() else error = "保存失败，请重试。"
            }
        }) { Text("保存并选中") } })
}
