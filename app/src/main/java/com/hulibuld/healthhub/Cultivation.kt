package com.hulibuld.healthhub

import android.content.Context
import kotlin.random.Random

data class GongFa(val name: String, val tag: String, val level: Int, val mult: Double, val points: Long)
data class RealmInfo(val name: String, val need: Long)

data class CultState(
    val total: Long,
    val todayGain: Long,
    val todayRaw: Long,
    val realmIdx: Int,
    val realmName: String,
    val nextName: String,
    val realmNeed: Long,
    val nextNeed: Long,
    val progress: Float,
    val canBreak: Boolean,
    val daoXin: Double,
    val shenShi: Double,
    val efficiency: Double,
    val rootName: String,
    val rootMult: Double,
    val gongfa: List<GongFa>,
    val focusToday: Int,
    val dataDate: String
)

/**
 * 修炼系统：把健康数据与专注时长折算成修为，按境界成长。
 * 全部本地计算与存储，不上传。
 */
object Cultivation {

    // 境界台阶（累计修为门槛）。名称用通用修真术语。
    val realms: List<RealmInfo> = listOf(
        RealmInfo("炼气一层", 0L),
        RealmInfo("炼气三层", 250L),
        RealmInfo("炼气六层", 800L),
        RealmInfo("炼气九层", 1800L),
        RealmInfo("炼气大圆满", 3200L),
        RealmInfo("筑基初期", 5500L),
        RealmInfo("筑基中期", 8500L),
        RealmInfo("筑基后期", 12500L),
        RealmInfo("结丹期", 19000L),
        RealmInfo("元婴期", 30000L),
        RealmInfo("化神期", 48000L),
        RealmInfo("炼虚期", 75000L),
        RealmInfo("合体期", 115000L),
        RealmInfo("大乘期", 180000L)
    )

    private fun sp(ctx: Context) = ctx.getSharedPreferences("cultivation", Context.MODE_PRIVATE)

    private fun ensureRoot(ctx: Context): Pair<String, Double> {
        val s = sp(ctx)
        val name = s.getString("rootName", "") ?: ""
        if (name.isNotBlank()) return name to s.getFloat("rootMult", 1f).toDouble()
        val roll = Random.nextDouble(0.0, 1.0)
        val (n, m) = when {
            roll < 0.05 -> "天灵根" to 2.0
            roll < 0.25 -> "单灵根" to 1.6
            roll < 0.60 -> "双灵根" to 1.35
            roll < 0.85 -> "三灵根" to 1.15
            else -> "伪灵根" to 1.0
        }
        s.edit().putString("rootName", n).putFloat("rootMult", m.toFloat()).apply()
        return n to m
    }

    private fun gongFaOf(name: String, tag: String, points: Long, unit: Long): GongFa {
        val level = (1 + points / unit).coerceIn(1L, 10L).toInt()
        val mult = 1.0 + 0.1 * (level - 1)
        return GongFa(name, tag, level, mult, points)
    }

    fun load(ctx: Context, prefs: Prefs): CultState {
        val s = sp(ctx)
        val (rootName, rootMult) = ensureRoot(ctx)
        val list = HealthRepo.load(ctx)
        val ref = HealthRepo.refDay(list)
        val steps = ref?.steps ?: 0
        val kcal = ref?.activeKcal ?: 0
        val stress = ref?.stress ?: 0
        val sleepMin = ref?.sleepMin ?: 0
        val sleepScore = ref?.sleepScore ?: 0
        val focusToday = FocusStore.todayMinutes(ctx)

        // 功法：按历史累计的对应运动量成长
        val sumSteps = list.sumOf { it.steps.toLong() }
        val sumKcal = list.sumOf { it.activeKcal.toLong() }
        val focusAll = FocusStore.totalLast(ctx, 365).toLong()
        val sleepGood = list.count { it.sleepMin >= 420 }.toLong()
        val gongfa = listOf(
            gongFaOf("御风步", "步数", sumSteps / 1000L, 250L),
            gongFaOf("焚天劲", "力量 · 热量", sumKcal / 10L, 400L),
            gongFaOf("吐纳诀", "专注 · 吐纳", focusAll, 180L),
            gongFaOf("养神功", "睡眠 · 养神", sleepGood * 5L, 100L)
        )
        val gfMult = gongfa.map { it.mult }.average()

        val daoXin = (1.0 - stress / 200.0).coerceIn(0.6, 1.0)
        val shenShi = (1.0 + (sleepScore - 70) / 200.0).coerceIn(0.8, 1.3)
        val efficiency = rootMult * gfMult * daoXin * shenShi

        val sleepBonus = when { sleepMin >= 420 -> 40.0; sleepMin >= 360 -> 20.0; else -> 0.0 }
        val stressPenalty = when { stress >= 75 -> 30.0; stress >= 55 -> 12.0; else -> 0.0 }
        val rawToday = (steps * 0.02 + kcal * 0.3 + focusToday * 0.8 + sleepBonus - stressPenalty).coerceAtLeast(0.0)
        val todayGain = (rawToday * efficiency).toLong()

        // 跨天结算：把昨天的日结并入 base，今天是 base + 今日实时增量
        val today = FocusStore.todayKey()
        var base = s.getLong("base", 0L)
        val last = s.getString("lastDate", "") ?: ""
        if (last != today) {
            base += s.getLong("todayGain", 0L)
            s.edit().putLong("base", base).putString("lastDate", today).apply()
        }
        s.edit().putLong("todayGain", todayGain).apply()
        val total = base + todayGain

        var idx = s.getInt("realmIdx", 0).coerceIn(0, realms.size - 1)
        // 若历史上已远超当前台阶，自动抬到能承载的台阶（不自动跳，只保证显示不倒退为负进度）
        while (idx < realms.size - 1 && total >= realms[idx + 1].need && s.getBoolean("autoAdvance", false)) idx++

        val cur = realms[idx]
        val next = realms.getOrNull(idx + 1)
        val nextNeed = next?.need ?: cur.need
        val span = (nextNeed - cur.need).coerceAtLeast(1L)
        val progress = ((total - cur.need).toFloat() / span).coerceIn(0f, 1f)
        val canBreak = next != null && total >= next.need && daoXin >= 0.65

        return CultState(
            total = total, todayGain = todayGain, todayRaw = rawToday.toLong(),
            realmIdx = idx, realmName = cur.name,
            nextName = next?.name ?: "已至化境", realmNeed = cur.need, nextNeed = nextNeed,
            progress = progress, canBreak = canBreak,
            daoXin = daoXin, shenShi = shenShi, efficiency = efficiency,
            rootName = rootName, rootMult = rootMult, gongfa = gongfa,
            focusToday = focusToday, dataDate = ref?.date ?: "—"
        )
    }

    /** 尝试突破；返回是否成功。道心不稳（压力大）时不允许。 */
    fun breakthrough(ctx: Context, st: CultState): Boolean {
        if (!st.canBreak) return false
        val s = sp(ctx)
        s.edit().putInt("realmIdx", (st.realmIdx + 1).coerceAtMost(realms.size - 1)).apply()
        return true
    }
}
