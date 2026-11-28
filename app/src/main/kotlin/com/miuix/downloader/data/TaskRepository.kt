package com.miuix.downloader.data

import com.miuix.downloader.model.DownloadTask
import kotlinx.serialization.json.Json
import java.io.File

class TaskRepository(
    private val storageFile: File,
) {
    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()

    fun loadTasks(): List<DownloadTask> = synchronized(lock) {
        if (!storageFile.exists()) return emptyList()
        return runCatching {
            val raw = storageFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList() else json.decodeFromString<List<DownloadTask>>(raw)
        }.getOrDefault(emptyList())
    }

    fun saveTasks(tasks: List<DownloadTask>) = synchronized(lock) {
        runCatching {
            storageFile.parentFile?.mkdirs()
            val tmpFile = File(storageFile.parentFile, "${storageFile.name}.tmp")
            tmpFile.writeText(json.encodeToString(tasks), Charsets.UTF_8)
            if (!tmpFile.renameTo(storageFile)) {
                tmpFile.copyTo(storageFile, overwrite = true)
                tmpFile.delete()
            }
        }
    }
}
