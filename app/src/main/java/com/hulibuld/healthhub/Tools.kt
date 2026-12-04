package com.hulibuld.healthhub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 给 AI 教练用的「工具」：模型在回答前可以主动调用，读到真实健康/专注/待办数据。
 * 所有执行都在本机完成，数据不出设备（只有结果文本回传给所选模型）。
 */
object Tools {

    private fun schema(): JSONObject = JSONObject().put("type", "object").put("properties", JSONObject()).put("required", JSONArray())

    private fun schemaWith(props: JSONObject): JSONObject =
        JSONObject().put("type", "object").put("properties", props).put("required", JSONArray())

    private fun intProp(desc: String): JSONObject =
        JSONObject().put("type", "integer").put("description", desc)

    private fun spec(name: String, desc: String, params: JSONObject): JSONObject =
        JSONObject().put("name", name).put("description", desc).put("parameters", params)

    /** 四个只读工具；顺序稳定，各协议复用同一份定义。 */
    fun specs(): List<JSONObject> = listOf(
        spec("get_health_summary", "读取最近一天的健康概览：日期、睡眠小时、睡眠分、步数、压力、静息心率、血氧、活动千卡。", schema()),
        spec("get_recent_days", "读取最近若干天的健康明细（日期、步数、睡眠分钟、压力），用于看趋势。", schemaWith(JSONObject().put("days", intProp("天数，1-30，默认 7")))),
        spec("get_focus_stats", "读取专注时长：今日分钟数、最近若干天每日分钟数、合计。用户问训练/学习投入或作息时先读这个。", schemaWith(JSONObject().put("days", intProp("天数，1-30，默认 14")))),
        spec("get_tasks", "读取今天还没完成的待办事项。", schema()),
        spec("get_cultivation", "读取修真成长状态：当前境界、累计修为、今日灵气、修炼效率、灵根与各功法等级。用户聊到修炼/境界/灵气时读这个。", schema())
    )

    fun label(name: String): String = when (name) {
        "get_health_summary" -> "健康概览"
        "get_recent_days" -> "近期数据"
        "get_focus_stats" -> "专注统计"
        "get_tasks" -> "待办"
        "get_cultivation" -> "修炼状态"
        else -> name
    }

    fun run(ctx: Context, prefs: Prefs, name: String, args: JSONObject): String = try {
        when (name) {
            "get_health_summary" -> healthSummary(ctx)
            "get_recent_days" -> recentDays(ctx, args.optInt("days", 7).coerceIn(1, 30))
            "get_focus_stats" -> focusStats(ctx, args.optInt("days", 14).coerceIn(1, 30))
            "get_tasks" -> tasks(prefs)
            "get_cultivation" -> cultivation(ctx, prefs)
            else -> "{\"error\":\"未知工具\"}"
        }
    } catch (e: Exception) {
        "{\"error\":\"${e.message ?: "读取失败"}\"}"
    }

    private fun healthSummary(ctx: Context): String {
        val list = HealthRepo.load(ctx)
        val ref = HealthRepo.refDay(list) ?: return "{\"empty\":true,\"msg\":\"本机暂无健康数据，请先在「我 → 小米数据同步」同步或在健康页查看。\"}"
        val o = JSONObject()
            .put("date", ref.date)
            .put("sleep_hours", "%.1f".format(ref.sleepMin / 60f))
            .put("sleep_min", ref.sleepMin)
            .put("sleep_score", ref.sleepScore)
            .put("steps", ref.steps)
            .put("stress", ref.stress)
            .put("hr_avg", ref.hrAvg)
            .put("spo2", ref.spo2)
            .put("active_kcal", ref.activeKcal)
            .put("distance_m", ref.dist)
        return o.toString()
    }

    private fun recentDays(ctx: Context, days: Int): String {
        val list = HealthRepo.load(ctx)
        if (list.isEmpty()) return "{\"empty\":true}"
        val arr = JSONArray()
        list.takeLast(days).forEach { d ->
            arr.put(JSONObject().put("date", d.date).put("steps", d.steps).put("sleep_min", d.sleepMin).put("stress", d.stress))
        }
        return JSONObject().put("days", arr).toString()
    }

    private fun focusStats(ctx: Context, days: Int): String {
        val recent = FocusStore.recent(ctx, days)
        val arr = JSONArray()
        recent.forEach { (d, m) -> arr.put(JSONObject().put("date", d).put("minutes", m)) }
        return JSONObject()
            .put("today_minutes", FocusStore.todayMinutes(ctx))
            .put("total_minutes", recent.sumOf { it.second })
            .put("days", arr)
            .toString()
    }

    private fun tasks(prefs: Prefs): String {
        val arr = JSONArray()
        prefs.tasks().filter { !it.done }.forEach { arr.put(JSONObject().put("title", it.title).put("time", it.time)) }
        return JSONObject().put("open_tasks", arr).toString()
    }

    private fun cultivation(ctx: Context, prefs: Prefs): String {
        val st = Cultivation.load(ctx, prefs)
        val gf = JSONArray()
        st.gongfa.forEach { gf.put(JSONObject().put("name", it.name).put("level", it.level).put("mult", it.mult)) }
        return JSONObject()
            .put("realm", st.realmName)
            .put("next_realm", st.nextName)
            .put("total_xiuwei", st.total)
            .put("today_lingqi", st.todayGain)
            .put("efficiency", "%.2f".format(st.efficiency))
            .put("spirit_root", st.rootName)
            .put("daoxin", "%.2f".format(st.daoXin))
            .put("gongfa", gf)
            .toString()
    }
}
