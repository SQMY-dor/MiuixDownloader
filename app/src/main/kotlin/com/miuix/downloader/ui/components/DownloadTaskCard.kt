package com.miuix.downloader.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.miuix.downloader.engine.MultiThreadDownloader
import com.miuix.downloader.model.DownloadStatus
import com.miuix.downloader.model.DownloadTask
import com.miuix.downloader.util.FormatUtils
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.icon.extended.Pause
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
fun DownloadTaskCard(
    task: DownloadTask,
    onCardClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpenFile: () -> Unit,
    onDeleteRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    val displayName = if (task.fileName == MultiThreadDownloader.PENDING_FILENAME) {
        FormatUtils.extractFileNameFromUrl(task.url)
    } else {
        task.fileName
    }

    val statusTint = when (task.status) {
        DownloadStatus.DOWNLOADING, DownloadStatus.PROBING -> colorScheme.primary
        DownloadStatus.COMPLETED -> Color(0xFF2E9E5B)
        DownloadStatus.FAILED -> colorScheme.error
        DownloadStatus.PAUSED, DownloadStatus.QUEUED -> colorScheme.onSurfaceVariantSummary
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp),
        pressFeedbackType = PressFeedbackType.Sink,
        showIndication = true,
        onClick = onCardClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(statusTint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (task.status == DownloadStatus.COMPLETED) {
                        MiuixIcons.File
                    } else {
                        MiuixIcons.Download
                    },
                    contentDescription = null,
                    tint = statusTint,
                    modifier = Modifier.size(22.dp),
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    style = MiuixTheme.textStyles.headline1,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurfaceContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val threadLabel = if (task.status == DownloadStatus.DOWNLOADING && task.activeThreads > 0) {
                        "${task.activeThreads}/${task.threadCount} 线程"
                    } else {
                        "${task.threadCount} 线程"
                    }
                    MetaPill(
                        text = threadLabel,
                        containerColor = colorScheme.primaryContainer.copy(alpha = 0.6f),
                        contentColor = colorScheme.primary,
                    )

                    val shortUa = formatShortUserAgent(task.userAgent)
                    MetaPill(
                        text = shortUa,
                        containerColor = colorScheme.secondaryContainer,
                        contentColor = colorScheme.onSurfaceVariantSummary,
                    )

                    if (task.supportsRange) {
                        MetaPill(
                            text = "续传",
                            containerColor = colorScheme.secondaryContainer,
                            contentColor = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                when (task.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.PROBING, DownloadStatus.QUEUED -> {
                        IconButton(
                            onClick = onPause,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Pause,
                                contentDescription = "暂停",
                                tint = colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    DownloadStatus.PAUSED -> {
                        IconButton(
                            onClick = onResume,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Play,
                                contentDescription = "继续",
                                tint = colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    DownloadStatus.FAILED -> {
                        IconButton(
                            onClick = onResume,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Refresh,
                                contentDescription = "重试",
                                tint = colorScheme.error,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    DownloadStatus.COMPLETED -> {
                        IconButton(
                            onClick = onOpenFile,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Folder,
                                contentDescription = "打开文件",
                                tint = Color(0xFF2E9E5B),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onDeleteRequest,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Delete,
                        contentDescription = "删除",
                        tint = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val progressColors = ProgressIndicatorDefaults.progressIndicatorColors(
            foregroundColor = statusTint,
            backgroundColor = colorScheme.secondaryContainer,
        )
        val indicatorProgress = when (task.status) {
            DownloadStatus.PROBING -> null
            DownloadStatus.COMPLETED -> 1f
            else -> task.progress
        }

        LinearProgressIndicator(
            progress = indicatorProgress,
            colors = progressColors,
            height = 5.dp,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val sizeText = when {
                task.status == DownloadStatus.FAILED -> task.errorMessage ?: "下载失败"
                task.totalBytes > 0L -> {
                    val pct = ((task.progress ?: 0f) * 100f).toInt()
                    "${FormatUtils.formatBytes(task.downloadedBytes)} / ${FormatUtils.formatBytes(task.totalBytes)} · $pct%"
                }

                task.downloadedBytes > 0L -> FormatUtils.formatBytes(task.downloadedBytes)
                else -> "准备中..."
            }

            Text(
                text = sizeText,
                style = MiuixTheme.textStyles.footnote1,
                color = if (task.status == DownloadStatus.FAILED) colorScheme.error else colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            Spacer(modifier = Modifier.width(8.dp))

            val rightText = when (task.status) {
                DownloadStatus.QUEUED -> "等待队列"
                DownloadStatus.PROBING -> "探测服务器..."
                DownloadStatus.DOWNLOADING -> {
                    val spd = FormatUtils.formatSpeed(task.speedBytesPerSec)
                    if (task.etaSeconds >= 0L) "$spd · ${FormatUtils.formatEta(task.etaSeconds)}" else spd
                }

                DownloadStatus.PAUSED -> "已暂停"
                DownloadStatus.COMPLETED -> "已完成"
                DownloadStatus.FAILED -> "失败"
            }

            Text(
                text = rightText,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = if (task.status == DownloadStatus.DOWNLOADING) FontWeight.SemiBold else FontWeight.Normal,
                color = statusTint,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun MetaPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun formatShortUserAgent(userAgent: String): String {
    val trimmed = userAgent.trim()
    return when {
        trimmed.startsWith("aria2/", ignoreCase = true) -> trimmed.take(14)
        trimmed.contains("Chrome/", ignoreCase = true) -> "Chrome UA"
        trimmed.startsWith("curl/", ignoreCase = true) -> trimmed.take(12)
        trimmed.length <= 14 -> trimmed
        else -> "${trimmed.take(12)}…"
    }
}
