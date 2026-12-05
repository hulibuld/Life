package com.hulibuld.healthhub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.pow

/** 习惯可选的配色（圆点/格子/进度都用它）。整体走黑白灰，少量低饱和色点缀。 */
val HabitColors = listOf(
    0xFF1C1C1E, 0xFF48484A, 0xFF6E6E73, 0xFF8A8A8E,
    0xFFAEAEB2, 0xFF5E6B57, 0xFF7A5F5A, 0xFF6B6470
)

/** 习惯可选的图标（emoji，零资源、跨主题稳）。 */
val HabitEmojis = listOf(
    "🏃", "💧", "📖", "🧘", "💊", "🥗", "😴", "✍️",
    "🎯", "🚭", "🍎", "🏋️", "🧹", "💰", "🎵", "🌱", "🦷", "☀️"
)

/**
 * 一个习惯。
 * type: build=养成（做到打勾）、avoid=戒除（保持不打勾/记一次反复）、amount=计量（达到当日目标算完成）
 * schedule: daily=每天、weekly=每周 N 次、weekdays=指定星期几、interval=每隔 N 天
 * entries: 日期 -> 次数/数值，存在即代表当天有用量；戒除类存在即代表当天记账（反复）
 */
data class Habit(
    val id: String,
    val name: String,
    val emoji: String,
    val colorIdx: Int,
    val type: String = "build",
    val schedule: String = "daily",
    val weeklyTarget: Int = 3,
    val weekdayMask: Int = 0b1111111,
    val intervalN: Int = 2,
    val unit: String = "次",
    val goal: Int = 1,
    val createdAt: String,
    val archived: Boolean = false,
    val vacationUntil: String = "",
    val entries: Map<String, Int> = emptyMap()
) {
    fun colorLong(): Long = HabitColors[colorIdx.coerceIn(0, HabitColors.size - 1)]

    fun scheduleLabel(): String = when (schedule) {
        "weekly" -> "每周 $weeklyTarget 次"
        "weekdays" -> {
            val names = "一二三四五六日"
            val on = (0..6).filter { weekdayMask and (1 shl it) != 0 }.joinToString("") { names[it].toString() }
            "周 $on"
        }
        "interval" -> "每 $intervalN 天"
        else -> "每天"
    }

    fun typeLabel(): String = when (type) {
        "avoid" -> "戒除"
        "amount" -> "计量"
        else -> "养成"
    }
}

/** 日期工具，统一 yyyy-MM-dd 字符串比较与位移。 */
object Days {
    private fun fmt() = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    fun today(): String = fmt().format(Date())
    fun parse(d: String): Date = try { fmt().parse(d) ?: Date() } catch (e: Exception) { Date() }
    fun fmtDate(d: Date): String = fmt().format(d)

    fun shift(date: String, delta: Int): String {
        val c = Calendar.getInstance(); c.time = parse(date); c.add(Calendar.DAY_OF_MONTH, delta)
        return fmtDate(c.time)
    }

    /** b - a 的天数差（都以零点算）。 */
    fun diff(a: String, b: String): Int {
        val ca = Calendar.getInstance(); ca.time = parse(a)
        ca.set(Calendar.HOUR_OF_DAY, 0); ca.set(Calendar.MINUTE, 0); ca.set(Calendar.SECOND, 0); ca.set(Calendar.MILLISECOND, 0)
        val cb = Calendar.getInstance(); cb.time = parse(b)
        cb.set(Calendar.HOUR_OF_DAY, 0); cb.set(Calendar.MINUTE, 0); cb.set(Calendar.SECOND, 0); cb.set(Calendar.MILLISECOND, 0)
        return ((cb.timeInMillis - ca.timeInMillis) / 86400000L).toInt()
    }

    /** 0=周一 … 6=周日 */
    fun weekday(date: String): Int {
        val c = Calendar.getInstance(); c.time = parse(date)
        return (c.get(Calendar.DAY_OF_WEEK) + 5) % 7
    }

    fun weekStart(date: String): String = shift(date, -weekday(date))
    fun monthDay(date: String): Int {
        val c = Calendar.getInstance(); c.time = parse(date); return c.get(Calendar.DAY_OF_MONTH)
    }
}

/** 一个评分周期：单日（daily/weekdays/interval）或整周（weekly）。 */
data class HabitPeriod(
    val key: String,
    val date: String,
    val dates: List<String>,
    val ongoing: Boolean,
    val success: Boolean
)

data class HabitStats(
    val strength: Int,
    val streak: Int,
    val best: Int,
    val rate30: Int,
    val totalDone: Int,
    val todayDone: Boolean,
    val todayValue: Int,
    val periods: List<HabitPeriod>
)

/**
 * 习惯评分引擎。
 * 强度分：每过一个周期，做到就朝 100 逼近、没做到就按比例回落，13 个周期折半——
 * 长期稳定比偶尔爆发更值钱，也能自然遗忘很久没碰的习惯。
 */
object HabitEngine {

    fun isExpected(h: Habit, date: String): Boolean {
        val today = Days.today()
        if (date > today) return false
        if (date < h.createdAt) return false
        if (h.vacationUntil.isNotBlank() && date <= h.vacationUntil) return false
        return when (h.schedule) {
            "weekdays" -> (h.weekdayMask and (1 shl Days.weekday(date))) != 0
            "interval" -> (Days.diff(h.createdAt, date) % h.intervalN.coerceAtLeast(1)) == 0
            else -> true
        }
    }

    /** 某一天这个习惯算不算「完成」。 */
    fun dayDone(h: Habit, date: String): Boolean {
        val v = h.entries[date] ?: 0
        return when (h.type) {
            "avoid" -> v == 0
            "amount" -> v >= h.goal.coerceAtLeast(1)
            else -> v > 0
        }
    }

    fun periods(h: Habit, today: String = Days.today()): List<HabitPeriod> {
        val out = ArrayList<HabitPeriod>()
        if (h.schedule == "weekly") {
            var wk = Days.weekStart(h.createdAt)
            val cur = Days.weekStart(today)
            while (wk <= cur) {
                val dates = (0..6).map { Days.shift(wk, it) }
                val weekEnd = Days.shift(wk, 6)
                val paused = h.vacationUntil.isNotBlank() && weekEnd <= h.vacationUntil
                if (!paused) {
                    val cnt = dates.count { (h.entries[it] ?: 0) > 0 }
                    val success = if (h.type == "avoid") dates.none { (h.entries[it] ?: 0) > 0 }
                    else cnt >= h.weeklyTarget.coerceAtLeast(1)
                    out.add(HabitPeriod(wk, wk, dates, wk == cur, success))
                }
                wk = Days.shift(wk, 7)
            }
        } else {
            var d = if (h.createdAt > today) today else h.createdAt
            while (d <= today) {
                if (isExpected(h, d)) out.add(HabitPeriod(d, d, listOf(d), d == today, dayDone(h, d)))
                d = Days.shift(d, 1)
            }
        }
        return out
    }

    fun eval(h: Habit, today: String = Days.today()): HabitStats {
        val ps = periods(h, today)
        // 以「一个周期」为一次重复来计分（每天/每周/每隔N天，一次就是一次），13 次重复折半。
        val mult = 0.5.pow(1.0 / 13.0)
        val up = 1.0 - mult
        var score = 0.0
        for (p in ps) { if (p.success) score += (1 - score) * up else score *= mult }

        var streak = 0
        for (i in ps.indices.reversed()) {
            val p = ps[i]
            if (p.ongoing && !p.success) continue // 今天还没做，不算断
            if (p.success) streak++ else break
        }

        var best = 0; var run = 0
        for (p in ps) { if (p.success) { run++; if (run > best) best = run } else run = 0 }

        val cutoff = Days.shift(today, -30)
        val recent = ps.filter { it.date >= cutoff }
        val rate = if (recent.isEmpty()) 0 else recent.count { it.success } * 100 / recent.size

        val cur = ps.lastOrNull()
        return HabitStats(
            strength = (score * 100).toInt().coerceIn(0, 100),
            streak = streak, best = best, rate30 = rate,
            totalDone = ps.count { it.success },
            todayDone = cur?.success ?: false,
            todayValue = h.entries[today] ?: 0,
            periods = ps
        )
    }

    /** 一个习惯近 days 天（含今天）的逐日状态，给列表小圆点/热力图用。 */
    fun recentDays(h: Habit, days: Int): List<Pair<String, Int>> {
        val today = Days.today()
        val out = ArrayList<Pair<String, Int>>(days)
        for (i in days - 1 downTo 0) {
            val d = Days.shift(today, -i)
            val v = h.entries[d] ?: 0
            val level = when {
                !isExpected(h, d) -> -1          // 非排期日
                h.type == "avoid" -> if (v == 0) 2 else 0
                h.type == "amount" -> if (v >= h.goal.coerceAtLeast(1)) 2 else if (v > 0) 1 else 0
                else -> if (v > 0) 2 else 0
            }
            out.add(d to level)
        }
        return out
    }
}

/** 习惯的本地账本，全部存 SharedPreferences，不上传。 */
object HabitRepo {
    private const val NAME = "habits"
    private fun sp(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun load(ctx: Context): MutableList<Habit> {
        val raw = sp(ctx).getString("list", "") ?: ""
        val out = mutableListOf<Habit>()
        if (raw.isBlank()) return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val entries = mutableMapOf<String, Int>()
                o.optJSONObject("entries")?.let { eo -> for (k in eo.keys()) entries[k] = eo.optInt(k, 0) }
                out.add(
                    Habit(
                        id = o.optString("id"),
                        name = o.optString("name"),
                        emoji = o.optString("emoji", "🎯"),
                        colorIdx = o.optInt("colorIdx", 0),
                        type = o.optString("type", "build"),
                        schedule = o.optString("schedule", "daily"),
                        weeklyTarget = o.optInt("weeklyTarget", 3),
                        weekdayMask = o.optInt("weekdayMask", 0b1111111),
                        intervalN = o.optInt("intervalN", 2),
                        unit = o.optString("unit", "次"),
                        goal = o.optInt("goal", 1),
                        createdAt = o.optString("createdAt", Days.today()),
                        archived = o.optBoolean("archived", false),
                        vacationUntil = o.optString("vacationUntil", ""),
                        entries = entries
                    )
                )
            }
        } catch (e: Exception) { }
        return out
    }

    fun save(ctx: Context, list: List<Habit>) {
        val arr = JSONArray()
        for (h in list) {
            val eo = JSONObject()
            for ((k, v) in h.entries) eo.put(k, v)
            arr.put(
                JSONObject()
                    .put("id", h.id).put("name", h.name).put("emoji", h.emoji)
                    .put("colorIdx", h.colorIdx).put("type", h.type).put("schedule", h.schedule)
                    .put("weeklyTarget", h.weeklyTarget).put("weekdayMask", h.weekdayMask)
                    .put("intervalN", h.intervalN).put("unit", h.unit).put("goal", h.goal)
                    .put("createdAt", h.createdAt).put("archived", h.archived)
                    .put("vacationUntil", h.vacationUntil).put("entries", eo)
            )
        }
        sp(ctx).edit().putString("list", arr.toString()).apply()
    }

    fun upsert(ctx: Context, habit: Habit) {
        val list = load(ctx)
        val idx = list.indexOfFirst { it.id == habit.id }
        if (idx >= 0) list[idx] = habit else list.add(habit)
        save(ctx, list)
    }

    fun delete(ctx: Context, id: String) {
        val l = load(ctx); l.removeAll { it.id == id }; save(ctx, l)
    }

    fun toggle(ctx: Context, id: String, date: String): List<Habit> {
        val list = load(ctx)
        val i = list.indexOfFirst { it.id == id }
        if (i >= 0) {
            val h = list[i]
            val e = h.entries.toMutableMap()
            if (e.containsKey(date)) e.remove(date)
            else e[date] = if (h.type == "amount") h.goal.coerceAtLeast(1) else 1
            list[i] = h.copy(entries = e)
            save(ctx, list)
        }
        return list
    }

    fun setAmount(ctx: Context, id: String, date: String, amount: Int): List<Habit> {
        val list = load(ctx)
        val i = list.indexOfFirst { it.id == id }
        if (i >= 0) {
            val h = list[i]; val e = h.entries.toMutableMap()
            if (amount <= 0) e.remove(date) else e[date] = amount
            list[i] = h.copy(entries = e); save(ctx, list)
        }
        return list
    }

    fun todayScheduled(ctx: Context): List<Habit> =
        load(ctx).filter { !it.archived && HabitEngine.isExpected(it, Days.today()) }

    fun active(ctx: Context): List<Habit> = load(ctx).filter { !it.archived }
}
