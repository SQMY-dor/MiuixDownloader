package com.miuix.downloader.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.miuix.downloader.DownloaderApplication
import com.miuix.downloader.model.AppSettings
import com.miuix.downloader.model.DownloadStatus
import com.miuix.downloader.model.DownloadTask
import com.miuix.downloader.model.ThemeModeOption
import com.miuix.downloader.util.FormatUtils
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DownloadFilter(val label: String) {
    ALL("全部"),
    ACTIVE("下载中"),
    COMPLETED("已完成"),
}

class DownloaderViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as DownloaderApplication
    private val downloadManager = app.downloadManager
    private val settingsRepo = app.settingsRepository

    val tasks: StateFlow<List<DownloadTask>> = downloadManager.tasks
    val settings: StateFlow<AppSettings> = settingsRepo.settings

    private val _selectedFilter = MutableStateFlow(DownloadFilter.ALL)
    val selectedFilter: StateFlow<DownloadFilter> = _selectedFilter.asStateFlow()

    val filteredTasks: StateFlow<List<DownloadTask>> = combine(tasks, _selectedFilter) { all, filter ->
        when (filter) {
            DownloadFilter.ALL -> all
            DownloadFilter.ACTIVE -> all.filter { it.status != DownloadStatus.COMPLETED }
            DownloadFilter.COMPLETED -> all.filter { it.status == DownloadStatus.COMPLETED }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _showNewDownloadSheet = MutableStateFlow(false)
    val showNewDownloadSheet: StateFlow<Boolean> = _showNewDownloadSheet.asStateFlow()

    private val _prefillUrl = MutableStateFlow("")
    val prefillUrl: StateFlow<String> = _prefillUrl.asStateFlow()

    private val _selectedTaskId = MutableStateFlow<String?>(null)
    val selectedTaskId: StateFlow<String?> = _selectedTaskId.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    val downloadDirectoryPath: String
        get() = downloadManager.getDownloadDirectoryPath()

    fun selectFilter(filter: DownloadFilter) {
        _selectedFilter.value = filter
    }

    fun openNewDownloadSheet(initialUrl: String = "") {
        _prefillUrl.value = initialUrl
        _showNewDownloadSheet.value = true
    }

    fun closeNewDownloadSheet() {
        _showNewDownloadSheet.value = false
        _prefillUrl.value = ""
    }

    fun openTaskDetail(taskId: String) {
        _selectedTaskId.value = taskId
    }

    fun closeTaskDetail() {
        _selectedTaskId.value = null
    }

    fun startDownload(
        url: String,
        customFileName: String?,
        threadCount: Int,
        userAgent: String,
    ): Boolean {
        val trimmed = url.trim()
        if (!FormatUtils.isValidHttpUrl(trimmed)) {
            emitMessage("请输入有效的 http:// 或 https:// 下载链接")
            return false
        }
        downloadManager.enqueueDownload(
            url = trimmed,
            customFileName = customFileName,
            threadCount = threadCount,
            userAgent = userAgent,
        )
        closeNewDownloadSheet()
        emitMessage("已添加下载任务（${threadCount} 线程）")
        return true
    }

    fun pauseTask(taskId: String) {
        downloadManager.pauseTask(taskId)
    }

    fun resumeTask(taskId: String) {
        downloadManager.resumeTask(taskId)
    }

    fun updateTaskThreadCount(taskId: String, threads: Int) {
        downloadManager.updateTaskThreadCount(taskId, threads)
        emitMessage("已调整任务线程数为 $threads 线程")
    }

    fun pauseAll() {
        downloadManager.pauseAll()
        emitMessage("已暂停全部任务")
    }

    fun resumeAll() {
        downloadManager.resumeAll()
        emitMessage("已继续全部任务")
    }

    fun deleteTask(taskId: String, deleteFiles: Boolean) {
        if (_selectedTaskId.value == taskId) {
            _selectedTaskId.value = null
        }
        downloadManager.deleteTask(taskId, deleteFiles)
        emitMessage(if (deleteFiles) "已删除任务及本地文件" else "已移除任务记录")
    }

    fun clearCompleted() {
        downloadManager.clearCompleted(deleteFiles = false)
        emitMessage("已清理已完成任务记录")
    }

    fun updateDefaultThreadCount(threads: Int) {
        settingsRepo.updateDefaultThreadCount(threads)
    }

    fun updateDefaultUserAgent(ua: String) {
        settingsRepo.updateDefaultUserAgent(ua)
        emitMessage("默认 User-Agent 已更新")
    }

    fun resetUserAgentToAria2() {
        settingsRepo.resetUserAgentToAria2()
        emitMessage("已恢复默认 aria2 User-Agent")
    }

    fun updateMaxConcurrentTasks(limit: Int) {
        settingsRepo.updateMaxConcurrentTasks(limit)
        downloadManager.onConcurrencyLimitChanged()
    }

    fun updateAutoDetectClipboard(enabled: Boolean) {
        settingsRepo.updateAutoDetectClipboard(enabled)
    }

    fun updateThemeMode(mode: ThemeModeOption) {
        settingsRepo.updateThemeMode(mode)
    }

    fun emitMessage(message: String) {
        viewModelScope.launch {
            _snackbarEvents.emit(message)
        }
    }
}
