package com.kangshu.healthhub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class DayStat(
    val date: String, val steps: Int, val sleepMin: Int, val sleepScore: Int,
    val hrAvg: Int, val spo2: Int, val stress: Int, val activeKcal: Int, val dist: Int
)
data class TaskItem(val id: String, val title: String, val time: String, val done: Boolean)

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("life", Context.MODE_PRIVATE)
    var theme: String
        get() = sp.getString("theme", "auto") ?: "auto"
        set(v) { sp.edit().putString("theme", v).apply() }
    var fontStep: Int
        get() = sp.getInt("fontStep", 2)
        set(v) { sp.edit().putInt("fontStep", v).apply() }
    var name: String
        get() = sp.getString("name", "你") ?: "你"
        set(v) { sp.edit().putString("name", v).apply() }
    var provider: String
        get() = sp.getString("provider", "openai") ?: "openai"
        set(v) { sp.edit().putString("provider", v).apply() }
    var baseUrl: String
        get() = sp.getString("baseUrl", "https://api.openai.com/v1") ?: ""
        set(v) { sp.edit().putString("baseUrl", v).apply() }
    var model: String
        get() = sp.getString("model", "gpt-4o-mini") ?: ""
        set(v) { sp.edit().putString("model", v).apply() }
    var apiKey: String
        get() = sp.getString("apiKey", "") ?: ""
        set(v) { sp.edit().putString("apiKey", v).apply() }
    var miUid: String
        get() = sp.getString("miUid", "") ?: ""
        set(v) { sp.edit().putString("miUid", v).apply() }
    var miPass: String
        get() = sp.getString("miPass", "") ?: ""
        set(v) { sp.edit().putString("miPass", v).apply() }

    var pluginsRaw: String
        get() = sp.getString("plugins", "[]") ?: "[]"
        set(v) { sp.edit().putString("plugins", v).apply() }

    var chatDigest: String
        get() = sp.getString("chatDigest", "") ?: ""
        set(v) { sp.edit().putString("chatDigest", v).apply() }

    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) { sp.edit().putBoolean("onboarded", v).apply() }

    fun tasks(): MutableList<TaskItem> {
        val arr = try { JSONArray(sp.getString("tasks", "[]")) } catch (e: Exception) { JSONArray() }
        val list = mutableListOf<TaskItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(TaskItem(o.optString("id"), o.optString("title"), o.optString("time"), o.optBoolean("done")))
        }
        return list
    }
    fun saveTasks(list: List<TaskItem>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("title", it.title).put("time", it.time).put("done", it.done)) }
        sp.edit().putString("tasks", arr.toString()).apply()
    }
}

object HealthRepo {
    fun file(ctx: Context) = File(ctx.filesDir, "health_live.json")
    fun load(ctx: Context): List<DayStat> {
        val txt = try {
            val f = file(ctx)
            if (f.exists()) f.readText() else ctx.assets.open("health_snapshot.json").bufferedReader().use { it.readText() }
        } catch (e: Exception) { return emptyList() }
        val list = mutableListOf<DayStat>()
        try {
            val root = JSONObject(txt)
            val tl = root.optJSONArray("timeline") ?: return emptyList()
            for (i in 0 until tl.length()) {
                val o = tl.optJSONObject(i) ?: continue
                list.add(DayStat(
                    o.optString("date"), o.optInt("steps", 0), o.optInt("sleep_min", 0),
                    o.optInt("sleep_score", 0), o.optInt("hr_avg", 0), o.optInt("spo2", 0),
                    o.optInt("stress", 0), o.optInt("active_kcal", 0), o.optInt("dist", 0)
                ))
            }
        } catch (e: Exception) { }
        return list
    }
    fun refDay(list: List<DayStat>): DayStat? = list.lastOrNull { it.sleepMin > 0 } ?: list.lastOrNull()
}
