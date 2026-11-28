package com.miuix.downloader.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.miuix.downloader.MainActivity
import com.miuix.downloader.R
import com.miuix.downloader.util.FormatUtils

class DownloadForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                val activeCount = intent?.getIntExtra(EXTRA_ACTIVE_COUNT, 1) ?: 1
                val totalSpeed = intent?.getLongExtra(EXTRA_TOTAL_SPEED, 0L) ?: 0L
                val notification = buildNotification(activeCount, totalSpeed)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(activeCount: Int, totalSpeed: Long): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val contentText = if (totalSpeed > 0L) {
            "正在下载 $activeCount 个任务 · ${FormatUtils.formatSpeed(totalSpeed)}"
        } else {
            "正在下载 $activeCount 个任务..."
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "多线程下载服务",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "保持后台多线程下载任务运行并显示实时速度"
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "ariaflow_download_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_UPDATE = "com.miuix.downloader.action.UPDATE"
        private const val ACTION_STOP = "com.miuix.downloader.action.STOP"
        private const val EXTRA_ACTIVE_COUNT = "extra_active_count"
        private const val EXTRA_TOTAL_SPEED = "extra_total_speed"

        @Volatile
        private var isRunning = false
        @Volatile
        private var lastUpdateAt = 0L

        fun syncState(context: Context, activeCount: Int, totalSpeed: Long) {
            if (activeCount <= 0) {
                if (isRunning) {
                    isRunning = false
                    runCatching {
                        val stopIntent = Intent(context, DownloadForegroundService::class.java).apply {
                            action = ACTION_STOP
                        }
                        context.startService(stopIntent)
                    }
                }
                return
            }

            val now = System.currentTimeMillis()
            if (isRunning && now - lastUpdateAt < 1_000L) return
            lastUpdateAt = now
            isRunning = true

            val updateIntent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_ACTIVE_COUNT, activeCount)
                putExtra(EXTRA_TOTAL_SPEED, totalSpeed)
            }
            runCatching {
                ContextCompat.startForegroundService(context, updateIntent)
            }
        }
    }
}
