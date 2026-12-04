package com.hulibuld.healthhub

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class PItem(val title: String, val time: String, val dur: Int, val repeat: String)
data class Plugin(val id: String, val name: String, val emoji: String, val kind: String, val desc: String, val items: List<PItem>)
data class NpmPkg(val name: String, val version: String, val desc: String)

object PluginRepo {
    fun load(prefs: Prefs): MutableList<Plugin> {
        val out = mutableListOf<Plugin>()
        val arr = try { JSONArray(prefs.pluginsRaw) } catch (e: Exception) { JSONArray() }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val its = mutableListOf<PItem>()
            val ia = o.optJSONArray("items") ?: JSONArray()
            for (j in 0 until ia.length()) {
                val io = ia.optJSONObject(j) ?: continue
                its.add(PItem(io.optString("title"), io.optString("time"), io.optInt("dur", 0), io.optString("repeat", "daily")))
            }
            out.add(Plugin(o.optString("id", UUID.randomUUID().toString()), o.optString("name"), o.optString("emoji", "📦"),
                o.optString("kind", "plan"), o.optString("desc"), its))
        }
        return out
    }
    fun save(prefs: Prefs, list: List<Plugin>) {
        val arr = JSONArray()
        list.forEach { p ->
            val ia = JSONArray()
            p.items.forEach { ia.put(JSONObject().put("title", it.title).put("time", it.time).put("dur", it.dur).put("repeat", it.repeat)) }
            arr.put(JSONObject().put("id", p.id).put("name", p.name).put("emoji", p.emoji).put("kind", p.kind).put("desc", p.desc).put("items", ia))
        }
        prefs.pluginsRaw = arr.toString()
    }
    fun add(prefs: Prefs, p: Plugin) { val l = load(prefs); l.add(p.copy(id = UUID.randomUUID().toString())); save(prefs, l) }
    fun remove(prefs: Prefs, id: String) { val l = load(prefs); l.removeAll { it.id == id }; save(prefs, l) }
    fun skinInstalled(prefs: Prefs): Boolean = load(prefs).any { it.kind == "skin" }
}

object Market {
    fun curated(): List<Plugin> = listOf(
        Plugin("", "考研时间表", "🎯", "plan", "英语 / 专业课 / 政治 / 复盘 四段式",
            listOf(PItem("英语 · 单词+长难句", "07:00", 45, "daily"), PItem("专业课 · 教材精读", "09:00", 90, "daily"), PItem("政治 · 客观题", "14:00", 60, "daily"), PItem("复盘 + 错题", "21:00", 30, "daily"))),
        Plugin("", "番茄学习", "🍅", "habit", "25 分钟专注 + 5 分钟休息",
            listOf(PItem("番茄钟 25 分钟", "09:00", 25, "daily"), PItem("休息 5 分钟", "09:25", 5, "daily"), PItem("番茄钟 25 分钟", "09:30", 25, "daily"))),
        Plugin("", "健身计划", "💪", "habit", "每周三练力量 + 有氧",
            listOf(PItem("力量训练", "19:30", 45, "weekly"), PItem("有氧 / 快走", "20:30", 30, "weekly"))),
        Plugin("", "读书进度", "📖", "habit", "每天阅读 30 分钟",
            listOf(PItem("阅读 30 分钟", "21:30", 30, "daily"))),
        Plugin("", "早睡习惯", "🌙", "habit", "23:00 前上床",
            listOf(PItem("准备睡觉", "22:40", 0, "daily"), PItem("上床", "23:00", 0, "daily"))),
        Plugin("", "修真皮肤", "🧙", "skin", "给成长卡换一层装饰主题（境界 / 灵气），只换皮不改数据，可随时卸载",
            emptyList())
    )

    fun searchNpm(kw: String): List<NpmPkg> {
        val url = "https://registry.npmjs.org/-/v1/search?text=" + java.net.URLEncoder.encode(kw, "UTF-8") + "&size=30"
        val txt = Net.get(url)
        val out = mutableListOf<NpmPkg>()
        try {
            val arr = JSONObject(txt).optJSONArray("objects") ?: return out
            for (i in 0 until arr.length()) {
                val pk = arr.optJSONObject(i)?.optJSONObject("package") ?: continue
                out.add(NpmPkg(pk.optString("name"), pk.optString("version"), pk.optString("description")))
            }
        } catch (_: Exception) { }
        return out
    }

    fun installNpm(name: String): Plugin? {
        val cands = listOf(
            "https://unpkg.com/$name/life-plugin.json",
            "https://unpkg.com/$name/plugin.json",
            "https://unpkg.com/$name/package.json"
        )
        for (u in cands) {
            try {
                val txt = Net.get(u)
                if (txt.isBlank()) continue
                var o = JSONObject(txt)
                o.optJSONObject("life")?.let { o = it }
                o.optJSONObject("plugin")?.let { o = it }
                val nm = o.optString("name")
                if (nm.isBlank()) continue
                val its = mutableListOf<PItem>()
                val ia = o.optJSONArray("items") ?: JSONArray()
                for (j in 0 until ia.length()) {
                    val io = ia.optJSONObject(j) ?: continue
                    its.add(PItem(io.optString("title"), io.optString("time"), io.optInt("dur", 0), io.optString("repeat", "daily")))
                }
                return Plugin("", nm, o.optString("emoji", "📦"), o.optString("kind", "plan"), o.optString("desc", "npm 安装"), its)
            } catch (_: Exception) { }
        }
        return null
    }
}
