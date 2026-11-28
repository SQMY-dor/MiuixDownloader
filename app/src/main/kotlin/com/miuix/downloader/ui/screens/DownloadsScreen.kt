package com.miuix.downloader.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.miuix.downloader.model.DownloadStatus
import com.miuix.downloader.model.DownloadTask
import com.miuix.downloader.ui.DownloadFilter
import com.miuix.downloader.ui.components.DownloadTaskCard
import com.miuix.downloader.util.FormatUtils
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.icon.extended.Pause
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
fun DownloadsScreen(
    allTasks: List<DownloadTask>,
    filteredTasks: List<DownloadTask>,
    selectedFilter: DownloadFilter,
    defaultThreadCount: Int,
    defaultUserAgent: String,
    bottomBarPadding: PaddingValues,
    onSelectFilter: (DownloadFilter) -> Unit,
    onOpenNewDownload: () -> Unit,
    onTaskClick: (DownloadTask) -> Unit,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onDeleteRequest: (DownloadTask) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onClearCompleted: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val colorScheme = MiuixTheme.colorScheme

    val activeTasks = allTasks.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PROBING }
    val pausedOrFailedCount = allTasks.count { it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED }
    val completedCount = allTasks.count { it.status == DownloadStatus.COMPLETED }
    val totalSpeed = activeTasks.sumOf { it.speedBytesPerSec }
    val totalActiveThreads = activeTasks.sumOf { it.activeThreads }

    val subtitle = when {
        activeTasks.isNotEmpty() -> "${activeTasks.size} 个下载中 · ${FormatUtils.formatSpeed(totalSpeed)}"
        allTasks.isNotEmpty() -> "共 ${allTasks.size} 个任务 · 默认 ${defaultThreadCount} 线程"
        else -> "默认 ${defaultThreadCount} 线程 · ${defaultUserAgent.substringBefore(' ')}"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = "下载",
                subtitle = subtitle,
                scrollBehavior = scrollBehavior,
                actions = {
                    if (activeTasks.isNotEmpty()) {
                        IconButton(
                            onClick = onPauseAll,
                            modifier = Modifier.padding(end = 6.dp),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Pause,
                                contentDescription = "全部暂停",
                                tint = colorScheme.onSurface,
                            )
                        }
                    } else if (pausedOrFailedCount > 0) {
                        IconButton(
                            onClick = onResumeAll,
                            modifier = Modifier.padding(end = 6.dp),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Play,
                                contentDescription = "全部继续",
                                tint = colorScheme.onSurface,
                            )
                        }
                    }

                    if (completedCount > 0 && selectedFilter == DownloadFilter.COMPLETED) {
                        IconButton(
                            onClick = onClearCompleted,
                            modifier = Modifier.padding(end = 10.dp),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Delete,
                                contentDescription = "清理已完成记录",
                                tint = colorScheme.onSurface,
                            )
                        }
                    }
                },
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
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = bottomBarPadding.calculateBottomPadding() + 92.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Filter TabRow
            item(key = "filter_tabs") {
                val tabs = DownloadFilter.entries.map { filter ->
                    val count = when (filter) {
                        DownloadFilter.ALL -> allTasks.size
                        DownloadFilter.ACTIVE -> allTasks.count { it.status != DownloadStatus.COMPLETED }
                        DownloadFilter.COMPLETED -> completedCount
                    }
                    if (count > 0) "${filter.label} ($count)" else filter.label
                }
                TabRow(
                    tabs = tabs,
                    selectedTabIndex = selectedFilter.ordinal,
                    onTabSelected = { index ->
                        onSelectFilter(DownloadFilter.entries[index])
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                )
            }

            // Live Aggregate Telemetry Banner when downloading
            if (activeTasks.isNotEmpty()) {
                item(key = "telemetry_banner") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "实时总速度",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = FormatUtils.formatSpeed(totalSpeed),
                                    style = MiuixTheme.textStyles.title3,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary,
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                StatMiniColumn(
                                    label = "活跃线程",
                                    value = "$totalActiveThreads",
                                )
                                StatMiniColumn(
                                    label = "进行中",
                                    value = "${activeTasks.size}",
                                )
                            }
                        }
                    }
                }
            }

            if (filteredTasks.isEmpty()) {
                item(key = "empty_state") {
                    EmptyDownloadsCard(
                        filter = selectedFilter,
                        defaultThreadCount = defaultThreadCount,
                        defaultUserAgent = defaultUserAgent,
                        onOpenNewDownload = onOpenNewDownload,
                    )
                }
            } else {
                items(
                    items = filteredTasks,
                    key = { it.id },
                ) { task ->
                    DownloadTaskCard(
                        task = task,
                        onCardClick = { onTaskClick(task) },
                        onPause = { onPauseTask(task.id) },
                        onResume = { onResumeTask(task.id) },
                        onOpenFile = { onOpenFile(task.savePath) },
                        onDeleteRequest = { onDeleteRequest(task) },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatMiniColumn(
    label: String,
    value: String,
) {
    val colorScheme = MiuixTheme.colorScheme
    Column(horizontalAlignment = Alignment.End) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.headline1,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurfaceContainer,
        )
    }
}

@Composable
private fun EmptyDownloadsCard(
    filter: DownloadFilter,
    defaultThreadCount: Int,
    defaultUserAgent: String,
    onOpenNewDownload: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        insideMargin = PaddingValues(horizontal = 24.dp, vertical = 32.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colorScheme.primaryContainer.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MiuixIcons.Download,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(32.dp),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = when (filter) {
                    DownloadFilter.ALL -> "暂无下载任务"
                    DownloadFilter.ACTIVE -> "当前没有正在进行的任务"
                    DownloadFilter.COMPLETED -> "暂无已完成的下载"
                },
                style = MiuixTheme.textStyles.title4,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceContainer,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "输入直链 URL 即可多线程分段高速下载\n当前默认 $defaultThreadCount 线程 · UA: $defaultUserAgent",
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )

            Spacer(modifier = Modifier.height(20.dp))

            TextButton(
                text = "新建 URL 下载",
                onClick = onOpenNewDownload,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                insideMargin = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
            )
        }
    }
}
