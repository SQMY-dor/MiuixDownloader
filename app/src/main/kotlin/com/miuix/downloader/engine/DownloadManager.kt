package com.miuix.downloader.engine

import com.miuix.downloader.data.TaskRepository
import com.miuix.downloader.model.DownloadDefaults
import com.miuix.downloader.model.DownloadStatus
import com.miuix.downloader.model.DownloadTask
import com.miuix.downloader.model.SegmentState
import com.miuix.downloader.util.FormatUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DownloadManager(
    private val downloadDir: File,
    private val taskRepository: TaskRepository,
    private val downloader: MultiThreadDownloader = MultiThreadDownloader(),
    private val getMaxConcurrentTasks: () -> Int = { DownloadDefaults.DEFAULT_CONCURRENT_TASKS },
    private val onActiveTasksChanged: (activeCount: Int, totalSpeed: Long) -> Unit = { _, _ -> },
    private val onFileCompleted: (DownloadTask) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val lastPersistTime = ConcurrentHashMap<String, Long>()

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    init {
        downloadDir.mkdirs()
        val restored = taskRepository.loadTasks().map { task ->
            if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.PROBING || task.status == DownloadStatus.QUEUED) {
                task.copy(
                    status = DownloadStatus.PAUSED,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    activeThreads = 0,
                    segments = task.segments.map { seg ->
                        if (seg.state == SegmentState.RUNNING) seg.copy(state = SegmentState.PAUSED) else seg
                    },
                )
            } else {
                task
            }
        }
        _tasks.value = restored
        if (restored.isNotEmpty()) {
            taskRepository.saveTasks(restored)
        }
    }

    fun getDownloadDirectoryPath(): String = downloadDir.absolutePath

    fun enqueueDownload(
        url: String,
        customFileName: String? = null,
        threadCount: Int = DownloadDefaults.DEFAULT_THREAD_COUNT,
        userAgent: String = DownloadDefaults.ARIA2_USER_AGENT,
    ): DownloadTask {
        val cleanUrl = url.trim()
        val clampedThreads = threadCount.coerceIn(
            DownloadDefaults.MIN_THREAD_COUNT,
            DownloadDefaults.MAX_THREAD_COUNT,
        )
        val cleanUa = userAgent.trim().ifBlank { DownloadDefaults.ARIA2_USER_AGENT }
        val sanitizedCustom = customFileName?.trim()?.takeIf { it.isNotBlank() }?.let { FormatUtils.sanitizeFileName(it) }

        val targetFile = if (!sanitizedCustom.isNullOrBlank()) {
            FormatUtils.resolveUniqueFile(downloadDir, sanitizedCustom)
        } else {
            File(downloadDir, FormatUtils.extractFileNameFromUrl(cleanUrl))
        }
        val initialFileName = if (!sanitizedCustom.isNullOrBlank()) {
            targetFile.name
        } else {
            MultiThreadDownloader.PENDING_FILENAME
        }
        val tempFile = File(downloadDir, "${targetFile.name}.part")

        val task = DownloadTask(
            id = UUID.randomUUID().toString(),
            url = cleanUrl,
            resolvedUrl = cleanUrl,
            fileName = initialFileName,
            savePath = targetFile.absolutePath,
            tempFilePath = tempFile.absolutePath,
            threadCount = clampedThreads,
            userAgent = cleanUa,
            status = DownloadStatus.QUEUED,
        )

        _tasks.update { listOf(task) + it }
        persistNow()
        scheduleQueue()
        return task
    }

    fun pauseTask(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
        updateTask(taskId) { task ->
            if (task.status == DownloadStatus.COMPLETED) {
                task
            } else {
                task.copy(
                    status = DownloadStatus.PAUSED,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    activeThreads = 0,
                    segments = task.segments.map { seg ->
                        if (seg.state == SegmentState.RUNNING) seg.copy(state = SegmentState.PAUSED) else seg
                    },
                )
            }
        }
        persistNow()
        notifyActiveChanged()
        scheduleQueue()
    }

    fun resumeTask(taskId: String) {
        val target = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (target.status == DownloadStatus.COMPLETED || activeJobs.containsKey(taskId)) return
        updateTask(taskId) { task ->
            task.copy(
                status = DownloadStatus.QUEUED,
                errorMessage = null,
            )
        }
        persistNow()
        scheduleQueue()
    }

    fun updateTaskThreadCount(taskId: String, newThreadCount: Int) {
        val clamped = newThreadCount.coerceIn(
            DownloadDefaults.MIN_THREAD_COUNT,
            DownloadDefaults.MAX_THREAD_COUNT,
        )
        val wasRunning = activeJobs.containsKey(taskId)
        if (wasRunning) {
            pauseTask(taskId)
        }
        updateTask(taskId) { task ->
            task.copy(threadCount = clamped)
        }
        persistNow()
        if (wasRunning) {
            resumeTask(taskId)
        }
    }

    fun pauseAll() {
        val ids = _tasks.value
            .filter { it.isActive }
            .map { it.id }
        ids.forEach { pauseTask(it) }
    }

    fun resumeAll() {
        val ids = _tasks.value
            .filter { it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED }
            .map { it.id }
        ids.forEach { id ->
            updateTask(id) { it.copy(status = DownloadStatus.QUEUED, errorMessage = null) }
        }
        persistNow()
        scheduleQueue()
    }

    fun deleteTask(taskId: String, deleteFiles: Boolean) {
        activeJobs.remove(taskId)?.cancel()
        val removed = _tasks.value.firstOrNull { it.id == taskId }
        _tasks.update { list -> list.filterNot { it.id == taskId } }
        lastPersistTime.remove(taskId)
        persistNow()
        notifyActiveChanged()
        scheduleQueue()

        if (removed != null) {
            scope.launch {
                runCatching { File(removed.tempFilePath).delete() }
                if (deleteFiles) {
                    runCatching { File(removed.savePath).delete() }
                }
            }
        }
    }

    fun clearCompleted(deleteFiles: Boolean = false) {
        val completed = _tasks.value.filter { it.status == DownloadStatus.COMPLETED }
        if (completed.isEmpty()) return
        val completedIds = completed.map { it.id }.toSet()
        _tasks.update { list -> list.filterNot { it.id in completedIds } }
        persistNow()
        if (deleteFiles) {
            scope.launch {
                completed.forEach { task ->
                    runCatching { File(task.savePath).delete() }
                }
            }
        }
    }

    fun onConcurrencyLimitChanged() {
        scheduleQueue()
    }

    private fun scheduleQueue() {
        val maxConcurrent = getMaxConcurrentTasks().coerceIn(
            DownloadDefaults.MIN_CONCURRENT_TASKS,
            DownloadDefaults.MAX_CONCURRENT_TASKS,
        )
        val runningCount = activeJobs.size
        val availableSlots = maxConcurrent - runningCount
        if (availableSlots <= 0) {
            notifyActiveChanged()
            return
        }

        val candidates = _tasks.value
            .asReversed() // FIFO order for queued tasks
            .filter { it.status == DownloadStatus.QUEUED && !activeJobs.containsKey(it.id) }
            .take(availableSlots)

        candidates.forEach { task ->
            startTaskJob(task)
        }
        notifyActiveChanged()
    }

    private fun startTaskJob(initialTask: DownloadTask) {
        val taskId = initialTask.id
        val job = scope.launch {
            try {
                val completed = downloader.download(initialTask) { updated ->
                    updateTask(taskId) { updated }
                    maybePersistThrottled(taskId)
                    notifyActiveChanged()
                }
                updateTask(taskId) { completed }
                persistNow()
                onFileCompleted(completed)
            } catch (_: CancellationException) {
                // Paused or deleted; state already updated.
                persistNow()
            } catch (t: Throwable) {
                updateTask(taskId) { current ->
                    current.copy(
                        status = DownloadStatus.FAILED,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        activeThreads = 0,
                        errorMessage = t.message?.take(200) ?: t.javaClass.simpleName,
                    )
                }
                persistNow()
            } finally {
                activeJobs.remove(taskId)
                notifyActiveChanged()
                scheduleQueue()
            }
        }
        activeJobs[taskId] = job
    }

    private fun updateTask(taskId: String, transform: (DownloadTask) -> DownloadTask) {
        _tasks.update { list ->
            list.map { item -> if (item.id == taskId) transform(item) else item }
        }
    }

    private fun maybePersistThrottled(taskId: String) {
        val now = System.currentTimeMillis()
        val prev = lastPersistTime[taskId] ?: 0L
        if (now - prev >= PERSIST_THROTTLE_MS) {
            lastPersistTime[taskId] = now
            taskRepository.saveTasks(_tasks.value)
        }
    }

    private fun persistNow() {
        taskRepository.saveTasks(_tasks.value)
    }

    private fun notifyActiveChanged() {
        val current = _tasks.value
        val active = current.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PROBING }
        val totalSpeed = active.sumOf { it.speedBytesPerSec }
        onActiveTasksChanged(active.size, totalSpeed)
    }

    companion object {
        private const val PERSIST_THROTTLE_MS = 1_500L
    }
}
