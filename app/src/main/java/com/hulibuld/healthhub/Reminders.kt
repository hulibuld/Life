package com.hulibuld.healthhub

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

object Reminders {
    fun schedule(ctx: Context, id: Int, atMillis: Long, title: String, body: String) {
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val i = Intent(ctx, ReminderReceiver::class.java).apply {
                putExtra("id", id); putExtra("title", title); putExtra("body", body)
            }
            val pi = PendingIntent.getBroadcast(ctx, id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val canExact = if (Build.VERSION.SDK_INT >= 31) am.canScheduleExactAlarms() else true
            if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            else am.set(AlarmManager.RTC_WAKEUP, atMillis, pi)
        } catch (_: Exception) { }
    }
    fun nextAt(hhmm: String): Long {
        return try {
            val parts = hhmm.split(":"); val h = parts[0].toInt(); val m = parts[1].toInt()
            val cal = java.util.Calendar.getInstance()
            cal.set(java.util.Calendar.HOUR_OF_DAY, h); cal.set(java.util.Calendar.MINUTE, m)
            cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0)
            var t = cal.timeInMillis
            if (t <= System.currentTimeMillis() + 20000) t += 86400000L
            t
        } catch (e: Exception) { System.currentTimeMillis() + 3600000L }
    }
}
