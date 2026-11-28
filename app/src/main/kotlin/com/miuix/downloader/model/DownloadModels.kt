package com.miuix.downloader.model

import kotlinx.serialization.Serializable

object DownloadDefaults {
    const val ARIA2_USER_AGENT: String = "aria2/1.37.0"
    const val MIN_THREAD_COUNT: Int = 1
    const val MAX_THREAD_COUNT: Int = 32
    const val DEFAULT_THREAD_COUNT: Int = 8
    const val MIN_CONCURRENT_TASKS: Int = 1
    const val MAX_CONCURRENT_TASKS: Int = 5
    const val DEFAULT_CONCURRENT_TASKS: Int = 3

    /** Minimum file size (256 KiB) required before splitting into multiple byte ranges. */
    const val MIN_SPLIT_SIZE_BYTES: Long = 256L * 1024L
}

enum class UserAgentPreset(
    val displayName: String,
    val value: String,
) {
    ARIA2_137("aria2 1.37.0 (默认)", "aria2/1.37.0"),
    ARIA2_136("aria2 1.36.0", "aria2/1.36.0"),
    CHROME(
        "Chrome 桌面版",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36",
    ),
    CURL("curl 8.10", "curl/8.10.1"),
    ;

    companion object {
        fun indexOfOrCustom(ua: String): Int {
            val idx = entries.indexOfFirst { it.value == ua }
            return if (idx >= 0) idx else entries.size
        }
    }
}

@Serializable
enum class ThemeModeOption(val displayName: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色模式"),
    DARK("深色模式"),
    MONET_SYSTEM("动态取色 (Monet)"),
}

@Serializable
enum class DownloadStatus {
    QUEUED,
    PROBING,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
}

@Serializable
enum class SegmentState {
    PENDING,
    RUNNING,
    PAUSED,
    COMPLETED,
    ERROR,
}

@Serializable
data class DownloadSegment(
    val index: Int,
    val startByte: Long,
    val endByte: Long,
    val downloadedBytes: Long = 0L,
    val state: SegmentState = SegmentState.PENDING,
) {
    val totalBytes: Long
        get() = if (endByte >= startByte) (endByte - startByte + 1L) else 0L

    val currentOffset: Long
        get() = startByte + downloadedBytes

    val isDone: Boolean
        get() = totalBytes > 0L && downloadedBytes >= totalBytes

    val progress: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Serializable
data class DownloadTask(
    val id: String,
    val url: String,
    val resolvedUrl: String = url,
    val fileName: String,
    val savePath: String,
    val tempFilePath: String,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val threadCount: Int = DownloadDefaults.DEFAULT_THREAD_COUNT,
    val activeThreads: Int = 0,
    val userAgent: String = DownloadDefaults.ARIA2_USER_AGENT,
    val supportsRange: Boolean = false,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val segments: List<DownloadSegment> = emptyList(),
) {
    val progress: Float?
        get() = when {
            status == DownloadStatus.COMPLETED -> 1f
            totalBytes > 0L -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> null
        }

    val isActive: Boolean
        get() = status == DownloadStatus.DOWNLOADING || status == DownloadStatus.PROBING || status == DownloadStatus.QUEUED
}

@Serializable
data class AppSettings(
    val defaultThreadCount: Int = DownloadDefaults.DEFAULT_THREAD_COUNT,
    val defaultUserAgent: String = DownloadDefaults.ARIA2_USER_AGENT,
    val maxConcurrentTasks: Int = DownloadDefaults.DEFAULT_CONCURRENT_TASKS,
    val autoDetectClipboard: Boolean = true,
    val themeMode: ThemeModeOption = ThemeModeOption.SYSTEM,
)
