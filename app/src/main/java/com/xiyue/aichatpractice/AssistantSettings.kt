package com.xiyue.aichatpractice

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.RectF
import android.graphics.Paint
import androidx.compose.ui.graphics.nativeCanvas
import java.io.IOException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.selection.selectableGroup
import android.graphics.ImageDecoder
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AssistantSettings(
    userProfile: UserProfile,
    onSaveProfile: suspend (UserProfile) -> Boolean,
    useDeepSeek: Boolean,
    onModeChanged: (Boolean) -> Unit,
    customConfiguration: CustomConfiguration,
    providerBusy: Boolean,
    providerError: String?,
    officialKey: String,
    onSaveCustomConfiguration: suspend (CustomConfiguration) -> Boolean,
    hasSeedreamKey: Boolean,
    seedreamKeyBusy: Boolean,
    seedreamKeyError: String?,
    onSaveSeedreamKey: (String, (Boolean) -> Unit) -> Unit,
    onDeleteSeedreamKey: () -> Unit,
    chatBackground: Bitmap?,
    onSaveChatBackground: suspend (Bitmap?) -> Boolean,
    themeMode: ThemeMode,
    onThemeModeChanged: (ThemeMode) -> Unit,
    replyLanguage: ReplyLanguage,
    onReplyLanguageChanged: (ReplyLanguage) -> Unit,
    contextMode: ContextMode,
    onContextModeChanged: (ContextMode) -> Unit,
    fontSize: FontSize,
    onFontSizeChanged: (FontSize) -> Unit,
    hasKey: Boolean,
    keyBusy: Boolean,
    keyError: String?,
    generating: Boolean,
    conversationCount: Int?,
    customConversations: List<Conversation>,
    onExportCustomHistory: (Set<String>?) -> Unit,
    onExportAllHistory: () -> Unit,
    onImportCustomHistory: () -> Unit,
    onSaveKey: (String, (Boolean) -> Unit) -> Unit,
    onDeleteKey: () -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableStateOf(SettingsTab.GENERAL) }
    var showCustomSettings by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var showHistoryExportOptions by remember { mutableStateOf(false) }
    var showHistoryExportSelection by remember { mutableStateOf(false) }
    var showReleaseNotes by remember { mutableStateOf(false) }
    var showUserGuide by remember { mutableStateOf(false) }
    var showApiHelp by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        containerColor = colors.surface,
        dragHandle = null
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.87f).padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("设置", style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = onDismiss, modifier = Modifier.semantics { contentDescription = "关闭设置" }) {
                    Icon(painterResource(R.drawable.lucide_x), contentDescription = null)
                }
            }
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsTab.entries.forEach { entry ->
                    SettingsTabButton(
                        label = entry.label,
                        icon = entry.icon,
                        selected = tab == entry,
                        modifier = Modifier.weight(1f),
                        onClick = { tab = entry }
                    )
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .imePadding().padding(top = 22.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (tab == SettingsTab.USER) {
                    UserProfileEditor(userProfile, onSaveProfile)
                    SettingsDivider()
                    Surface(onClick = { showApiHelp = true }, modifier = Modifier.fillMaxWidth(), color = colors.surface) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("API获取与使用帮助", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Icon(painterResource(R.drawable.lucide_chevron_down), null,
                                Modifier.size(20.dp).rotate(-90f), tint = colors.onSurfaceVariant)
                        }
                    }
                    Surface(onClick = { showUserGuide = true }, modifier = Modifier.fillMaxWidth(), color = colors.surface) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("使用说明", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Icon(painterResource(R.drawable.lucide_chevron_down), null,
                                Modifier.size(20.dp).rotate(-90f), tint = colors.onSurfaceVariant)
                        }
                    }
                    Surface(onClick = { showReleaseNotes = true }, modifier = Modifier.fillMaxWidth(), color = colors.surface) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("版本更新说明", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Icon(painterResource(R.drawable.lucide_chevron_down), null,
                                Modifier.size(20.dp).rotate(-90f), tint = colors.onSurfaceVariant)
                        }
                    }
                    Surface(onClick = { showLicenses = true }, modifier = Modifier.fillMaxWidth(), color = colors.surface) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("开源协议", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Icon(painterResource(R.drawable.lucide_chevron_down), null,
                                Modifier.size(20.dp).rotate(-90f), tint = colors.onSurfaceVariant)
                        }
                    }
                } else if (tab == SettingsTab.DATA) {
                    Text("API Key", style = MaterialTheme.typography.titleMedium)
                    Text("DeepSeek 官方 · deepseek-flash · 未勾选供应商优先时使用", color = colors.onSurfaceVariant)
                    if (editing) {
                        ApiKeyInput(
                            value = draft,
                            onValueChange = { draft = it },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !keyBusy && !generating
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(enabled = !keyBusy, onClick = { draft = ""; editing = false }) { Text("取消") }
                            Button(enabled = draft.isNotBlank() && !keyBusy && !generating, onClick = {
                                onSaveKey(draft.trim()) { saved ->
                                    if (saved) {
                                        draft = ""
                                        editing = false
                                    }
                                }
                            }) { Text("保存") }
                        }
                    } else {
                        Surface(
                            onClick = { editing = true }, enabled = !keyBusy && !generating,
                            shape = RoundedCornerShape(28.dp), color = colors.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        ) {
                            Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(if (hasKey) "••••••••" else "未填写", color = colors.onSurfaceVariant)
                                Text(if (hasKey) "更换" else "填写", color = colors.primary)
                            }
                        }
                        if (hasKey || keyError != null) {
                            TextButton(enabled = !keyBusy && !generating, onClick = { confirmDelete = true }) { Text("删除密钥") }
                        }
                    }
                    Text("智能搜索仅支持 DeepSeek 官方接口。使用供应商优先时，仅当选中的供应商为官方 DeepSeek 地址才可用；其他中转站暂不支持。需要搜索时，请关闭供应商优先并填写官方 DeepSeek API Key。",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    if (keyBusy) Text("正在处理本机密钥…", style = MaterialTheme.typography.bodySmall)
                    keyError?.let { Text(it, color = colors.error) }
                    Text("密钥在本机加密保存。发送时会将消息及对话上下文交给当前所用的 API，可能计费。",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    SettingsDivider()
                    CustomProviderSettings(customConfiguration, providerBusy || generating, officialKey, onSaveCustomConfiguration)
                    providerError?.let { Text(it, color = colors.error) }
                    SettingsDivider()
                    Text("图片生成 API Key", style = MaterialTheme.typography.titleMedium)
                    Text("火山方舟 Seedream · 仅用于主动生成图片；不与聊天 API Key 共用。", color = colors.onSurfaceVariant)
                    ApiKeyManagement(
                        hasKey = hasSeedreamKey,
                        busy = seedreamKeyBusy,
                        error = seedreamKeyError,
                        generating = generating,
                        onSave = onSaveSeedreamKey,
                        onDelete = onDeleteSeedreamKey
                    )
                    SettingsDivider()
                    Text("本机记录", style = MaterialTheme.typography.titleMedium)
                    Text(conversationCount?.let { "已保存 $it 段对话" } ?: "暂时无法读取本机记录", color = colors.onSurfaceVariant)
                    Text("聊天记录保存在此设备。", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    OutlinedButton(enabled = !generating && (conversationCount ?: 0) > 0,
                        onClick = onExportAllHistory) { Text("导出全部历史") }
                    OutlinedButton(enabled = !generating && !providerBusy,
                        onClick = onImportCustomHistory) { Text("导入 DeepSeek 对话包") }
                    Text("支持 DeepSeek 官方手机端 v3 ZIP；导入会追加对话，重复导入同一文件会跳过。",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                } else {
                    Text("模式设置", style = MaterialTheme.typography.titleMedium)
                    Text("下次创建新会话会启用已选模式", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(selected = !useDeepSeek, enabled = !generating, onClick = { onModeChanged(false) }, label = { Text("自定义模式") })
                        FilterChip(selected = useDeepSeek, enabled = !generating, onClick = { onModeChanged(true) }, label = { Text("普通模式") })
                        IconButton(onClick = { showCustomSettings = true }, enabled = !generating) {
                            Icon(painterResource(R.drawable.lucide_settings), contentDescription = "打开自定义设置")
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("主题", style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ThemeOption("浅色", R.drawable.lucide_sun, themeMode == ThemeMode.LIGHT, { onThemeModeChanged(ThemeMode.LIGHT) }, Modifier.weight(1f))
                            ThemeOption("深色", R.drawable.lucide_moon_star, themeMode == ThemeMode.DARK, { onThemeModeChanged(ThemeMode.DARK) }, Modifier.weight(1f))
                        }
                        ThemeOption("跟随系统", R.drawable.lucide_monitor, themeMode == ThemeMode.SYSTEM, { onThemeModeChanged(ThemeMode.SYSTEM) }, Modifier.fillMaxWidth())
                        SettingsDivider()
                        SettingsChoiceRow("回复语言", replyLanguage, ReplyLanguage.entries, onReplyLanguageChanged) {
                            when (it) { ReplyLanguage.CHINESE -> "中文"; ReplyLanguage.ENGLISH -> "英文" }
                        }
                        SettingsDivider()
                        SettingsChoiceRow("上下文模式", contextMode, ContextMode.entries, onContextModeChanged,
                            description = when (contextMode) {
                                ContextMode.AUTO_1M -> "自动模式，面向长文档对话"
                                ContextMode.PRIORITY_1M -> "优先使用 1M 上下文"
                                ContextMode.COMPAT_32K -> "兼容 32K 窄窗口环境"
                            }) {
                            when (it) {
                                ContextMode.AUTO_1M -> "1M（自动）"
                                ContextMode.PRIORITY_1M -> "1M（优先）"
                                ContextMode.COMPAT_32K -> "32K（兼容）"
                            }
                        }
                        Text("当前版本仅保存选择。1M 和 32K 为模式名称，实际上下文能力取决于服务端。",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        SettingsDivider()
                        SettingsChoiceRow("字体大小", fontSize, FontSize.entries, onFontSizeChanged) {
                            when (it) {
                                FontSize.SMALL -> "小"
                                FontSize.MEDIUM -> "标准"
                                FontSize.LARGE -> "大"
                                FontSize.EXTRA_LARGE -> "超大"
                            }
                        }
                    }
                }
                SettingsDivider()
                Row(Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("版本", style = MaterialTheme.typography.titleMedium)
                    Text(BuildConfig.VERSION_NAME, color = colors.onSurfaceVariant)
                }
            }
        }
    }
    if (showCustomSettings) {
        CustomSettingsSheet(customConfiguration, providerBusy, generating, onSaveCustomConfiguration,
            customConversations = customConversations, background = chatBackground, onSaveBackground = onSaveChatBackground,
            showHistoryExportOptions = { showHistoryExportOptions = true },
            onDismiss = { showCustomSettings = false })
    }
    if (showLicenses) LicenseDialog(onDismiss = { showLicenses = false })
    if (showApiHelp) ApiHelpDialog(onDismiss = { showApiHelp = false })
    if (showUserGuide) UserGuideDialog(onDismiss = { showUserGuide = false })
    if (showReleaseNotes) ReleaseNotesDialog(onDismiss = { showReleaseNotes = false })
    if (showHistoryExportOptions) HistoryExportOptionsDialog(
        onDismiss = { showHistoryExportOptions = false },
        onSelectConversations = { showHistoryExportOptions = false; showHistoryExportSelection = true },
        onExportAll = { showHistoryExportOptions = false; onExportCustomHistory(null) }
    )
    if (showHistoryExportSelection) HistoryExportSelectionDialog(
        conversations = customConversations,
        onDismiss = { showHistoryExportSelection = false },
        onExport = { ids -> showHistoryExportSelection = false; onExportCustomHistory(ids) }
    )
    if (confirmDelete) {
        AlertDialog(onDismissRequest = { confirmDelete = false },
            title = { Text("删除本机密钥？") }, text = { Text("聊天记录不受影响。") },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDeleteKey() }) { Text("删除") } })
    }
}

@Composable
private fun ApiKeyManagement(
    hasKey: Boolean,
    busy: Boolean,
    error: String?,
    generating: Boolean,
    onSave: (String, (Boolean) -> Unit) -> Unit,
    onDelete: () -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val enabled = !busy && !generating
    if (editing) {
        ApiKeyInput(value = draft, onValueChange = { draft = it }, modifier = Modifier.fillMaxWidth(), enabled = enabled)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = enabled, onClick = { draft = ""; editing = false }) { Text("取消") }
            Button(enabled = draft.isNotBlank() && enabled, onClick = {
                onSave(draft.trim()) { if (it) { draft = ""; editing = false } }
            }) { Text("保存") }
        }
    } else {
        Surface(onClick = { editing = true }, enabled = enabled, shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (hasKey) "••••••••" else "未填写", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (hasKey) "更换" else "填写", color = MaterialTheme.colorScheme.primary)
            }
        }
        if (hasKey) TextButton(enabled = enabled, onClick = { confirmDelete = true }) { Text("删除生图密钥") }
    }
    if (busy) Text("正在处理生图密钥…", style = MaterialTheme.typography.bodySmall)
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("删除生图密钥？") },
        text = { Text("删除后，聊天中的生图请求将无法发送。") },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("删除") } })
}

@Composable
private fun ApiHelpDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    fun openHelpLink(url: String) {
        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
            .onFailure { android.widget.Toast.makeText(context, "无法打开浏览器，请复制网址后手动访问。", android.widget.Toast.LENGTH_SHORT).show() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("API获取与使用帮助") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("一、API 是什么")
                Text("API 就是一个「点餐窗口」：潮汐是顾客，大模型平台是厨房，潮汐帮你把话递进去，平台把结果递出来。")
                Text("要在这个窗口点菜，得先办一张卡，这张卡叫 API Key——一串字母数字组成的密码。平台按用量从卡里扣钱。")
                Text("所以记住：Key 就是钱包钥匙，别发给别人。潮汐在本机加密保存 Key，调用时只交给对应服务验证。")
                Text("二、申请聊天 API（DeepSeek）")
                TextButton(onClick = { openHelpLink("https://platform.deepseek.com/") }) { Text("https://platform.deepseek.com/") }
                Text("1. 打开网址，用手机号注册登录；")
                Text("2. 左侧点「API keys」，创建并复制 Key（只显示一次，马上存好）；")
                Text("3. 按平台提示查看余额和价格，按需充值；")
                Text("4. 潮汐 → 设置 → 数据管理 → API Key → 粘贴保存。")
                Text("三、申请图片 API（火山方舟）")
                Text("潮汐生图用的不是 DeepSeek，是字节跳动的火山方舟（Seedream 模型），所以要另申请一把 Key。")
                TextButton(onClick = { openHelpLink("https://console.volcengine.com/ark/region:cn-beijing/apiKey") }) { Text("https://console.volcengine.com/ark/region:cn-beijing/apiKey") }
                Text("（就是 API Key 管理页；后面带的 ?apikey=… 是网页自动加的，去掉也一样。火山官网：https://www.volcengine.com ）")
                Text("1. 注册登录火山引擎；")
                Text("2. 在方舟控制台开通「图片生成」模型，不开通调不了；")
                Text("3. 回到上面那个页面，创建并复制 Key；")
                Text("4. 潮汐 → 设置 → 数据管理 → 图片生成 API Key → 粘贴保存。")
                Text("聊天 Key 和生图 Key 是两把钥匙，不能混用。")
                Text("四、在潮汐里怎么用")
                Text("聊天、发文件、做文档：用DeepSeek Key，填在「数据管理 → API Key」。")
                Text("生成图片：用火山方舟 Key，填在「数据管理 → 图片生成 API Key」。")
                Text("用中转站：用中转站的 Key，填在「数据管理 → 供应商」。")
                Text("填好就直接用：发消息是聊天；说「帮我生成一张……的图」就出图。")
                Text("五、直接输入和供应商的区别")
                Text("直接输入（官方 Key）：填 DeepSeek 官方钥匙，直连官方。")
                Text("功能最全——深度思考、联网搜索、发文件、做文档都能用，按官方价格计费。")
                Text("供应商：填第三方中转站的地址和钥匙。")
                Text("适合官方不好充值、想试别的模型的人。但功能看对方支持：联网搜索只有官方能用，发文件受限，深度思考只认 DeepSeek 协议。价格和稳定性也由对方决定。")
                Text("切换聊天服务：在数据管理里勾选或取消「优先启用供应商」。")
                Text("六、安全提醒")
                Text("• Key 别发群里、别截图给别人；")
                Text("• 怀疑泄露就去平台删掉旧 Key，重新建一个换上；")
                Text("• 用供应商时钱付给中转站，出问题找对方。")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun UserGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("使用说明") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("模式与模型")
                Text("普通模式使用官方大模型服务及其 API Key。深度思考、联网搜索与附件功能是否可用，取决于当前配置和服务端支持；官方接口支持的联网搜索会在回答中提供来源。")
                Text("自定义模式按“供应商优先”设置使用所选供应商、协议和模型；可填写自定义人设。联网搜索、深度思考和附件传输只在当前供应商明确支持时可用，暂不支持的选项会禁用。")
                Text("深度思考与智能搜索")
                Text("深度思考会请求模型提供思考过程；智能搜索由官方大模型服务执行，并在回答中提供来源。搜索目前仅支持该服务的官方接口，中转站使用同一款大模型不代表支持搜索。")
                Text("密钥与费用")
                Text("大模型官方 API Key 与火山方舟 Seedream 图片生成 Key 分开保存。API 请求会把相应消息发送给所选服务，可能产生费用；请在对应的数据管理区域配置或删除密钥。")
                Text("文档与视频")
                Text("用回形针选择文件。官方接口可上传 Word、PPT、Excel、PDF，解析可能按页收费。其他供应商仅接收本轮提取的文字，支持新版 Office 和文本；本地 PDF 需 Android 15 以上，不含扫描识别。")
                Text("可说「帮我做一份预算 Excel 表格」或「生成一份工作总结 Word 文档」。模型提供正文，应用生成文件，点击保存选择位置。")
                Text("在数据管理中启用视频供应商，或使用支持视频任务的当前兼容接口。文生视频仅发送本次描述，提交前请核对模型及费用；请保持应用打开，停止等待不代表取消云端计费。")
                Text("图片生成")
                Text("只有明确要求实际生成图片时才调用 Seedream；询问规则或讨论图片不会启动生成。生成图保存在本机对话中，点击聊天缩略图右下角的下载按钮可保存到系统相册。")
                Text("对话与资料")
                Text("新会话使用当前选定模式；已有会话保留创建时的模式。可以导出全部历史，也可在自定义设置中选择对话导出。附件和历史仅在当前设备保存，导出历史不包含生成图图片文件。")
                Text("外观设置")
                Text("可选择浅色、深色或跟随系统，调整回复语言、上下文模式与字体大小。上下文模式名称不会改变服务端实际支持能力。")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun ReleaseNotesDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("版本更新说明 · ${BuildConfig.VERSION_NAME}") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("新增文档收发和文生视频。视频供应商可独立启用，提交前需确认。侧栏筛选名称统一为普通模式。")
                Text("续图：同一会话成功出图后，可以说「再来一张」，沿用之前的主题和本轮要求。")
                Text("模式设置：原有选项更名为普通模式；使用说明改用大模型称呼。")
                Text("图片预览：点击聊天中的生成图片可查看大图，支持双指缩放和放大后拖动；缩略图右下角可将原图下载到系统相册，预览右上角可退出，也可点击图片外区域关闭。")
                Text("数据管理：智能搜索支持条件说明已移到官方大模型 API Key 的删除按钮下方。中转站搜索能力仍以供应商支持为准。")
                Text("使用说明：新增模式与功能说明，可在用户设置中查看。")
                Text("保留 1.1.1 功能：Seedream 使用独立 API Key；只有明确要求实际生成图片时才调用，询问规则不会触发生图。")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun HistoryExportOptionsDialog(
    onDismiss: () -> Unit,
    onSelectConversations: () -> Unit,
    onExportAll: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导出聊天记录") },
        text = { Text("选择要导出的范围。") },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onSelectConversations) { Text("选择对话") }
                TextButton(onClick = onExportAll) { Text("导出全部") }
            }
        }
    )
}

@Composable
private fun HistoryExportSelectionDialog(
    conversations: List<Conversation>,
    onDismiss: () -> Unit,
    onExport: (Set<String>) -> Unit
) {
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val validSelection = selected.intersect(conversations.map { it.id }.toSet())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择对话") },
        text = {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(conversations.size, key = { conversations[it].id }) { index ->
                    val conversation = conversations[index]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = conversation.id in selected, onCheckedChange = { checked ->
                            selected = if (checked) selected + conversation.id else selected - conversation.id
                        })
                        Text(conversation.title, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        confirmButton = {
            TextButton(enabled = validSelection.isNotEmpty(), onClick = { onExport(validSelection) }) {
                Text("导出（${validSelection.size}）")
            }
        }
    )
}

@Composable
private fun LicenseDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val documents by produceState<List<String>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) {
            try {
                listOf("chaoxi-mit.txt", "runtime-apache-components.txt", "apache-2.0.txt", "lucide.txt").map { name ->
                    context.assets.open("licenses/$name").bufferedReader(Charsets.UTF_8).use { it.readText() }
                }
            } catch (_: IOException) {
                emptyList()
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("开源协议") },
        text = {
            val docs = documents
            when {
                docs == null -> Text("正在读取许可文件…")
                docs.isEmpty() -> Text("无法读取许可文件，请重新打开此页面。")
                else -> SelectionContainer {
                    Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("潮汐自身代码 · MIT", style = MaterialTheme.typography.titleMedium)
                        Text("允许使用、修改和再分发；分发副本或实质部分时须保留版权与许可声明。软件按原样提供，不作担保。", style = MaterialTheme.typography.bodySmall)
                        Text(docs[0], style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider()
                        Text("第三方运行时组件 · Apache-2.0", style = MaterialTheme.typography.titleMedium)
                        Text("以下组件适用各自原有许可，不由潮汐的 MIT 许可重新授权。再分发时应附许可文本，并按条款保留适用声明、标明对文件的修改。具体以原文为准。", style = MaterialTheme.typography.bodySmall)
                        Text(docs[1], style = MaterialTheme.typography.bodySmall)
                        Text(docs[2], style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider()
                        Text("Lucide 图标与 Feather 归属", style = MaterialTheme.typography.titleMedium)
                        Text(docs[3], style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomSettingsSheet(
    configuration: CustomConfiguration,
    providerBusy: Boolean,
    generating: Boolean,
    onSave: suspend (CustomConfiguration) -> Boolean,
    customConversations: List<Conversation>,
    background: Bitmap?,
    onSaveBackground: suspend (Bitmap?) -> Boolean,
    showHistoryExportOptions: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var personaDraft by remember(configuration.persona) { mutableStateOf(configuration.persona) }
    var savingPersona by remember { mutableStateOf(false) }
    var personaSaveFailed by remember { mutableStateOf(false) }
    val busy = providerBusy || savingPersona || generating
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        containerColor = colors.surface,
        dragHandle = null
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.87f).padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("自定义设置", style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = onDismiss) {
                    Icon(painterResource(R.drawable.lucide_x), contentDescription = "关闭自定义设置")
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .imePadding().padding(top = 12.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("聊天背景", style = MaterialTheme.typography.titleMedium)
                Text("仅应用于自定义模式会话，侧栏不受影响。", style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
                ChatBackgroundEditor(background, onSaveBackground, enabled = !busy)
                SettingsDivider()
                Text("自定义人格", style = MaterialTheme.typography.titleMedium)
                Text("仅在自定义模式生效。留空时不发送额外的人格指令。", style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
                OutlinedTextField(
                    value = personaDraft,
                    onValueChange = { personaDraft = it; personaSaveFailed = false },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    placeholder = { Text("填写希望模型遵循的回复语气与表达偏好…") },
                    minLines = 3,
                    maxLines = 7,
                    shape = RoundedCornerShape(20.dp)
                )
                Button(
                    onClick = {
                        savingPersona = true
                        personaSaveFailed = false
                        scope.launch {
                            try {
                                personaSaveFailed = !onSave(configuration.copy(persona = personaDraft.trim()))
                            } finally {
                                savingPersona = false
                            }
                        }
                    },
                    enabled = !busy && personaDraft.trim() != configuration.persona
                ) { Text("保存人格") }
                if (personaSaveFailed) Text("人格保存失败，请重试。", color = colors.error)
                SettingsDivider()
                OutlinedButton(enabled = !generating && customConversations.isNotEmpty(),
                    onClick = showHistoryExportOptions) { Text("导出自定义历史") }
            }
        }
    }
}

@Composable
private fun ChatBackgroundEditor(
    background: Bitmap?,
    onSave: suspend (Bitmap?) -> Boolean,
    enabled: Boolean
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            busy = true
            error = null
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    runCatching {
                        decodeCropSource(context, uri)
                            ?: throw IOException("无法读取所选图片")
                    }
                }
                loaded.onSuccess {
                    source = it
                    offset = Offset.Zero
                    zoom = 1f
                }.onFailure { error = "无法读取图片，请换一张再试。" }
                busy = false
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (background != null) {
            Image(background.asImageBitmap(), null, Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(14.dp)),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        } else Text("尚未设置聊天背景", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = enabled && !busy, onClick = { picker.launch("image/*") }) { Text("选择背景图片") }
            if (background != null) TextButton(enabled = enabled && !busy, onClick = {
                busy = true
                scope.launch {
                    val saved = onSave(null)
                    if (!saved) error = "无法删除背景设置，请重试。"
                    busy = false
                }
            }) { Text("恢复默认") }
        }
        error?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodySmall) }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    val image = source
    if (image != null) {
        Dialog(onDismissRequest = { if (!busy) source = null }) {
            Surface(shape = RoundedCornerShape(24.dp), color = colors.surface) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("裁剪聊天背景", style = MaterialTheme.typography.titleLarge)
                    Canvas(
                        Modifier.fillMaxWidth().aspectRatio(9f / 16f).clip(RoundedCornerShape(14.dp))
                            .pointerInput(image, zoom) {
                                detectDragGestures { change, drag ->
                                    change.consume()
                                    offset = clampCropPan(image, zoom, offset + Offset(drag.x / size.width.coerceAtLeast(1), drag.y / size.height.coerceAtLeast(1)))
                                }
                            }
                    ) {
                        drawBackgroundCrop(drawContext.canvas.nativeCanvas, image, zoom, offset, size.width, size.height)
                        drawRect(Color.White.copy(alpha = 0.9f), style = Stroke(2.dp.toPx()))
                    }
                    Text("拖动图片调整位置，再用滑块缩放。裁剪比例固定为 9:16。",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Slider(value = zoom, enabled = !busy, onValueChange = {
                        zoom = it
                        offset = clampCropPan(image, zoom, offset)
                    }, valueRange = 1f..3f)
                    error?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodySmall) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(enabled = !busy, onClick = { source = null }) { Text("取消") }
                        Button(enabled = !busy, onClick = {
                            busy = true
                            scope.launch {
                                val cropped = withContext(Dispatchers.Default) {
                                    runCatching { cropBackground(image, zoom, offset) }
                                }
                                cropped.onSuccess { bitmap ->
                                    val saved = onSave(bitmap)
                                    if (saved) source = null else error = "背景保存失败，请检查存储空间。"
                                }.onFailure { error = "图片裁剪失败，请重新选择。" }
                                busy = false
                            }
                        }) { Text("保存背景") }
                    }
                }
            }
        }
    }
}

private fun decodeCropSource(context: android.content.Context, uri: android.net.Uri): Bitmap? {
    val edge = 2048
    val resolver = context.contentResolver
    if (android.os.Build.VERSION.SDK_INT >= 28) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val scale = (edge.toFloat() / maxOf(info.size.width, info.size.height)).coerceAtMost(1f)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1),
                (info.size.height * scale).toInt().coerceAtLeast(1))
        }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > edge) options.inSampleSize *= 2
    options.inJustDecodeBounds = false
    return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
}

private fun cropPanLimits(source: Bitmap, zoom: Float): Offset {
    val scale = maxOf(540f / source.width, 960f / source.height) * zoom
    return Offset((source.width * scale / 540f - 1f).coerceAtLeast(0f) / 2,
        (source.height * scale / 960f - 1f).coerceAtLeast(0f) / 2)
}

private fun clampCropPan(source: Bitmap, zoom: Float, offset: Offset): Offset {
    val limit = cropPanLimits(source, zoom)
    return Offset(offset.x.coerceIn(-limit.x, limit.x), offset.y.coerceIn(-limit.y, limit.y))
}

private fun drawBackgroundCrop(canvas: AndroidCanvas, source: Bitmap, zoom: Float, offset: Offset, width: Float, height: Float) {
    val limit = cropPanLimits(source, zoom)
    val pan = clampCropPan(source, zoom, offset)
    val target = RectF((pan.x - limit.x) * width, (pan.y - limit.y) * height,
        (1 + pan.x + limit.x) * width, (1 + pan.y + limit.y) * height)
    canvas.drawBitmap(source, null, target, Paint(Paint.FILTER_BITMAP_FLAG))
}

private fun cropBackground(source: Bitmap, zoom: Float, offset: Offset): Bitmap =
    Bitmap.createBitmap(540, 960, Bitmap.Config.ARGB_8888).also {
        drawBackgroundCrop(AndroidCanvas(it), source, zoom, offset, 540f, 960f)
    }

@Composable
private fun ThemeOption(
    label: String,
    icon: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier.heightIn(min = 92.dp).semantics { role = Role.RadioButton },
        shape = RoundedCornerShape(18.dp),
        color = if (selected) colors.surfaceContainer else colors.surface,
        border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun <T> SettingsChoiceRow(
    title: String,
    value: T,
    options: List<T>,
    onSelect: (T) -> Unit,
    description: String? = null,
    label: (T) -> String
) {
    var expanded by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            description?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        Box(Modifier.widthIn(max = 190.dp)) {
            Surface(
                onClick = { expanded = true },
                modifier = Modifier.semantics {
                    contentDescription = title
                    stateDescription = label(value)
                },
                shape = RoundedCornerShape(50),
                color = colors.surfaceContainer
            ) {
                Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(label(value), modifier = Modifier.widthIn(max = 132.dp), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Icon(painterResource(R.drawable.lucide_chevron_down), contentDescription = null,
                        modifier = Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    val selected = option == value
                    DropdownMenuItem(
                        text = { Text(label(option), color = if (selected) colors.primary else colors.onSurface) },
                        onClick = {
                            expanded = false
                            if (!selected) onSelect(option)
                        },
                        modifier = Modifier.semantics { stateDescription = if (selected) "已选择" else "未选择" }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
}

@Composable
private fun SettingsTabButton(
    label: String,
    icon: Int,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val accent = Color(0xFF4D6DF8)
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier.heightIn(min = 40.dp).semantics { role = Role.RadioButton },
        shape = RoundedCornerShape(50),
        color = if (selected) Color(0xFFE9EEFF) else colors.surface,
        border = BorderStroke(1.dp, if (selected) Color(0xFF3455D1) else colors.outlineVariant)
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(icon), null, Modifier.size(16.dp),
                tint = if (selected) accent else colors.onSurfaceVariant)
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                color = if (selected) accent else colors.onSurface)
        }
    }
}

private enum class SettingsTab(val label: String, val icon: Int) {
    GENERAL("通用设置", R.drawable.lucide_settings),
    DATA("数据管理", R.drawable.lucide_database),
    USER("用户设置", R.drawable.lucide_user_round)
}

@Composable
private fun UserProfileEditor(profile: UserProfile, onSave: suspend (UserProfile) -> Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember(profile) { mutableStateOf(profile.name) }
    var avatar by remember(profile) { mutableStateOf<Bitmap?>(profile.avatar) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            busy = true
            status = null
            scope.launch {
                try {
                    avatar = withContext(Dispatchers.IO) { readUserAvatar(context, uri) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    status = "无法读取这张图片，请换一张。"
                } finally {
                    busy = false
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        UserAvatar(avatar, Modifier.size(56.dp))
        TextButton(enabled = !busy, onClick = {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }) { Text("更换头像") }
        if (avatar != null) TextButton(enabled = !busy, onClick = { avatar = null; status = null }) { Text("恢复默认") }
    }
    OutlinedTextField(value = name, onValueChange = { name = it; status = null },
        modifier = Modifier.fillMaxWidth(), label = { Text("你的名字") },
        placeholder = { Text("朝汐用户") }, enabled = !busy, singleLine = true)
    Text("随聊天请求放给大模型", style = MaterialTheme.typography.bodySmall)
    Button(enabled = !busy && (name.trim() != profile.name || avatar !== profile.avatar), onClick = {
        busy = true
        scope.launch {
            try {
                status = if (onSave(UserProfile(name.trim(), avatar))) "已保存" else "保存失败，请重试。"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status = "保存失败，请重试。"
            } finally {
                busy = false
            }
        }
    }) { Text("保存") }
    status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}