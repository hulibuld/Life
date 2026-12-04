package com.hulibuld.healthhub

import android.content.Context

data class Milestone(val title: String, val done: Boolean)

data class GrowthState(
    val level: Int,
    val xpIntoLevel: Long,
    val xpForLevel: Long,
    val progress: Float,
    val totalXp: Long,
    val todayXp: Long,
    val streak: Int,
    val steps: Int,
    val stepGoal: Int,
    val focusMin: Int,
    val engagementBonus: Long,
    val activeMin: Int,
    val focusDwellMin: Int,
    val milestones: List<Milestone>,
    val dataDate: String
)

/**
 * 成长系统（健康 app 原生）：
 * 当天步数、活动热量、专注、睡眠、完成待办 → 成长值；
 * 另外「使用时长」和「待机看板停留时长」额外加成长值（待机权重更高）。
 * 事件带来的即时增减也计入今日成长值。全部本地计算。
 */
object Growth {

    val stepGoal = 5000

    private fun sp(ctx: Context) = ctx.getSharedPreferences("growth", Context.MODE_PRIVATE)

    /** 从 level 升到 level+1 需要的成长值（递增）。 */
    fun xpForLevel(level: Int): Long = 250L + (level - 1) * 150L

    fun load(ctx: Context, prefs: Prefs): GrowthState {
        val today = FocusStore.todayKey()
        val list = HealthRepo.load(ctx)
        val ref = list.lastOrNull() ?: HealthRepo.refDay(list)
        val steps = ref?.steps ?: 0
        val kcal = ref?.activeKcal ?: 0
        val sleepMin = ref?.sleepMin ?: 0
        val focus = FocusStore.todayMinutes(ctx)
        val doneTasks = prefs.tasks().count { it.done }
        val doneHabits = HabitRepo.todayScheduled(ctx).count { HabitEngine.dayDone(it, today) }

        val sleepBonus = when { sleepMin >= 420 -> 60.0; sleepMin >= 360 -> 30.0; else -> 0.0 }
        val baseFormula = steps * 0.03 + kcal * 0.4 + focus * 1.2 + sleepBonus + doneTasks * 8 + doneHabits * 6

        // 使用时长 / 待机停留时长加成（待机权重更高）
        val (activeSec, focusSec) = Engagement.secs(ctx)
        val activeMin = activeSec / 60
        val focusDwellMin = focusSec / 60
        val engagementBonus = ((activeMin * 0.3) + (focusDwellMin * 0.8)).toLong().coerceIn(0L, 300L)

        // 今日事件带来的增减
        val g = sp(ctx)
        val eventXp = if (g.getString("eventXpDate", "") == today) g.getLong("eventXp", 0L) else 0L

        val todayXp = (baseFormula + engagementBonus + eventXp).toLong().coerceAtLeast(0L)

        // 跨天结算：base 为截至昨天的累计，todayXp 随今天数据实时变化
        var base = g.getLong("base", 0L)
        val last = g.getString("lastDate", "") ?: ""
        if (last != today) {
            base += g.getLong("todayXp", 0L)
            g.edit().putLong("base", base).putString("lastDate", today).apply()
        }
        g.edit().putLong("todayXp", todayXp).apply()
        val total = base + todayXp

        var level = 1
        var remain = total
        while (remain >= xpForLevel(level) && level < 999) {
            remain -= xpForLevel(level)
            level++
        }
        val need = xpForLevel(level)
        val progress = (remain.toFloat() / need).coerceIn(0f, 1f)

        var streak = 0
        for (i in list.indices.reversed()) {
            val d = list[i]
            if (d.steps >= stepGoal || d.sleepMin >= 420) streak++ else break
        }

        val ever10k = list.any { it.steps >= 10000 } || steps >= 10000
        val milestones = listOf(
            Milestone("首次达标", list.any { it.steps >= stepGoal } || steps >= stepGoal),
            Milestone("步数破万", ever10k),
            Milestone("连续 3 天", streak >= 3),
            Milestone("连续 7 天", streak >= 7),
            Milestone("累计 5 千成长", total >= 5000),
            Milestone("今日专注 25 分", focus >= 25),
            Milestone("睡满 7 小时", sleepMin >= 420)
        )

        return GrowthState(
            level = level, xpIntoLevel = remain, xpForLevel = need, progress = progress,
            totalXp = total, todayXp = todayXp, streak = streak,
            steps = steps, stepGoal = stepGoal, focusMin = focus,
            engagementBonus = engagementBonus, activeMin = activeMin, focusDwellMin = focusDwellMin,
            milestones = milestones, dataDate = ref?.date ?: "—"
        )
    }
}
