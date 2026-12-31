package com.igonso.app.service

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
import com.igonso.app.IgonsoApplication
import com.igonso.app.MainActivity
import com.igonso.app.data.DownloadGalleryTask
import com.igonso.app.data.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android Foreground Service (`dataSync`) that keeps full-gallery offline downloads alive
 * when the app is backgrounded or the screen turns off (especially on aggressive Chinese OEM ROMs),
 * displaying a silent live progress bar with a 1-tap "Pause All" action button.
 */
class IgonsoDownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var lastUpdateMs: Long = 0L
    private var hadActiveTasks: Boolean = false
    private var completedTitlesInSession = linkedSetOf<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        serviceRunning.set(true)
        ensureChannels()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ (API 35+, targetSdk=37) enforces a 6-hour/24h dataSync FGS limit.
        // Cancel observer BEFORE stopping so no delayed notification re-posts a ghost ongoing badge!
        observerJob?.cancel()
        observerJob = null
        serviceRunning.set(false)
        runCatching {
            val engine = (application as IgonsoApplication).engine
            engine.downloadManager.pauseAllWithReason("后台保活已达系统 6 小时上限，已自动暂停，回到 App 可一键续传")
        }
        postTimeoutNotice()
        stopForegroundCompat()
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        serviceRunning.set(true)
        val engine = (application as IgonsoApplication).engine
        if (intent?.action == ACTION_PAUSE_ALL) {
            observerJob?.cancel()
            observerJob = null
            serviceRunning.set(false)
            engine.downloadManager.pauseAll()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val initialActive = engine.downloadManager.tasks.value.filter {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
        }
        // Always call startForeground promptly on startForegroundService to satisfy Android's 5s FGS contract!
        promoteForeground(buildProgressNotification(initialActive))
        startObserving()
        return START_NOT_STICKY
    }

    private fun startObserving() {
        if (observerJob?.isActive == true) return
        val engine = (application as IgonsoApplication).engine
        observerJob = scope.launch {
            var activeGidsLastTick = emptySet<Long>()
            engine.downloadManager.tasks.collectLatest { allTasks ->
                val active = allTasks.filter {
                    it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
                }
                if (activeGidsLastTick.isNotEmpty()) {
                    allTasks.filter { it.gid in activeGidsLastTick && it.status == DownloadStatus.COMPLETED }
                        .forEach { completedTitlesInSession.add(it.title) }
                }
                activeGidsLastTick = active.map { it.gid }.toSet()

                if (active.isEmpty()) {
                    if (hadActiveTasks && completedTitlesInSession.isNotEmpty()) {
                        postCompletionNotification(completedTitlesInSession.size, completedTitlesInSession.last())
                        completedTitlesInSession.clear()
                    }
                    hadActiveTasks = false
                    serviceRunning.set(false)
                    stopForegroundCompat()
                    stopSelf()
                } else {
                    hadActiveTasks = true
                    val now = System.currentTimeMillis()
                    val elapsed = now - lastUpdateMs
                    if (elapsed < 450L) {
                        delay(450L - elapsed)
                    }
                    if (!serviceRunning.get()) return@collectLatest
                    lastUpdateMs = System.currentTimeMillis()
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(NOTIF_ID_PROGRESS, buildProgressNotification(active))
                }
            }
        }
    }

    private fun promoteForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID_PROGRESS,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIF_ID_PROGRESS, notification)
        }
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun buildProgressNotification(active: List<DownloadGalleryTask>): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val pauseIntent = Intent(this, IgonsoDownloadService::class.java).apply {
            action = ACTION_PAUSE_ALL
        }
        val pausePi = PendingIntent.getService(
            this,
            101,
            pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val current = active.firstOrNull { it.status == DownloadStatus.DOWNLOADING } ?: active.firstOrNull()
        val totalDone = active.sumOf { it.downloadedPages }
        val totalPages = active.sumOf { it.totalPages }.coerceAtLeast(1)
        val title = when {
            active.isEmpty() -> "准备离线下载..."
            active.size == 1 -> "正在下载：${current?.title?.take(28).orEmpty()}"
            else -> "正在下载 ${active.size} 本 · ${current?.title?.take(20).orEmpty()}"
        }
        val sub = if (current != null) {
            "总进度 $totalDone / $totalPages 页 · 后台保活运行中"
        } else {
            "正在连接 H@H 节点..."
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(sub)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(totalPages, totalDone.coerceIn(0, totalPages), active.isEmpty())
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_media_pause, "全部暂停", pausePi)
            .build()
    }

    private fun postCompletionNotification(count: Int, latestTitle: String) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            102,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(if (count == 1) "离线下载完成" else "已完成 $count 本离线下载")
            .setContentText(latestTitle.take(40))
            .setAutoCancel(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)
            .build()
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID_DONE, notif)
        }
    }

    private fun postTimeoutNotice() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            103,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("离线下载已自动暂停")
            .setContentText("已达系统后台保活上限，点击打开 Igonso 一键继续")
            .setAutoCancel(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)
            .build()
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID_DONE, notif)
        }
    }

    private fun ensureChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "离线画廊下载进度",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "离线下载漫画时显示实时进度与后台保活"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        serviceRunning.set(false)
        observerJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "igonso_downloads"
        private const val NOTIF_ID_PROGRESS = 4401
        private const val NOTIF_ID_DONE = 4402
        private const val ACTION_PAUSE_ALL = "com.igonso.app.action.PAUSE_ALL_DOWNLOADS"
        private val serviceRunning = AtomicBoolean(false)

        fun startIfNeeded(context: Context) {
            if (serviceRunning.get()) return
            runCatching {
                val intent = Intent(context.applicationContext, IgonsoDownloadService::class.java)
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }
        }
    }
}
