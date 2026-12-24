package com.hulibuld.healthhub.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hulibuld.healthhub.LifeApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) return

        val pendingResult = goAsync()
        val app = context.applicationContext as? LifeApplication
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val tasks = app?.container?.database?.taskFocusDao()?.getTasksWithReminders().orEmpty()
                for (task in tasks) {
                    val time = task.reminderTime ?: continue
                    if (task.alarmId != 0) {
                        Reminders.schedule(context, task.alarmId, time, task.title)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
