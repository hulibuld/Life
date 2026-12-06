package com.hulibuld.healthhub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class DayStat(
    val date: String, val steps: Int, val sleepMin: Int, val sleepScore: Int,
    val hrAvg: Int, val spo2: Int, val stress: Int, val activeKcal: Int, val dist: Int,
    val totalKcal: Int = 0, val floors: Int = 0, val activeMin: Int = 0, val asleepMin: Int = 0,
    val deep: Int = 0, val light: Int = 0, val rem: Int = 0, val hrMin: Int = 0, val hrMax: Int = 0
)
data class TaskItem(val id: String, val title: String, val time: String, val done: Boolean)
data class Workout(val date: String, val type: String, val min: Int, val dist: Int, val kcal: Int, val hr: Int, val maxhr: Int)
data class BodyStat(val date: String, val weight: Double, val bmi: Double)

class Prefs(ctx: Context) {
    private val app = ctx.applicationContext
    private val sp = app.getSharedPreferences("life", Context.MODE_PRIVATE)
    private fun authFile() = File(app.filesDir, "mi_auth.txt")
    private fun extAuthFile(): File = File(app.getExternalFilesDir(null) ?: app.filesDir, "mi_auth.txt")
    private fun readAuthFile(f: File): Pair<String, String> = try {
        if (!f.exists()) "" to "" else {
            val l = f.readLines()
            (l.getOrNull(0)?.trim().orEmpty()) to (l.getOrNull(1)?.trim().orEmpty())
        }
    } catch (e: Exception) { "" to "" }
    private fun readAuth(): Pair<String, String> {
        val a = readAuthFile(authFile())
        if (a.first.isNotBlank() || a.second.isNotBlank()) return a
        return readAuthFile(extAuthFile())
    }
    private fun writeAuth(u: String, p: String) {
        try { authFile().writeText(u + "\n" + p) } catch (e: Exception) { }
        try { extAuthFile().writeText(u + "\n" + p) } catch (e: Exception) { }
    }
    private fun rawUid() = sp.getString("miUid", "") ?: ""
    private fun rawPass() = sp.getString("miPass", "") ?: ""
    var theme: String
        get() = sp.getString("theme", "auto") ?: "auto"
        set(v) { sp.edit().putString("theme", v).apply() }
    var fontStep: Int
        get() = sp.getInt("fontStep", 2)
        set(v) { sp.edit().putInt("fontStep", v).apply() }
    var name: String
        get() = sp.getString("name", "你") ?: "你"
        set(v) { sp.edit().putString("name", v).apply() }
    var bio: String
        get() = sp.getString("bio", "") ?: ""
        set(v) { sp.edit().putString("bio", v).apply() }
    var provider: String
        get() = sp.getString("provider", "openai") ?: "openai"
        set(v) { sp.edit().putString("provider", v).apply() }
    fun defaultBase(p: String): String = when (p) {
        "anthropic" -> "https://api.anthropic.com"
        "gemini" -> "https://generativelanguage.googleapis.com"
        else -> "https://api.openai.com/v1"
    }
    fun defaultModel(p: String): String = when (p) {
        "anthropic" -> "claude-3-5-sonnet-latest"
        "gemini" -> "gemini-2.0-flash"
        else -> "gpt-4o-mini"
    }
    var baseUrl: String
        get() = (sp.getString(provider + "_base", "") ?: "").ifBlank { if (provider == "openai") sp.getString("baseUrl", "") ?: "" else "" }
        set(v) { sp.edit().putString(provider + "_base", v).apply() }
    var model: String
        get() = (sp.getString(provider + "_model", "") ?: "").ifBlank { if (provider == "openai") sp.getString("model", "") ?: "" else "" }
        set(v) { sp.edit().putString(provider + "_model", v).apply() }
    var apiKey: String
        get() = (sp.getString(provider + "_key", "") ?: "").ifBlank { if (provider == "openai") sp.getString("apiKey", "") ?: "" else "" }
        set(v) { sp.edit().putString(provider + "_key", v).apply() }
    var avatarPath: String
        get() = sp.getString("avatarPath", "") ?: ""
        set(v) { sp.edit().putString("avatarPath", v).apply() }
    var coachName: String
        get() = sp.getString("coachName", "Life 教练") ?: "Life 教练"
        set(v) { sp.edit().putString("coachName", v).apply() }
    var coachAvatar: String
        get() = sp.getString("coachAvatar", "") ?: ""
        set(v) { sp.edit().putString("coachAvatar", v).apply() }
    var effort: Int
        get() = sp.getInt("effort", 1)
        set(v) { sp.edit().putInt("effort", v).apply() }
    fun modelOf(p: String): String = (sp.getString(p + "_model", "") ?: "").ifBlank { if (p == "openai") sp.getString("model", "") ?: "" else "" }
    fun keyOf(p: String): String = (sp.getString(p + "_key", "") ?: "").ifBlank { if (p == "openai") sp.getString("apiKey", "") ?: "" else "" }
    fun baseOf(p: String): String = (sp.getString(p + "_base", "") ?: "").ifBlank { if (p == "openai") sp.getString("baseUrl", "") ?: "" else "" }
    var miUid: String
        get() = rawUid().ifBlank { readAuth().first }
        set(v) { sp.edit().putString("miUid", v).apply(); writeAuth(v, rawPass().ifBlank { readAuth().second }) }
    var miPass: String
        get() = rawPass().ifBlank { readAuth().second }
        set(v) { sp.edit().putString("miPass", v).apply(); writeAuth(rawUid().ifBlank { readAuth().first }, v) }

    var pluginsRaw: String
        get() = sp.getString("plugins", "[]") ?: "[]"
        set(v) { sp.edit().putString("plugins", v).apply() }

    var chatDigest: String
        get() = sp.getString("chatDigest", "") ?: ""
        set(v) { sp.edit().putString("chatDigest", v).apply() }

    /** 当日心情，1..5，0 表示没记。 */
    fun moodOf(date: String): Int = sp.getInt("mood_$date", 0)
    fun setMood(date: String, v: Int) { sp.edit().putInt("mood_$date", v).apply() }

    // 每日目标（步数 / 活动分钟 / 睡眠 / 喝水）
    var goalSteps: Int
        get() = sp.getInt("goalSteps", 8000)
        set(v) { sp.edit().putInt("goalSteps", v).apply() }
    var goalActiveMin: Int
        get() = sp.getInt("goalActiveMin", 30)
        set(v) { sp.edit().putInt("goalActiveMin", v).apply() }
    var goalSleepTenths: Int
        get() = sp.getInt("goalSleepTenths", 80)
        set(v) { sp.edit().putInt("goalSleepTenths", v).apply() }
    val goalSleepH: Float get() = goalSleepTenths / 10f
    var goalWaterMl: Int
        get() = sp.getInt("goalWaterMl", 2000)
        set(v) { sp.edit().putInt("goalWaterMl", v).apply() }

    fun weightLog(): MutableList<Pair<String, Double>> {
        val raw = sp.getString("weightLog", "") ?: ""
        val out = mutableListOf<Pair<String, Double>>()
        if (raw.isBlank()) return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(o.optString("d") to o.optDouble("w", 0.0))
            }
        } catch (e: Exception) { }
        return out
    }
    fun addWeight(date: String, w: Double) {
        val list = weightLog().toMutableList()
        list.removeAll { it.first == date }
        list.add(date to w)
        val arr = JSONArray(); list.forEach { arr.put(JSONObject().put("d", it.first).put("w", it.second)) }
        sp.edit().putString("weightLog", arr.toString()).apply()
    }

    fun insightOf(date: String): String = sp.getString("insight_$date", "") ?: ""
    fun setInsight(date: String, t: String) { sp.edit().putString("insight_$date", t).apply() }

    fun waterOf(date: String): Int = sp.getInt("water_$date", 0)
    fun addWater(date: String, ml: Int) {
        val v = (waterOf(date) + ml).coerceAtLeast(0)
        sp.edit().putInt("water_$date", v).apply()
    }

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

    fun healthTiles(): MutableList<HealthTile> {
        val raw = sp.getString("healthTiles", "") ?: ""
        if (raw.isBlank()) return defaultHealthTiles()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<HealthTile>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(HealthTile(o.optString("m"), o.optString("s", "1x1")))
            }
            if (out.isEmpty()) defaultHealthTiles() else out
        } catch (e: Exception) { defaultHealthTiles() }
    }
    fun saveHealthTiles(list: List<HealthTile>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("m", it.metric).put("s", it.span)) }
        sp.edit().putString("healthTiles", arr.toString()).apply()
    }

    fun homeWidgets(): MutableList<String> {
        val raw = sp.getString("homeWidgets", "") ?: ""
        if (raw.isBlank()) return mutableListOf("growth", "scores", "habits", "focus", "reminder", "tasks")
        return try {
            val arr = JSONArray(raw); val out = mutableListOf<String>()
            for (i in 0 until arr.length()) out.add(arr.optString(i))
            if (out.isEmpty()) mutableListOf("growth", "scores", "habits", "focus", "reminder", "tasks") else out
        } catch (e: Exception) { mutableListOf("growth", "scores", "habits", "focus", "reminder", "tasks") }
    }
    fun saveHomeWidgets(list: List<String>) {
        val arr = JSONArray(); list.forEach { arr.put(it) }
        sp.edit().putString("homeWidgets", arr.toString()).apply()
    }
    /** 首次升级时把「习惯」卡片插进今天页，只做一次。 */
    fun ensureHabitsWidget() {
        if (sp.getBoolean("habitsWidgetSeeded", false)) return
        val list = homeWidgets()
        if ("habits" !in list) {
            val nl = list.toMutableList()
            nl.add(1.coerceAtMost(nl.size), "habits")
            saveHomeWidgets(nl)
        }
        sp.edit().putBoolean("habitsWidgetSeeded", true).apply()
    }
    /** 首次升级时把「三分数」卡片插进今天页，只做一次。 */
    fun ensureScoresWidget() {
        if (sp.getBoolean("scoresWidgetSeeded", false)) return
        val list = homeWidgets()
        if ("scores" !in list) {
            val nl = list.toMutableList()
            nl.add(1.coerceAtMost(nl.size), "scores")
            saveHomeWidgets(nl)
        }
        sp.edit().putBoolean("scoresWidgetSeeded", true).apply()
    }
    /** 首次升级时把「每日目标」环卡插进今天页，只做一次。 */
    fun ensureRingsWidget() {
        if (sp.getBoolean("ringsWidgetSeeded", false)) return
        val list = homeWidgets()
        if ("rings" !in list) {
            val nl = list.toMutableList()
            nl.add(0, "rings")
            saveHomeWidgets(nl)
        }
        sp.edit().putBoolean("ringsWidgetSeeded", true).apply()
    }
    private fun defaultHealthTiles(): MutableList<HealthTile> = mutableListOf(
        HealthTile("steps"), HealthTile("sleep"), HealthTile("kcal"), HealthTile("stress"),
        HealthTile("dist"), HealthTile("hr"), HealthTile("focus"), HealthTile("weight"),
        HealthTile("spo2"), HealthTile("floors")
    )
}

object HealthRepo {
    fun file(ctx: Context) = File(ctx.filesDir, "health_live.json")

    // 内存缓存：文件没变就不重复读盘 + 解析，切页不再卡。
    private var listKey = ""
    private var listCache: List<DayStat> = emptyList()
    private var rootKey = ""
    private var rootCache: JSONObject? = null

    fun invalidate() { listKey = ""; rootKey = "" }

    private fun keyOf(ctx: Context): String {
        val f = file(ctx)
        return if (f.exists()) "f:" + f.lastModified() + ":" + f.length() else "asset"
    }

    private fun readText(ctx: Context): String = try {
        val f = file(ctx)
        if (f.exists()) f.readText() else ctx.assets.open("health_snapshot.json").bufferedReader().use { it.readText() }
    } catch (e: Exception) { "" }

    fun load(ctx: Context): List<DayStat> {
        val key = keyOf(ctx)
        if (key == listKey) return listCache
        val txt = readText(ctx)
        val list = mutableListOf<DayStat>()
        try {
            val root = JSONObject(txt)
            val tl = root.optJSONArray("timeline")
            if (tl != null) {
                for (i in 0 until tl.length()) {
                    val o = tl.optJSONObject(i) ?: continue
                    list.add(DayStat(
                        o.optString("date"), o.optInt("steps", 0), o.optInt("sleep_min", 0),
                        o.optInt("sleep_score", 0), o.optInt("hr_avg", 0), o.optInt("spo2", 0),
                        o.optInt("stress", 0), o.optInt("active_kcal", 0), o.optInt("dist", 0),
                        o.optInt("total_kcal", 0), o.optInt("floors", 0), o.optInt("active_min", 0),
                        o.optInt("asleep_min", 0), o.optInt("deep", 0), o.optInt("light", 0),
                        o.optInt("rem", 0), o.optInt("hr_min", 0), o.optInt("hr_max", 0)
                    ))
                }
            }
        } catch (e: Exception) { }
        listKey = key; listCache = list
        return list
    }

    fun refDay(list: List<DayStat>): DayStat? = list.lastOrNull { it.sleepMin > 0 } ?: list.lastOrNull()

    private fun root(ctx: Context): JSONObject? {
        val key = keyOf(ctx)
        if (key == rootKey) return rootCache
        val o = try { JSONObject(readText(ctx)) } catch (e: Exception) { null }
        rootKey = key; rootCache = o
        return o
    }

    fun workouts(ctx: Context): List<Workout> {
        val arr = root(ctx)?.optJSONArray("workouts") ?: return emptyList()
        val out = mutableListOf<Workout>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(Workout(o.optString("date"), o.optString("type"), o.optInt("min", 0),
                o.optInt("dist", 0), o.optInt("kcal", 0), o.optInt("hr", 0), o.optInt("maxhr", 0)))
        }
        return out
    }
    fun body(ctx: Context): List<BodyStat> {
        val arr = root(ctx)?.optJSONArray("body") ?: return emptyList()
        val out = mutableListOf<BodyStat>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(BodyStat(o.optString("date"), o.optDouble("weight", 0.0), o.optDouble("bmi", 0.0)))
        }
        return out
    }
    fun latestWeight(ctx: Context): Double = body(ctx).lastOrNull()?.weight ?: 0.0
}
