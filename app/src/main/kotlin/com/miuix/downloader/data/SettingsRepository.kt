package com.miuix.downloader.data

import android.content.Context
import android.content.SharedPreferences
import com.miuix.downloader.model.AppSettings
import com.miuix.downloader.model.DownloadDefaults
import com.miuix.downloader.model.ThemeModeOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readFromPrefs())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun readFromPrefs(): AppSettings {
        val threadCount = prefs.getInt(KEY_DEFAULT_THREADS, DownloadDefaults.DEFAULT_THREAD_COUNT)
            .coerceIn(DownloadDefaults.MIN_THREAD_COUNT, DownloadDefaults.MAX_THREAD_COUNT)
        val ua = prefs.getString(KEY_DEFAULT_UA, DownloadDefaults.ARIA2_USER_AGENT)
            ?.takeIf { it.isNotBlank() }
            ?: DownloadDefaults.ARIA2_USER_AGENT
        val maxConcurrent = prefs.getInt(KEY_MAX_CONCURRENT, DownloadDefaults.DEFAULT_CONCURRENT_TASKS)
            .coerceIn(DownloadDefaults.MIN_CONCURRENT_TASKS, DownloadDefaults.MAX_CONCURRENT_TASKS)
        val autoClipboard = prefs.getBoolean(KEY_AUTO_CLIPBOARD, true)
        val themeName = prefs.getString(KEY_THEME_MODE, ThemeModeOption.SYSTEM.name)
        val themeMode = ThemeModeOption.entries.firstOrNull { it.name == themeName } ?: ThemeModeOption.SYSTEM

        return AppSettings(
            defaultThreadCount = threadCount,
            defaultUserAgent = ua,
            maxConcurrentTasks = maxConcurrent,
            autoDetectClipboard = autoClipboard,
            themeMode = themeMode,
        )
    }

    fun updateDefaultThreadCount(threads: Int) {
        val clamped = threads.coerceIn(DownloadDefaults.MIN_THREAD_COUNT, DownloadDefaults.MAX_THREAD_COUNT)
        prefs.edit().putInt(KEY_DEFAULT_THREADS, clamped).apply()
        _settings.value = _settings.value.copy(defaultThreadCount = clamped)
    }

    fun updateDefaultUserAgent(userAgent: String) {
        val cleaned = userAgent.trim().ifBlank { DownloadDefaults.ARIA2_USER_AGENT }
        prefs.edit().putString(KEY_DEFAULT_UA, cleaned).apply()
        _settings.value = _settings.value.copy(defaultUserAgent = cleaned)
    }

    fun updateMaxConcurrentTasks(limit: Int) {
        val clamped = limit.coerceIn(DownloadDefaults.MIN_CONCURRENT_TASKS, DownloadDefaults.MAX_CONCURRENT_TASKS)
        prefs.edit().putInt(KEY_MAX_CONCURRENT, clamped).apply()
        _settings.value = _settings.value.copy(maxConcurrentTasks = clamped)
    }

    fun updateAutoDetectClipboard(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CLIPBOARD, enabled).apply()
        _settings.value = _settings.value.copy(autoDetectClipboard = enabled)
    }

    fun updateThemeMode(mode: ThemeModeOption) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    fun resetUserAgentToAria2() {
        updateDefaultUserAgent(DownloadDefaults.ARIA2_USER_AGENT)
    }

    companion object {
        private const val PREFS_NAME = "ariaflow_settings"
        private const val KEY_DEFAULT_THREADS = "default_thread_count"
        private const val KEY_DEFAULT_UA = "default_user_agent"
        private const val KEY_MAX_CONCURRENT = "max_concurrent_tasks"
        private const val KEY_AUTO_CLIPBOARD = "auto_detect_clipboard"
        private const val KEY_THEME_MODE = "theme_mode"
    }
}
