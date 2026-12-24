package com.hulibuld.healthhub.system

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

object Reminders {
    const val CHANNEL_ID = "life_reminders"

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CHANNEL_ID, "待办与计划提醒", NotificationManager.IMPORTANCE_HIGH)
        nm.createNotificationChannel(ch)
    }

    fun schedule(ctx: Context, alarmId: Int, hhmm: String, title: String, body: String = "到点提醒") {
        ensureChannel(ctx)
        val atMillis = nextAt(hhmm) ?: return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = buildPendingIntent(ctx, alarmId, title, body)
        val canExact = if (Build.VERSION.SDK_INT >= 31) am.canScheduleExactAlarms() else true
        runCatching {
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            }
        }
    }

    fun cancel(ctx: Context, alarmId: Int) {
        if (alarmId == 0) return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = buildPendingIntent(ctx, alarmId, "", "")
        runCatching { am.cancel(pi) }
    }

    fun nextAt(hhmm: String): Long? {
        val parts = hhmm.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        val m = parts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, h)
            set(Calendar.MINUTE, m)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var t = cal.timeInMillis
        if (t <= System.currentTimeMillis() + 15_000L) t += 86_400_000L
        return t
    }

    private fun buildPendingIntent(ctx: Context, alarmId: Int, title: String, body: String): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java).apply {
            putExtra("id", alarmId)
            putExtra("title", title)
            putExtra("body", body)
        }
        return PendingIntent.getBroadcast(
            ctx,
            alarmId,
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
