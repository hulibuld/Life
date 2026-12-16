package com.hulibuld.healthhub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 开动面板的存储。
 *
 * 设计前提：一个人的注意力在单位时间里是有上限的（大约每秒 50 比特），
 * 所以一件"开不了工"的事，通常不是缺意志力，而是三件事没说清：
 * 这件事具体做什么（清晰）、做它为什么值得（重要）、什么时候必须交（紧迫）。
 * 另外脑子里挂着没做的杂事会持续占用注意力，需要先倒空（清内存）。
 *
 * 这里不放"你行不行"的评分，只放两样东西：
 *  - 清空清单：脑子里挂着的事，写下来就算处理完，不用做。
 *  - 下一次开工要写的四格：一句话动作 / 不做一年后在哪 / 做成变成谁 / 截止时间。
 *
 * 存 SharedPreferences，键名带日期，跨天自动清空，不累积历史噪音。
 */
object LaunchStore {
    private const val NAME = "life_launch"

    data class BrainDump(val text: String, val at: Long)
    data class Plan(
        val action: String = "",
        val ifNot: String = "",
        val ifYes: String = "",
        val deadline: String = "",
    )

    private fun sp(ctx: Context) = ctx.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE)
    fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun dumpOf(ctx: Context, date: String = todayKey()): List<BrainDump> {
        val raw = sp(ctx).getString("dump_$date", "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (e: Exception) { JSONArray() }
        val out = mutableListOf<BrainDump>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val t = o.optString("t").trim()
            if (t.isNotEmpty()) out.add(BrainDump(t, o.optLong("at")))
        }
        return out
    }

    fun addDump(ctx: Context, text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val list = dumpOf(ctx).toMutableList()
        list.add(BrainDump(t, System.currentTimeMillis()))
        saveDump(ctx, list)
    }

    fun removeDump(ctx: Context, at: Long) {
        saveDump(ctx, dumpOf(ctx).filter { it.at != at })
    }

    private fun saveDump(ctx: Context, list: List<BrainDump>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("t", it.text).put("at", it.at)) }
        sp(ctx).edit().putString("dump_${todayKey()}", arr.toString()).apply()
    }

    fun planOf(ctx: Context, date: String = todayKey()): Plan {
        val raw = sp(ctx).getString("plan_$date", "") ?: ""
        if (raw.isBlank()) return Plan()
        val o = try { JSONObject(raw) } catch (e: Exception) { return Plan() }
        return Plan(
            action = o.optString("action"),
            ifNot = o.optString("ifNot"),
            ifYes = o.optString("ifYes"),
            deadline = o.optString("deadline"),
        )
    }

    fun savePlan(ctx: Context, p: Plan) {
        val o = JSONObject()
            .put("action", p.action.trim())
            .put("ifNot", p.ifNot.trim())
            .put("ifYes", p.ifYes.trim())
            .put("deadline", p.deadline.trim())
        sp(ctx).edit().putString("plan_${todayKey()}", o.toString()).apply()
    }

    /** 四格里至少要有一个字，否则面板视为"还没开动"。 */
    fun hasPlan(p: Plan): Boolean =
        p.action.isNotBlank() || p.ifNot.isNotBlank() || p.ifYes.isNotBlank() || p.deadline.isNotBlank()

    /** 写好的动作是否合格：动词开头、带数字、有终点。界面只提示不改写，交给用户自己判断。 */
    fun checkAction(a: String): List<String> {
        val s = a.trim()
        if (s.isEmpty()) return listOf("还没写")
        val tips = mutableListOf<String>()
        if (s.length < 6) tips.add("太短了，看不出做什么")
        if (!Regex("[0-9一二三四五六七八九十两]").containsMatchIn(s)) tips.add("缺数字（做几个/几页/几行）")
        if (!Regex("(做完|写完|背完|刷完|提交|发出|交|到第|完成|为止|以内|之内|一遍|看一遍)").containsMatchIn(s)) {
            tips.add("缺终点（做到什么程度算完）")
        }
        return tips
    }

    fun startTimer(ctx: Context) {
        sp(ctx).edit().putLong("timer_start_at", System.currentTimeMillis()).apply()
    }

    fun timerStartAt(ctx: Context): Long = sp(ctx).getLong("timer_start_at", 0L)

    /** 45 分钟一轮；返回尚未结束的那一轮的结束时刻，没有进行中的轮次就返回 null。 */
    fun timerActiveUntil(ctx: Context): Long? {
        val s = timerStartAt(ctx)
        if (s <= 0L) return null
        val until = s + 45L * 60L * 1000L
        return if (until > System.currentTimeMillis()) until else null
    }
}
