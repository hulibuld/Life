package com.hulibuld.healthhub.system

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
import android.os.SystemClock
import com.hulibuld.healthhub.LifeApplication
import com.hulibuld.healthhub.MainActivity
import com.hulibuld.healthhub.R
import com.hulibuld.healthhub.data.local.FocusSessionEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

data class FocusTimerState(
    val running: Boolean = false,
    val paused: Boolean = false,
    val mode: String = "focus", // focus | break
    val totalSeconds: Int = 25 * 60,
    val remainingSeconds: Int = 25 * 60,
    val elapsedFocusSeconds: Int = 0,
    val sessionFinished: Boolean = false
)

class FocusTimerService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickJob: Job? = null
    private var endElapsedRealtimeMs: Long = 0L
    private var startedAtEpochMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val mins = intent.getIntExtra(EXTRA_MINUTES, 25).coerceIn(1, 180)
                val mode = intent.getStringExtra(EXTRA_MODE) ?: "focus"
                startTimer(mins * 60, mode)
            }
            ACTION_PAUSE -> pauseTimer()
            ACTION_RESUME -> resumeTimer()
            ACTION_STOP -> stopAndSave(completed = false)
        }
        return START_NOT_STICKY
    }

    private fun startTimer(totalSec: Int, mode: String) {
        startedAtEpochMs = System.currentTimeMillis()
        endElapsedRealtimeMs = SystemClock.elapsedRealtime() + totalSec * 1000L
        _state.value = FocusTimerState(
            running = true,
            paused = false,
            mode = mode,
            totalSeconds = totalSec,
            remainingSeconds = totalSec,
            elapsedFocusSeconds = 0,
            sessionFinished = false
        )
        startInForeground()
        launchTickLoop()
    }

    private fun pauseTimer() {
        val cur = _state.value
        if (!cur.running || cur.paused) return
        tickJob?.cancel()
        val rem = ((endElapsedRealtimeMs - SystemClock.elapsedRealtime()) / 1000L).toInt().coerceAtLeast(0)
        _state.value = cur.copy(paused = true, remainingSeconds = rem)
        updateNotification()
    }

    private fun resumeTimer() {
        val cur = _state.value
        if (!cur.running || !cur.paused) return
        endElapsedRealtimeMs = SystemClock.elapsedRealtime() + cur.remainingSeconds * 1000L
        _state.value = cur.copy(paused = false)
        launchTickLoop()
        updateNotification()
    }

    private fun launchTickLoop() {
        tickJob?.cancel()
        tickJob = serviceScope.launch {
            while (isActive) {
                val cur = _state.value
                if (!cur.running || cur.paused) break
                val rem = ((endElapsedRealtimeMs - SystemClock.elapsedRealtime()) / 1000L).toInt().coerceAtLeast(0)
                val elapsed = (cur.totalSeconds - rem).coerceAtLeast(0)
                _state.value = cur.copy(
                    remainingSeconds = rem,
                    elapsedFocusSeconds = if (cur.mode == "focus") elapsed else 0
                )
                updateNotification()
                if (rem <= 0) {
                    stopAndSave(completed = true)
                    break
                }
                delay(500L)
            }
        }
    }

    private fun stopAndSave(completed: Boolean) {
        tickJob?.cancel()
        val cur = _state.value
        val toSaveSec = if (cur.mode == "focus") cur.elapsedFocusSeconds else 0
        if (toSaveSec >= 30) {
            val container = (application as? LifeApplication)?.container
            serviceScope.launch(Dispatchers.IO) {
                container?.database?.taskFocusDao()?.upsertFocusSession(
                    FocusSessionEntity(
                        id = UUID.randomUUID().toString(),
                        dateKey = LocalDate.now().toString(),
                        mode = cur.mode,
                        startedAtEpochMs = startedAtEpochMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
                        durationSec = toSaveSec,
                        isCompleted = completed
                    )
                )
            }
        }
        _state.value = cur.copy(running = false, paused = false, sessionFinished = completed)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startInForeground() {
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val cur = _state.value
        val mm = cur.remainingSeconds / 60
        val ss = cur.remainingSeconds % 60
        val timeText = "%02d:%02d".format(mm, ss)
        val title = if (cur.mode == "focus") "Life 专注中 · $timeText" else "Life 休息中 · $timeText"
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleAction = if (cur.paused) {
            Notification.Action.Builder(
                null, "继续",
                PendingIntent.getService(this, 1, Intent(this, FocusTimerService::class.java).setAction(ACTION_RESUME), PendingIntent.FLAG_IMMUTABLE)
            ).build()
        } else {
            Notification.Action.Builder(
                null, "暂停",
                PendingIntent.getService(this, 2, Intent(this, FocusTimerService::class.java).setAction(ACTION_PAUSE), PendingIntent.FLAG_IMMUTABLE)
            ).build()
        }
        val stopAction = Notification.Action.Builder(
            null, "结束",
            PendingIntent.getService(this, 3, Intent(this, FocusTimerService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        ).build()

        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(if (cur.paused) "已暂停" else "锁屏防漂移计时运行中")
            .setSmallIcon(R.drawable.ic_stat)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(toggleAction)
            .addAction(stopAction)
            .build()
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CHANNEL_ID, "专注计时", NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannel(ch)
    }

    override fun onDestroy() {
        tickJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "life_focus_timer"
        private const val NOTIF_ID = 2001
        const val ACTION_START = "com.hulibuld.healthhub.FOCUS_START"
        const val ACTION_PAUSE = "com.hulibuld.healthhub.FOCUS_PAUSE"
        const val ACTION_RESUME = "com.hulibuld.healthhub.FOCUS_RESUME"
        const val ACTION_STOP = "com.hulibuld.healthhub.FOCUS_STOP"
        const val EXTRA_MINUTES = "minutes"
        const val EXTRA_MODE = "mode"

        private val _state = MutableStateFlow(FocusTimerState())
        val state: StateFlow<FocusTimerState> = _state.asStateFlow()

        fun start(ctx: Context, minutes: Int, mode: String = "focus") {
            val i = Intent(ctx, FocusTimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MINUTES, minutes)
                putExtra(EXTRA_MODE, mode)
            }
            ctx.startForegroundService(i)
        }

        fun pause(ctx: Context) {
            ctx.startService(Intent(ctx, FocusTimerService::class.java).setAction(ACTION_PAUSE))
        }

        fun resume(ctx: Context) {
            ctx.startService(Intent(ctx, FocusTimerService::class.java).setAction(ACTION_RESUME))
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, FocusTimerService::class.java).setAction(ACTION_STOP))
        }
    }
}
