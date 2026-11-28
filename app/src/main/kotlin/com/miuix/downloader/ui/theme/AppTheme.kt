package com.miuix.downloader.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.miuix.downloader.model.ThemeModeOption
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

@Composable
fun AppTheme(
    themeMode: ThemeModeOption,
    content: @Composable () -> Unit,
) {
    val colorSchemeMode = when (themeMode) {
        ThemeModeOption.SYSTEM -> ColorSchemeMode.System
        ThemeModeOption.LIGHT -> ColorSchemeMode.Light
        ThemeModeOption.DARK -> ColorSchemeMode.Dark
        ThemeModeOption.MONET_SYSTEM -> ColorSchemeMode.MonetSystem
    }

    val controller = remember(colorSchemeMode) {
        ThemeController(colorSchemeMode = colorSchemeMode)
    }

    MiuixTheme(
        controller = controller,
        content = content,
    )
}

@Composable
fun isAppInDarkTheme(themeMode: ThemeModeOption): Boolean {
    return when (themeMode) {
        ThemeModeOption.LIGHT -> false
        ThemeModeOption.DARK -> true
        ThemeModeOption.SYSTEM, ThemeModeOption.MONET_SYSTEM -> isSystemInDarkTheme()
    }
}
