package com.miuix.downloader.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miuix.downloader.model.DownloadTask
import com.miuix.downloader.ui.DownloaderViewModel
import com.miuix.downloader.ui.components.NewDownloadSheet
import com.miuix.downloader.ui.components.TaskDetailSheet
import com.miuix.downloader.util.FileOpenHelper
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.FloatingActionButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.FileDownloads
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MainScreen(
    viewModel: DownloaderViewModel,
    onRequestNotificationPermission: () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = MiuixTheme.colorScheme

    val allTasks by viewModel.tasks.collectAsStateWithLifecycle()
    val filteredTasks by viewModel.filteredTasks.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val showNewDownloadSheet by viewModel.showNewDownloadSheet.collectAsStateWithLifecycle()
    val prefillUrl by viewModel.prefillUrl.collectAsStateWithLifecycle()
    val selectedTaskId by viewModel.selectedTaskId.collectAsStateWithLifecycle()

    val selectedTask = remember(allTasks, selectedTaskId) {
        selectedTaskId?.let { id -> allTasks.firstOrNull { it.id == id } }
    }

    var currentTab by rememberSaveable { mutableIntStateOf(0) }
    var pendingDeleteTask by remember { mutableStateOf<DownloadTask?>(null) }
    var deleteLocalFileChecked by remember { mutableStateOf(true) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = MiuixIcons.FileDownloads,
                    label = "下载",
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = MiuixIcons.Settings,
                    label = "设置",
                )
            }
        },
        floatingActionButton = {
            if (currentTab == 0) {
                FloatingActionButton(
                    onClick = { viewModel.openNewDownloadSheet() },
                ) {
                    Icon(
                        imageVector = MiuixIcons.Add,
                        contentDescription = "新建下载",
                        tint = colorScheme.onPrimary,
                    )
                }
            }
        },
        snackbarHost = {
            SnackbarHost(state = snackbarHostState)
        },
    ) { rootPadding ->
        when (currentTab) {
            0 -> DownloadsScreen(
                allTasks = allTasks,
                filteredTasks = filteredTasks,
                selectedFilter = selectedFilter,
                defaultThreadCount = settings.defaultThreadCount,
                defaultUserAgent = settings.defaultUserAgent,
                bottomBarPadding = rootPadding,
                onSelectFilter = viewModel::selectFilter,
                onOpenNewDownload = { viewModel.openNewDownloadSheet() },
                onTaskClick = { task -> viewModel.openTaskDetail(task.id) },
                onPauseTask = viewModel::pauseTask,
                onResumeTask = { id ->
                    onRequestNotificationPermission()
                    viewModel.resumeTask(id)
                },
                onOpenFile = { path ->
                    if (!FileOpenHelper.openFile(context, path)) {
                        viewModel.emitMessage("无法打开文件，请确认文件存在")
                    }
                },
                onDeleteRequest = { task ->
                    deleteLocalFileChecked = true
                    pendingDeleteTask = task
                },
                onPauseAll = viewModel::pauseAll,
                onResumeAll = {
                    onRequestNotificationPermission()
                    viewModel.resumeAll()
                },
                onClearCompleted = viewModel::clearCompleted,
            )

            else -> SettingsScreen(
                settings = settings,
                downloadDirectoryPath = viewModel.downloadDirectoryPath,
                bottomBarPadding = rootPadding,
                onUpdateDefaultThreadCount = viewModel::updateDefaultThreadCount,
                onUpdateDefaultUserAgent = viewModel::updateDefaultUserAgent,
                onResetUserAgentToAria2 = viewModel::resetUserAgentToAria2,
                onUpdateMaxConcurrentTasks = viewModel::updateMaxConcurrentTasks,
                onUpdateAutoDetectClipboard = viewModel::updateAutoDetectClipboard,
                onUpdateThemeMode = viewModel::updateThemeMode,
            )
        }

        // New Download OverlayBottomSheet
        NewDownloadSheet(
            show = showNewDownloadSheet,
            initialUrl = prefillUrl,
            defaultThreadCount = settings.defaultThreadCount,
            defaultUserAgent = settings.defaultUserAgent,
            autoDetectClipboard = settings.autoDetectClipboard,
            onDismiss = viewModel::closeNewDownloadSheet,
            onConfirm = { url, customFileName, threadCount, userAgent ->
                onRequestNotificationPermission()
                viewModel.startDownload(
                    url = url,
                    customFileName = customFileName,
                    threadCount = threadCount,
                    userAgent = userAgent,
                )
            },
        )

        // Task Details & Live Per-Thread Segment Sheet
        TaskDetailSheet(
            task = selectedTask,
            onDismiss = viewModel::closeTaskDetail,
            onPause = viewModel::pauseTask,
            onResume = { id ->
                onRequestNotificationPermission()
                viewModel.resumeTask(id)
            },
            onUpdateThreads = viewModel::updateTaskThreadCount,
            onCopyUrl = { url ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Download URL", url))
                viewModel.emitMessage("已复制下载链接")
            },
            onOpenFile = { path ->
                if (!FileOpenHelper.openFile(context, path)) {
                    viewModel.emitMessage("无法打开文件，请确认文件存在")
                }
            },
            onShareFile = { path ->
                if (!FileOpenHelper.shareFile(context, path)) {
                    viewModel.emitMessage("无法分享文件")
                }
            },
            onDeleteRequest = { task ->
                deleteLocalFileChecked = true
                pendingDeleteTask = task
            },
        )

        // Delete Confirmation OverlayDialog
        OverlayDialog(
            show = pendingDeleteTask != null,
            title = "删除下载任务",
            summary = pendingDeleteTask?.let { "确定要删除「${it.fileName}」吗？" },
            onDismissRequest = { pendingDeleteTask = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { deleteLocalFileChecked = !deleteLocalFileChecked }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Checkbox(
                        state = ToggleableState(deleteLocalFileChecked),
                        onClick = { deleteLocalFileChecked = !deleteLocalFileChecked },
                    )
                    Text(
                        text = "同时删除本地已下载的文件",
                        style = MiuixTheme.textStyles.body1,
                        color = colorScheme.onSurfaceContainer,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { pendingDeleteTask = null },
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(vertical = 12.dp),
                    )
                    TextButton(
                        text = "确认删除",
                        onClick = {
                            pendingDeleteTask?.let { target ->
                                viewModel.deleteTask(target.id, deleteLocalFileChecked)
                            }
                            pendingDeleteTask = null
                        },
                        colors = ButtonDefaults.textButtonColors(
                            color = colorScheme.error,
                            textColor = colorScheme.onError,
                        ),
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(vertical = 12.dp),
                    )
                }
            }
        }
    }
}
