package com.hulibuld.healthhub

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HealthWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) updateOne(context, mgr, id)
    }
    companion object {
        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, HealthWidget::class.java))
            for (id in ids) updateOne(context, mgr, id)
        }
        fun updateOne(context: Context, mgr: AppWidgetManager, id: Int) {
            val rv = RemoteViews(context.packageName, R.layout.widget_health)
            var steps = 0; var sleep = "—"; var ready = "—"; var date = ""
            try {
                val f = File(context.filesDir, "health_live.json")
                val txt = if (f.exists()) f.readText()
                          else context.assets.open("health_snapshot.json").bufferedReader().use { it.readText() }
                val o = JSONObject(txt)
                val tl = o.optJSONArray("timeline")
                if (tl != null && tl.length() > 0) {
                    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    var pick = tl.getJSONObject(tl.length() - 1)
                    for (i in tl.length() - 1 downTo 0) {
                        if (tl.getJSONObject(i).optString("date") == today) { pick = tl.getJSONObject(i); break }
                    }
                    date = pick.optString("date", "")
                    steps = pick.optInt("steps", 0)
                    val sm = pick.optInt("sleep_min", 0)
                    if (sm > 0) sleep = String.format(Locale.US, "%.1f h", sm / 60.0)
                    val sc = pick.optInt("sleep_score", 0)
                    if (sc > 0) ready = sc.toString()
                }
            } catch (_: Exception) {}
            rv.setTextViewText(R.id.w_steps, steps.toString())
            rv.setTextViewText(R.id.w_sleep, sleep)
            rv.setTextViewText(R.id.w_ready, ready)
            rv.setTextViewText(R.id.w_date, if (date.isEmpty()) "Life · 今天" else "Life · " + date.substring(5))
            mgr.updateAppWidget(id, rv)
        }
    }
}
