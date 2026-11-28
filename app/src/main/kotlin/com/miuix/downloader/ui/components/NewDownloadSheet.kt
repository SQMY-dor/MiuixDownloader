package com.miuix.downloader.ui.components

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.miuix.downloader.model.DownloadDefaults
import com.miuix.downloader.model.UserAgentPreset
import com.miuix.downloader.util.FormatUtils
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Clear
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Paste
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private val THREAD_PRESETS = listOf(1, 4, 8, 16, 32)

@Composable
fun NewDownloadSheet(
    show: Boolean,
    initialUrl: String,
    defaultThreadCount: Int,
    defaultUserAgent: String,
    autoDetectClipboard: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (url: String, customFileName: String?, threadCount: Int, userAgent: String) -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = MiuixTheme.colorScheme

    fun readClipboardText(): String {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        return manager?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
    }

    var url by remember { mutableStateOf("") }
    var customFileName by remember { mutableStateOf("") }
    var threadCount by remember { mutableIntStateOf(defaultThreadCount) }
    var userAgent by remember { mutableStateOf(defaultUserAgent) }
    var urlError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(show, initialUrl) {
        if (show) {
            threadCount = defaultThreadCount.coerceIn(
                DownloadDefaults.MIN_THREAD_COUNT,
                DownloadDefaults.MAX_THREAD_COUNT,
            )
            userAgent = defaultUserAgent.ifBlank { DownloadDefaults.ARIA2_USER_AGENT }
            customFileName = ""
            urlError = null

            val resolvedInitial = initialUrl.trim().ifBlank {
                if (autoDetectClipboard) {
                    FormatUtils.extractHttpUrl(readClipboardText()).orEmpty()
                } else {
                    ""
                }
            }
            url = resolvedInitial
        }
    }

    val isUrlValid = FormatUtils.isValidHttpUrl(url)
    val autoFileNameHint = remember(url) {
        if (FormatUtils.isValidHttpUrl(url)) {
            FormatUtils.extractFileNameFromUrl(url)
        } else {
            "留空则自动解析文件名"
        }
    }

    OverlayBottomSheet(
        show = show,
        title = "新建下载任务",
        startAction = {
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = MiuixIcons.Close,
                    contentDescription = "关闭",
                    tint = colorScheme.onSurface,
                )
            }
        },
        endAction = {
            IconButton(
                enabled = isUrlValid,
                onClick = {
                    if (isUrlValid) {
                        onConfirm(
                            url.trim(),
                            customFileName.trim().ifBlank { null },
                            threadCount,
                            userAgent.trim().ifBlank { DownloadDefaults.ARIA2_USER_AGENT },
                        )
                    } else {
                        urlError = "请输入有效的 http:// 或 https:// 链接"
                    }
                },
            ) {
                Icon(
                    imageVector = MiuixIcons.Ok,
                    contentDescription = "确认下载",
                    tint = if (isUrlValid) colorScheme.primary else colorScheme.disabledOnSurface,
                )
            }
        },
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // URL Input
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "下载链接 (URL)",
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurfaceVariantSummary,
                )

                TextField(
                    value = url,
                    onValueChange = {
                        url = it
                        urlError = null
                    },
                    label = "https://example.com/file.zip",
                    useLabelAsPlaceholder = true,
                    maxLines = 3,
                    trailingIcon = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 6.dp),
                        ) {
                            if (url.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        url = ""
                                        urlError = null
                                    },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Clear,
                                        contentDescription = "清空",
                                        tint = colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    val pasted = readClipboardText()
                                    val extracted = FormatUtils.extractHttpUrl(pasted) ?: pasted.trim()
                                    if (extracted.isNotBlank()) {
                                        url = extracted
                                        urlError = null
                                    }
                                },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Paste,
                                    contentDescription = "粘贴链接",
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (urlError != null) {
                    Text(
                        text = urlError!!,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.error,
                    )
                }
            }

            // Custom Filename (Optional)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "文件名（可选）",
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                TextField(
                    value = customFileName,
                    onValueChange = { customFileName = it },
                    label = autoFileNameHint,
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // Thread Count Slider + Quick Chips
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colorScheme.secondaryContainer.copy(alpha = 0.65f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "并发线程数",
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceContainer,
                    )
                    Text(
                        text = "$threadCount 线程",
                        style = MiuixTheme.textStyles.headline1,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primary,
                    )
                }

                Slider(
                    value = threadCount.toFloat(),
                    onValueChange = { raw ->
                        threadCount = raw.roundToInt().coerceIn(
                            DownloadDefaults.MIN_THREAD_COUNT,
                            DownloadDefaults.MAX_THREAD_COUNT,
                        )
                    },
                    valueRange = DownloadDefaults.MIN_THREAD_COUNT.toFloat()..DownloadDefaults.MAX_THREAD_COUNT.toFloat(),
                    steps = DownloadDefaults.MAX_THREAD_COUNT - DownloadDefaults.MIN_THREAD_COUNT - 1,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    THREAD_PRESETS.forEach { preset ->
                        val selected = threadCount == preset
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) colorScheme.primary else colorScheme.surfaceContainer,
                                )
                                .clickable { threadCount = preset }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${preset}线程",
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) colorScheme.onPrimary else colorScheme.onSurfaceContainer,
                            )
                        }
                    }
                }
            }

            // User-Agent Section (Default aria2)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "User-Agent（默认 aria2）",
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    if (userAgent != DownloadDefaults.ARIA2_USER_AGENT) {
                        Text(
                            text = "恢复 aria2",
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { userAgent = DownloadDefaults.ARIA2_USER_AGENT }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val quickPresets = listOf(
                        "aria2" to UserAgentPreset.ARIA2_137.value,
                        "Chrome" to UserAgentPreset.CHROME.value,
                        "curl" to UserAgentPreset.CURL.value,
                    )
                    quickPresets.forEach { (label, uaVal) ->
                        val selected = userAgent == uaVal
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) colorScheme.primary else colorScheme.secondaryContainer,
                                )
                                .clickable { userAgent = uaVal }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) colorScheme.onPrimary else colorScheme.onSurfaceContainer,
                            )
                        }
                    }
                }

                TextField(
                    value = userAgent,
                    onValueChange = { userAgent = it },
                    label = DownloadDefaults.ARIA2_USER_AGENT,
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Primary Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(vertical = 14.dp),
                )
                TextButton(
                    text = "开始下载",
                    onClick = {
                        if (isUrlValid) {
                            onConfirm(
                                url.trim(),
                                customFileName.trim().ifBlank { null },
                                threadCount,
                                userAgent.trim().ifBlank { DownloadDefaults.ARIA2_USER_AGENT },
                            )
                        } else {
                            urlError = "请输入有效的 http:// 或 https:// 链接"
                        }
                    },
                    enabled = isUrlValid,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1.4f),
                    insideMargin = PaddingValues(vertical = 14.dp),
                )
            }
        }
    }
}
