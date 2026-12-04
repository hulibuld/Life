package com.hulibuld.healthhub

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 1)
        val title = intent.getStringExtra("title") ?: "计划提醒"
        val body = intent.getStringExtra("body") ?: ""
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val tap = PendingIntent.getActivity(
            context, id, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, "kangshu_reminders")
                else @Suppress("DEPRECATION") Notification.Builder(context)
        b.setContentTitle(title).setContentText(body)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentIntent(tap).setAutoCancel(true)
        if (Build.VERSION.SDK_INT >= 26) b.setColor(0xFF0A84FF.toInt())
        try { nm.notify(id, b.build()) } catch (_: Exception) {}
    }
}
