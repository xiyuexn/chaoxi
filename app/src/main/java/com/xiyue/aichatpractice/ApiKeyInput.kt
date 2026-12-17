package com.xiyue.aichatpractice

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy

@Composable
internal fun ApiKeyInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = "点击填写 API Key"
) {
    var showKeyboard by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    Surface(
        onClick = {
            focusManager.clearFocus(force = true)
            showKeyboard = true
        },
        modifier = modifier.heightIn(min = 56.dp).semantics { contentDescription = "使用安全键盘填写 API Key" },
        enabled = enabled,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(28.dp)
    ) {
        Box(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), contentAlignment = Alignment.CenterStart) {
            Text(if (value.isEmpty()) placeholder else "••••••••", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (showKeyboard && enabled) {
        ApiKeyKeyboard(value, onDismiss = { showKeyboard = false }, onConfirm = {
            onValueChange(it)
            showKeyboard = false
        })
    }
}

@Composable
private fun ApiKeyKeyboard(value: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var draft by remember { mutableStateOf(value) }
    var symbols by remember { mutableStateOf(false) }
    var uppercase by remember { mutableStateOf(false) }
    var pasteError by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val rows = if (symbols) {
        listOf("!@#\$%^&*()", "-_=+[]{}|\\", "`:;\"'<>,.?", "~/")
    } else {
        listOf("1234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm")
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("API Key 安全键盘", style = MaterialTheme.typography.titleLarge)
                Text(if (draft.isEmpty()) "尚未输入" else "•••••••• · ${draft.length} 个字符",
                    modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                rows.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)) {
                        row.forEach { char ->
                            val key = if (uppercase && !symbols) char.uppercaseChar() else char
                            Surface(
                                onClick = { draft += key; pasteError = false },
                                enabled = draft.length < MAX_KEY_LENGTH,
                                modifier = Modifier.weight(1f, fill = true).height(44.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) { Text(key.toString()) }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { symbols = !symbols }) { Text(if (symbols) "字母" else "符号") }
                    TextButton(onClick = { uppercase = !uppercase }, enabled = !symbols) { Text(if (uppercase) "小写" else "大写") }
                    TextButton(onClick = { draft = draft.dropLast(1); pasteError = false }, enabled = draft.isNotEmpty()) { Text("退格") }
                    TextButton(onClick = { draft = ""; pasteError = false }, enabled = draft.isNotEmpty()) { Text("清空") }
                }
                if (pasteError) Text("剪贴板中没有可用密钥。", color = MaterialTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = {
                        val text = clipboard.getText()?.text.orEmpty().trim()
                        pasteError = text.isEmpty() || text.length > MAX_KEY_LENGTH || text.any { it !in '!'..'~' }
                        if (!pasteError) draft = text
                    }) { Text("粘贴") }
                    Row {
                        TextButton(onClick = onDismiss) { Text("取消") }
                        Button(onClick = { onConfirm(draft) }) { Text("完成") }
                    }
                }
            }
        }
    }
}

private const val MAX_KEY_LENGTH = 4096
