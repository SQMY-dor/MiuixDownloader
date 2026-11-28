package com.miuix.downloader.ui.components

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.miuix.downloader.engine.MultiThreadDownloader
import com.miuix.downloader.model.DownloadDefaults
import com.miuix.downloader.model.DownloadSegment
import com.miuix.downloader.model.DownloadStatus
import com.miuix.downloader.model.DownloadTask
import com.miuix.downloader.model.SegmentState
import com.miuix.downloader.util.FormatUtils
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun TaskDetailSheet(
    task: DownloadTask?,
    onDismiss: () -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onUpdateThreads: (String, Int) -> Unit,
    onCopyUrl: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onShareFile: (String) -> Unit,
    onDeleteRequest: (DownloadTask) -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    var draftThreads by remember(task?.id) {
        mutableIntStateOf(task?.threadCount ?: DownloadDefaults.DEFAULT_THREAD_COUNT)
    }

    LaunchedEffect(task?.threadCount) {
        if (task != null) {
            draftThreads = task.threadCount
        }
    }

    OverlayBottomSheet(
        show = task != null,
        title = "任务详情",
        startAction = {
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = MiuixIcons.Close,
                    contentDescription = "关闭",
                    tint = colorScheme.onSurface,
                )
            }
        },
        onDismissRequest = onDismiss,
    ) {
        if (task != null) {
            val displayName = if (task.fileName == MultiThreadDownloader.PENDING_FILENAME) {
                FormatUtils.extractFileNameFromUrl(task.url)
            } else {
                task.fileName
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header Summary Box
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colorScheme.secondaryContainer.copy(alpha = 0.65f))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = displayName,
                        style = MiuixTheme.textStyles.headline1,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    LinearProgressIndicator(
                        progress = if (task.status == DownloadStatus.COMPLETED) 1f else task.progress,
                        height = 6.dp,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val progressText = if (task.totalBytes > 0L) {
                            "${FormatUtils.formatBytes(task.downloadedBytes)} / ${FormatUtils.formatBytes(task.totalBytes)}"
                        } else {
                            FormatUtils.formatBytes(task.downloadedBytes)
                        }
                        Text(
                            text = progressText,
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                        val speedLabel = when (task.status) {
                            DownloadStatus.DOWNLOADING -> "${FormatUtils.formatSpeed(task.speedBytesPerSec)} · 剩余 ${FormatUtils.formatEta(task.etaSeconds)}"
                            DownloadStatus.COMPLETED -> "已完成"
                            DownloadStatus.PAUSED -> "已暂停"
                            DownloadStatus.FAILED -> "下载失败"
                            DownloadStatus.PROBING -> "探测元数据..."
                            DownloadStatus.QUEUED -> "等待中"
                        }
                        Text(
                            text = speedLabel,
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.primary,
                        )
                    }

                    if (!task.errorMessage.isNullOrBlank()) {
                        Text(
                            text = "错误原因：${task.errorMessage}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.error,
                        )
                    }
                }

                // Live Thread Adjustment (for unfinished tasks)
                if (task.status != DownloadStatus.COMPLETED) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colorScheme.secondaryContainer.copy(alpha = 0.65f))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "调整此任务线程数",
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurfaceContainer,
                            )
                            Text(
                                text = "$draftThreads 线程",
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.primary,
                            )
                        }

                        Slider(
                            value = draftThreads.toFloat(),
                            onValueChange = {
                                draftThreads = it.roundToInt().coerceIn(
                                    DownloadDefaults.MIN_THREAD_COUNT,
                                    DownloadDefaults.MAX_THREAD_COUNT,
                                )
                            },
                            valueRange = DownloadDefaults.MIN_THREAD_COUNT.toFloat()..DownloadDefaults.MAX_THREAD_COUNT.toFloat(),
                            steps = DownloadDefaults.MAX_THREAD_COUNT - DownloadDefaults.MIN_THREAD_COUNT - 1,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (draftThreads != task.threadCount) {
                            TextButton(
                                text = "应用 $draftThreads 线程并重新调度",
                                onClick = { onUpdateThreads(task.id, draftThreads) },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                modifier = Modifier.fillMaxWidth(),
                                insideMargin = PaddingValues(vertical = 10.dp),
                            )
                        }
                    }
                }

                // Per-Segment Live Progress Section
                if (task.segments.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colorScheme.secondaryContainer.copy(alpha = 0.65f))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "线程分片进度 (${task.segments.size} 个分片)",
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurfaceContainer,
                            )
                            val doneCount = task.segments.count { it.isDone || it.state == SegmentState.COMPLETED }
                            Text(
                                text = "$doneCount / ${task.segments.size} 完成",
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }

                        task.segments.forEach { segment ->
                            SegmentRow(segment = segment)
                        }
                    }
                }

                // Request & File Metadata
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colorScheme.secondaryContainer.copy(alpha = 0.65f))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DetailInfoRow(
                        label = "下载链接",
                        value = task.url,
                        trailingAction = {
                            Icon(
                                imageVector = MiuixIcons.Copy,
                                contentDescription = "复制链接",
                                tint = colorScheme.primary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { onCopyUrl(task.url) },
                            )
                        },
                    )
                    HorizontalDivider()
                    DetailInfoRow(label = "User-Agent", value = task.userAgent)
                    HorizontalDivider()
                    DetailInfoRow(
                        label = "并发模式",
                        value = if (task.supportsRange) {
                            "支持 HTTP Range 多线程分段 (${task.threadCount} 线程)"
                        } else {
                            "服务器不支持 Range，使用单流模式"
                        },
                    )
                    HorizontalDivider()
                    DetailInfoRow(label = "本地路径", value = task.savePath)
                }

                // Bottom Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (task.status == DownloadStatus.COMPLETED) {
                        TextButton(
                            text = "打开文件",
                            onClick = { onOpenFile(task.savePath) },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f),
                            insideMargin = PaddingValues(vertical = 12.dp),
                        )
                        TextButton(
                            text = "分享",
                            onClick = { onShareFile(task.savePath) },
                            modifier = Modifier.weight(0.8f),
                            insideMargin = PaddingValues(vertical = 12.dp),
                        )
                    } else if (task.isActive) {
                        TextButton(
                            text = "暂停下载",
                            onClick = { onPause(task.id) },
                            modifier = Modifier.weight(1f),
                            insideMargin = PaddingValues(vertical = 12.dp),
                        )
                    } else {
                        TextButton(
                            text = if (task.status == DownloadStatus.FAILED) "重新下载" else "继续下载",
                            onClick = { onResume(task.id) },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f),
                            insideMargin = PaddingValues(vertical = 12.dp),
                        )
                    }

                    TextButton(
                        text = "删除",
                        onClick = { onDeleteRequest(task) },
                        colors = ButtonDefaults.textButtonColors(
                            color = colorScheme.errorContainer,
                            textColor = colorScheme.error,
                        ),
                        modifier = Modifier.weight(0.7f),
                        insideMargin = PaddingValues(vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentRow(segment: DownloadSegment) {
    val colorScheme = MiuixTheme.colorScheme
    val tint = when (segment.state) {
        SegmentState.RUNNING -> colorScheme.primary
        SegmentState.COMPLETED -> Color(0xFF2E9E5B)
        SegmentState.ERROR -> colorScheme.error
        SegmentState.PAUSED, SegmentState.PENDING -> colorScheme.onSurfaceVariantSummary
    }
    val stateLabel = when (segment.state) {
        SegmentState.RUNNING -> "运行中"
        SegmentState.COMPLETED -> "已完成"
        SegmentState.ERROR -> "异常"
        SegmentState.PAUSED -> "已暂停"
        SegmentState.PENDING -> "等待"
    }

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "分片 #${segment.index + 1}",
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurfaceContainer,
            )
            val bytesInfo = if (segment.totalBytes > 0L) {
                "${FormatUtils.formatBytes(segment.downloadedBytes)} / ${FormatUtils.formatBytes(segment.totalBytes)} · $stateLabel"
            } else {
                "${FormatUtils.formatBytes(segment.downloadedBytes)} · $stateLabel"
            }
            Text(
                text = bytesInfo,
                style = MiuixTheme.textStyles.footnote2,
                color = tint,
            )
        }

        LinearProgressIndicator(
            progress = if (segment.totalBytes > 0L) segment.progress else null,
            colors = ProgressIndicatorDefaults.progressIndicatorColors(
                foregroundColor = tint,
                backgroundColor = colorScheme.surfaceContainer,
            ),
            height = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun DetailInfoRow(
    label: String,
    value: String,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    val colorScheme = MiuixTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
            if (trailingAction != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailingAction()
            }
        }
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurfaceContainer,
        )
    }
}
