package com.xiyue.aichatpractice

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun CustomProviderSettings(
    configuration: CustomConfiguration,
    busy: Boolean,
    officialKey: String,
    onSave: suspend (CustomConfiguration) -> Boolean
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val currentConfiguration by rememberUpdatedState(configuration)
    val currentSave by rememberUpdatedState(onSave)
    var menuOpen by remember { mutableStateOf(false) }
    var editorOpen by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<CustomProvider?>(null) }
    var deletingProvider by remember { mutableStateOf<CustomProvider?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val enabled = !busy && !saving
    val selected = configuration.selected

    suspend fun save(next: CustomConfiguration): Boolean {
        saving = true
        error = null
        return try {
            currentSave(next).also { success ->
                if (!success) error = "供应商配置保存失败，请重试。"
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "供应商配置保存失败，请重试。"
            false
        } finally {
            saving = false
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("供应商", style = MaterialTheme.typography.titleMedium)
        Box {
            Surface(
                onClick = { menuOpen = true },
                enabled = enabled,
                shape = RoundedCornerShape(24.dp),
                color = colors.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(painterResource(R.drawable.lucide_globe), null, Modifier.size(22.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(selected?.name ?: "添加自定义供应商", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            selected?.let { "${protocolTitle(it.protocol)} · ${providerHost(it.baseUrl)}" }
                                ?: "配置接口地址、模型和 API Key",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(painterResource(R.drawable.lucide_chevron_down), "切换供应商", Modifier.size(20.dp))
                }
            }
            DropdownMenu(expanded = menuOpen && enabled, onDismissRequest = { menuOpen = false }) {
                configuration.providers.forEach { provider ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(provider.name)
                                Text(protocolTitle(provider.protocol), style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant)
                            }
                        },
                        onClick = {
                            menuOpen = false
                            scope.launch { save(currentConfiguration.copy(selectedId = provider.id)) }
                        },
                        trailingIcon = {
                            if (selected?.id == provider.id) {
                                Icon(painterResource(R.drawable.lucide_list_checks), "当前供应商", Modifier.size(18.dp))
                            }
                        }
                    )
                }
                if (configuration.providers.isNotEmpty()) HorizontalDivider()
                DropdownMenuItem(text = { Text("添加自定义供应商") }, onClick = {
                    menuOpen = false
                    editingProvider = null
                    editorOpen = true
                    error = null
                })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(enabled = enabled, onClick = {
                editingProvider = null
                editorOpen = true
                error = null
            }) { Text("添加自定义") }
            TextButton(enabled = enabled && selected != null, onClick = {
                editingProvider = selected
                editorOpen = true
                error = null
            }) { Text("编辑") }
            TextButton(enabled = enabled && selected != null, onClick = { deletingProvider = selected }) {
                Text("删除", color = if (enabled && selected != null) colors.error else colors.onSurfaceVariant)
            }
        }
        Row(
            Modifier.fillMaxWidth().clickable(enabled = enabled) {
                scope.launch { save(currentConfiguration.copy(preferProvider = !currentConfiguration.preferProvider)) }
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = configuration.preferProvider,
                onCheckedChange = { checked ->
                    scope.launch { save(currentConfiguration.copy(preferProvider = checked)) }
                },
                enabled = enabled
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("优先启用供应商")
                Text(
                    "启用后使用所选供应商 API；关闭则使用 DeepSeek 官方 API。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
        selected?.let { provider ->
            Text("当前模型", style = MaterialTheme.typography.titleMedium)
            Surface(color = colors.surfaceVariant, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Text(provider.model.ifBlank { "尚未设置模型" }, Modifier.padding(horizontal = 18.dp, vertical = 16.dp))
            }
            Text(
                if (provider.models.isEmpty()) "未保存候选模型，可编辑供应商并手动填写模型 ID。"
                else "已保存 ${provider.models.size} 个候选模型，可在编辑中切换。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
        VideoProviderSettings(configuration, enabled) { save(it) }
        if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodySmall) }
    }

    if (editorOpen) {
        ProviderEditor(
            original = editingProvider,
            busy = busy || saving,
            officialKey = officialKey,
            onDismiss = { editorOpen = false; editingProvider = null; error = null },
            onSave = { provider ->
                val current = currentConfiguration
                val providers = current.providers.toMutableList()
                val index = providers.indexOfFirst { it.id == provider.id }
                if (index >= 0) providers[index] = provider else providers.add(provider)
                val success = save(current.copy(providers = providers, selectedId = provider.id))
                if (success) {
                    editorOpen = false
                    editingProvider = null
                }
                success
            }
        )
    }
    deletingProvider?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!saving) deletingProvider = null },
            title = { Text("删除供应商？") },
            text = { Text("将删除“${target.name}”的接口配置、API Key 和候选模型。") },
            dismissButton = {
                TextButton(enabled = enabled, onClick = { deletingProvider = null }) { Text("取消") }
            },
            confirmButton = {
                TextButton(enabled = enabled, onClick = {
                    scope.launch {
                        val current = currentConfiguration
                        val remaining = current.providers.filterNot { it.id == target.id }
                        val selectedId = if (current.selectedId == target.id) remaining.firstOrNull()?.id else current.selectedId
                        if (save(current.copy(providers = remaining, selectedId = selectedId))) deletingProvider = null
                    }
                }) { Text("删除", color = colors.error) }
            }
        )
    }
}

@Composable
private fun ProviderEditor(
    original: CustomProvider?,
    busy: Boolean,
    officialKey: String,
    onDismiss: () -> Unit,
    onSave: suspend (CustomProvider) -> Boolean
) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val id = remember { original?.id ?: UUID.randomUUID().toString() }
    var name by remember(original?.id) { mutableStateOf(original?.name.orEmpty()) }
    var protocol by remember { mutableStateOf(original?.protocol ?: ProviderProtocol.DEEPSEEK) }
    var baseUrl by remember { mutableStateOf(original?.baseUrl ?: protocolDefaultUrl(protocol)) }
    var keyDraft by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(original?.model.orEmpty()) }
    var candidates by remember { mutableStateOf(original?.models.orEmpty().distinct()) }
    var availableModels by remember { mutableStateOf(original?.models.orEmpty().distinct()) }
    var protocolMenu by remember { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var requestVersion by remember { mutableIntStateOf(0) }
    var requestJob by remember { mutableStateOf<Job?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var modelMessage by remember { mutableStateOf<String?>(null) }
    val editable = !busy && !saving
    val sameEndpoint = original != null && protocol == original.protocol && baseUrl.trim().trimEnd('/') == original.baseUrl.trim().trimEnd('/')
    val ownKey = keyDraft.trim().ifEmpty { if (sameEndpoint) original?.apiKey.orEmpty() else "" }
    val officialAddress = runCatching {
        CustomProviderClient.officialEndpoint(protocol, providerBaseUrl(protocol, baseUrl))
    }.getOrDefault(false)
    val keyUsable = ownKey.isNotBlank() || (officialAddress && officialKey.isNotBlank())

    fun invalidateModels(clearCandidates: Boolean = true) {
        requestVersion++
        requestJob?.cancel()
        requestJob = null
        loading = false
        modelMenu = false
        query = ""
        availableModels = emptyList()
        if (clearCandidates) candidates = emptyList()
        modelMessage = null
        error = null
    }

    fun validatedProvider(requireModel: Boolean): CustomProvider? {
        val normalized = try {
            providerBaseUrl(protocol, baseUrl)
        } catch (_: Exception) {
            error = "请输入有效的 HTTPS 接口地址。"
            return null
        }
        if (!keyUsable) {
            error = when {
                original != null && !sameEndpoint -> "接口地址或协议已修改，请重新填写 API Key。"
                officialAddress -> "本机还没有保存官方 DeepSeek 的 API Key，请先填写官方 Key，或在这里填写本供应商的 Key。"
                else -> "请填写 API Key。"
            }
            return null
        }
        if (requireModel && name.isBlank()) {
            error = "请填写供应商名称。"
            return null
        }
        if (requireModel && model.isBlank()) {
            error = "请选择或手动填写当前模型 ID。"
            return null
        }
        return CustomProvider(id, name.trim(), protocol, normalized, ownKey, candidates, model.trim())
    }

    fun dismiss() {
        invalidateModels()
        keyDraft = ""
        onDismiss()
    }

    DisposableEffect(Unit) {
        onDispose { requestJob?.cancel() }
    }

    Dialog(
        onDismissRequest = { if (editable) dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).imePadding().heightIn(max = 760.dp),
            shape = RoundedCornerShape(28.dp),
            color = colors.surface
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(if (original == null) "添加供应商" else "编辑供应商", style = MaterialTheme.typography.headlineSmall)
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ProviderTextField("名称", name, { name = it; error = null }, editable)
                    Text("协议", style = MaterialTheme.typography.labelLarge)
                    Box {
                        Surface(
                            onClick = { protocolMenu = true }, enabled = editable,
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.surfaceVariant
                        ) {
                            Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(protocolTitle(protocol), Modifier.weight(1f))
                                Icon(painterResource(R.drawable.lucide_chevron_down), "选择协议", Modifier.size(20.dp))
                            }
                        }
                        DropdownMenu(expanded = protocolMenu && editable, onDismissRequest = { protocolMenu = false }) {
                            ProviderProtocol.entries.forEach { option ->
                                DropdownMenuItem(text = { Text(protocolTitle(option)) }, onClick = {
                                    protocolMenu = false
                                    if (protocol != option) {
                                        val useDefault = baseUrl.isBlank() || baseUrl.trimEnd('/') == protocolDefaultUrl(protocol)
                                        invalidateModels()
                                        protocol = option
                                        if (useDefault) baseUrl = protocolDefaultUrl(option)
                                    }
                                })
                            }
                        }
                    }
                    ProviderTextField("接口地址", baseUrl, { invalidateModels(); baseUrl = it }, editable,
                        placeholder = protocolDefaultUrl(protocol))
                    Text("需使用 HTTPS；官方根地址会按协议补齐路径，反向代理请填写它要求的完整 API 前缀（例如 /v1），已有代理路径会保留。",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("模型", style = MaterialTheme.typography.labelLarge)
                        OutlinedTextField(
                            value = model,
                            onValueChange = { model = it; error = null },
                            enabled = editable,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            placeholder = { Text("选择或填写模型 ID") },
                            trailingIcon = {
                                IconButton(
                                    enabled = editable && !loading && keyUsable,
                                    onClick = {
                                        val provider = validatedProvider(requireModel = false)
                                        if (provider != null) {
                                            invalidateModels(clearCandidates = false)
                                            val version = requestVersion
                                            loading = true
                                            requestJob = scope.launch {
                                                try {
                                                    val returned = CustomProviderClient.models(provider, officialKey)
                                                        .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                                                    if (version == requestVersion) {
                                                        availableModels = returned
                                                        candidates = provider.models.filter { it in returned }
                                                        modelMenu = false
                                                        modelMessage = if (returned.isEmpty()) {
                                                            "接口返回的模型列表为空，可手动填写模型 ID。"
                                                        } else "已获取 ${returned.size} 个模型，点击下方展开选择。"
                                                    }
                                                } catch (cancelled: CancellationException) {
                                                    throw cancelled
                                                } catch (_: Exception) {
                                                    if (version == requestVersion) {
                                                        modelMessage = "获取模型失败，请检查接口地址、API Key 和网络，或手动填写模型 ID。"
                                                    }
                                                } finally {
                                                    if (version == requestVersion) loading = false
                                                }
                                            }
                                        }
                                    }
                                ) {
                                    if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    else Icon(painterResource(R.drawable.lucide_list_checks), "获取候选模型", Modifier.size(20.dp))
                                }
                            }
                        )
                        if (loading) Text("正在获取模型…", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        modelMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
                        if (availableModels.isNotEmpty()) {
                            Surface(
                                onClick = { modelMenu = !modelMenu }, enabled = editable,
                                shape = RoundedCornerShape(18.dp), color = colors.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("候选模型 · 已选 ${candidates.size} / ${availableModels.size}", Modifier.weight(1f))
                                    Icon(painterResource(R.drawable.lucide_chevron_down), if (modelMenu) "折叠候选模型" else "展开候选模型", Modifier.size(18.dp))
                                }
                            }
                            if (modelMenu) {
                                OutlinedTextField(value = query, onValueChange = { query = it }, enabled = editable,
                                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                                    placeholder = { Text("搜索模型") }, shape = RoundedCornerShape(18.dp))
                                val filtered = availableModels.filter { it.contains(query.trim(), ignoreCase = true) }
                                if (filtered.isEmpty()) Text("没有匹配的模型", style = MaterialTheme.typography.bodySmall)
                                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
                                    items(filtered, key = { it }) { item ->
                                        Row(
                                            Modifier.fillMaxWidth().clickable(enabled = editable) {
                                                candidates = if (item in candidates) candidates - item else candidates + item
                                                if (model.isBlank() && item in candidates) model = item
                                            }.padding(vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(checked = item in candidates, onCheckedChange = null, enabled = editable)
                                            Text(item, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                            TextButton(enabled = editable, onClick = {
                                                model = item
                                                if (item !in candidates) candidates = candidates + item
                                                error = null
                                            }) { Text(if (model == item) "当前" else "使用") }
                                        }
                                    }
                                }
                            }
                        }
                        Text("列表由接口返回，可能包含嵌入、图像等模型，聊天能力需实际对话验证。接口不支持模型列表时可手动填写。",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("API Key", style = MaterialTheme.typography.labelLarge)
                        ApiKeyInput(
                            value = keyDraft,
                            onValueChange = { invalidateModels(); keyDraft = it },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = editable,
                            placeholder = when {
                                original?.apiKey?.isNotBlank() == true && sameEndpoint -> "已配置，留空保留"
                                officialAddress && officialKey.isNotBlank() -> "留空仅可用官方 Key 获取模型"
                                else -> "点击安全键盘填写"
                            }
                        )
                        if (officialAddress && officialKey.isNotBlank()) {
                            Text("官方 Key 可用于获取模型列表；启用供应商聊天须填写此处的 Key。",
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                    error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = editable, onClick = { dismiss() }) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    Button(enabled = editable, onClick = {
                        val provider = validatedProvider(requireModel = true)
                        if (provider != null) {
                            requestVersion++
                            requestJob?.cancel()
                            loading = false
                            saving = true
                            scope.launch {
                                try {
                                    if (onSave(provider)) keyDraft = "" else error = "保存失败，请重试。"
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    error = "保存失败，请重试。"
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    }) {
                        if (saving || busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Text("保存")
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProviderTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    placeholder: String = ""
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        OutlinedTextField(
            value = value, onValueChange = onValueChange, enabled = enabled,
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text(placeholder) }, shape = RoundedCornerShape(24.dp)
        )
    }
}

private fun protocolTitle(protocol: ProviderProtocol): String = when (protocol) {
    ProviderProtocol.DEEPSEEK -> "DeepSeek"
    ProviderProtocol.OPENAI -> "OpenAI"
    ProviderProtocol.ANTHROPIC -> "Anthropic"
}

private fun protocolDefaultUrl(protocol: ProviderProtocol): String = when (protocol) {
    ProviderProtocol.DEEPSEEK -> "https://api.deepseek.com"
    ProviderProtocol.OPENAI -> "https://api.openai.com"
    ProviderProtocol.ANTHROPIC -> "https://api.anthropic.com"
}

internal fun providerHost(baseUrl: String): String = try {
    URI(baseUrl).host ?: "接口地址待检查"
} catch (_: Exception) {
    "接口地址待检查"
}
