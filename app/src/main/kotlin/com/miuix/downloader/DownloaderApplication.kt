package com.miuix.downloader

import android.app.Application
import android.os.Environment
import com.miuix.downloader.data.SettingsRepository
import com.miuix.downloader.data.TaskRepository
import com.miuix.downloader.engine.DownloadManager
import com.miuix.downloader.service.DownloadForegroundService
import com.miuix.downloader.util.FileOpenHelper
import java.io.File

class DownloaderApplication : Application() {

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var downloadManager: DownloadManager
        private set

    override fun onCreate() {
        super.onCreate()

        settingsRepository = SettingsRepository(this)

        val downloadDir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(filesDir, "downloads")
        downloadDir.mkdirs()

        val taskRepo = TaskRepository(File(filesDir, "tasks.json"))

        downloadManager = DownloadManager(
            downloadDir = downloadDir,
            taskRepository = taskRepo,
            getMaxConcurrentTasks = { settingsRepository.settings.value.maxConcurrentTasks },
            onActiveTasksChanged = { activeCount, totalSpeed ->
                DownloadForegroundService.syncState(this, activeCount, totalSpeed)
            },
            onFileCompleted = { task ->
                FileOpenHelper.exportToPublicDownloads(this, File(task.savePath))
            },
        )
    }
}
