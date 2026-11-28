package com.miuix.downloader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.miuix.downloader.BuildConfig
import com.miuix.downloader.model.AppSettings
import com.miuix.downloader.model.DownloadDefaults
import com.miuix.downloader.model.ThemeModeOption
import com.miuix.downloader.model.UserAgentPreset
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.utils.overScrollVertical
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: AppSettings,
    downloadDirectoryPath: String,
    bottomBarPadding: PaddingValues,
    onUpdateDefaultThreadCount: (Int) -> Unit,
    onUpdateDefaultUserAgent: (String) -> Unit,
    onResetUserAgentToAria2: () -> Unit,
    onUpdateMaxConcurrentTasks: (Int) -> Unit,
    onUpdateAutoDetectClipboard: (Boolean) -> Unit,
    onUpdateThemeMode: (ThemeModeOption) -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    var showCustomUaDialog by remember { mutableStateOf(false) }
    var draftUa by remember { mutableStateOf(settings.defaultUserAgent) }

    val uaPresetItems = remember {
        UserAgentPreset.entries.map { it.displayName } + "自定义"
    }
    val selectedUaIndex = UserAgentPreset.indexOfOrCustom(settings.defaultUserAgent)
    val themeItems = remember { ThemeModeOption.entries.map { it.displayName } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = "设置",
                subtitle = "多线程引擎与 Miuix 外观配置",
                scrollBehavior = scrollBehavior,
            )
        },
        popupHost = {},
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .overScrollVertical(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 6.dp,
                bottom = bottomBarPadding.calculateBottomPadding() + 28.dp,
                start = 12.dp,
                end = 12.dp,
            ),
        ) {
            item(key = "section_engine") {
                SmallTitle(text = "下载引擎")
                Card(modifier = Modifier.fillMaxWidth()) {
                    SliderPreference(
                        value = settings.defaultThreadCount.toFloat(),
                        onValueChange = { raw ->
                            onUpdateDefaultThreadCount(
                                raw.roundToInt().coerceIn(
                                    DownloadDefaults.MIN_THREAD_COUNT,
                                    DownloadDefaults.MAX_THREAD_COUNT,
                                ),
                            )
                        },
                        title = "默认线程数",
                        summary = "新建任务时默认并发分段数（1 - 32 线程）",
                        valueText = "${settings.defaultThreadCount} 线程",
                        valueRange = DownloadDefaults.MIN_THREAD_COUNT.toFloat()..DownloadDefaults.MAX_THREAD_COUNT.toFloat(),
                        steps = DownloadDefaults.MAX_THREAD_COUNT - DownloadDefaults.MIN_THREAD_COUNT - 1,
                    )

                    SliderPreference(
                        value = settings.maxConcurrentTasks.toFloat(),
                        onValueChange = { raw ->
                            onUpdateMaxConcurrentTasks(
                                raw.roundToInt().coerceIn(
                                    DownloadDefaults.MIN_CONCURRENT_TASKS,
                                    DownloadDefaults.MAX_CONCURRENT_TASKS,
                                ),
                            )
                        },
                        title = "同时下载任务上限",
                        summary = "超出上限的任务将自动进入队列排队",
                        valueText = "${settings.maxConcurrentTasks} 个",
                        valueRange = DownloadDefaults.MIN_CONCURRENT_TASKS.toFloat()..DownloadDefaults.MAX_CONCURRENT_TASKS.toFloat(),
                        steps = DownloadDefaults.MAX_CONCURRENT_TASKS - DownloadDefaults.MIN_CONCURRENT_TASKS - 1,
                    )
                }
            }

            item(key = "section_network") {
                Spacer(modifier = Modifier.height(6.dp))
                SmallTitle(text = "User-Agent 与网络")
                Card(modifier = Modifier.fillMaxWidth()) {
                    OverlayDropdownPreference(
                        items = uaPresetItems,
                        selectedIndex = selectedUaIndex,
                        title = "User-Agent 预设",
                        summary = "默认使用 aria2 User-Agent 以获得更稳定的直链下载兼容性",
                        onSelectedIndexChange = { index ->
                            if (index < UserAgentPreset.entries.size) {
                                onUpdateDefaultUserAgent(UserAgentPreset.entries[index].value)
                            } else {
                                draftUa = settings.defaultUserAgent
                                showCustomUaDialog = true
                            }
                        },
                    )

                    ArrowPreference(
                        title = "自定义 User-Agent",
                        summary = settings.defaultUserAgent,
                        onClick = {
                            draftUa = settings.defaultUserAgent
                            showCustomUaDialog = true
                        },
                    )
                }
            }

            item(key = "section_ux") {
                Spacer(modifier = Modifier.height(6.dp))
                SmallTitle(text = "界面与交互")
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        checked = settings.autoDetectClipboard,
                        onCheckedChange = onUpdateAutoDetectClipboard,
                        title = "自动识别剪贴板链接",
                        summary = "打开新建下载窗口时自动填入剪贴板中的 HTTP/HTTPS 链接",
                    )

                    OverlayDropdownPreference(
                        items = themeItems,
                        selectedIndex = settings.themeMode.ordinal,
                        title = "主题外观",
                        summary = "支持浅色、深色、跟随系统及 Monet 动态取色",
                        onSelectedIndexChange = { idx ->
                            onUpdateThemeMode(ThemeModeOption.entries[idx])
                        },
                    )
                }
            }

            item(key = "section_storage") {
                Spacer(modifier = Modifier.height(6.dp))
                SmallTitle(text = "存储与关于")
                Card(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "默认保存目录",
                        summary = "$downloadDirectoryPath\n（完成后同步导出至系统 Download/AriaFlow）",
                        enabled = false,
                    )

                    ArrowPreference(
                        title = "AriaFlow 多线程下载器",
                        summary = "v${BuildConfig.VERSION_NAME} · Miuix UI/UX · OkHttp Range 引擎",
                        enabled = false,
                    )
                }
            }
        }
    }

    OverlayDialog(
        show = showCustomUaDialog,
        title = "自定义 User-Agent",
        summary = "留空或点击重置将恢复默认的 ${DownloadDefaults.ARIA2_USER_AGENT}",
        onDismissRequest = { showCustomUaDialog = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            TextField(
                value = draftUa,
                onValueChange = { draftUa = it },
                label = DownloadDefaults.ARIA2_USER_AGENT,
                useLabelAsPlaceholder = true,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    text = "恢复 aria2",
                    onClick = {
                        onResetUserAgentToAria2()
                        showCustomUaDialog = false
                    },
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(vertical = 12.dp),
                )
                TextButton(
                    text = "保存",
                    onClick = {
                        onUpdateDefaultUserAgent(draftUa)
                        showCustomUaDialog = false
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                    insideMargin = PaddingValues(vertical = 12.dp),
                )
            }
        }
    }
}
