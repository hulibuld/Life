package com.hulibuld.healthhub

import android.content.Context

/** 当日三分数：效率 / 健康 / 心智，0–100。全部本地按现有数据推算，不外传。 */
data class DayScores(val efficiency: Int, val health: Int, val mind: Int)

object Scores {
    fun compute(ctx: Context, prefs: Prefs): DayScores {
        val list = HealthRepo.load(ctx)
        val ref = HealthRepo.refDay(list)
        val sleepH = (ref?.sleepMin ?: 0) / 60f
        val stress = ref?.stress ?: 0
        val steps = ref?.steps ?: 0
        val sleepScore = ref?.sleepScore ?: 0

        val health = if (ref == null) 0 else (
            minOf(1f, sleepH / 8f) * 0.50f +
                (1f - minOf(1f, stress / 100f)) * 0.25f +
                minOf(1f, steps / 9000f) * 0.25f
            ).times(100f).toInt().coerceIn(0, 100)

        val focusMin = FocusStore.todayMinutes(ctx)
        val doneTasks = prefs.tasks().count { it.done }
        val sched = HabitRepo.todayScheduled(ctx)
        val doneH = sched.count { HabitEngine.dayDone(it, Days.today()) }
        val habitRatio = if (sched.isEmpty()) 0f else doneH.toFloat() / sched.size
        val efficiency = (
            minOf(1f, focusMin / 60f) * 45f +
                minOf(1f, doneTasks / 4f) * 25f +
                habitRatio * 30f
            ).toInt().coerceIn(0, 100)

        val mood = prefs.moodOf(Days.today()) // 0..5
        val sleepQ = sleepScore / 100f
        val calm = 1f - minOf(1f, stress / 100f)
        val mindRaw = if (mood > 0) (mood / 5f) * 0.55f + sleepQ * 0.25f + calm * 0.20f
        else sleepQ * 0.55f + calm * 0.45f
        val mind = (mindRaw * 100).toInt().coerceIn(0, 100)

        return DayScores(efficiency, health, mind)
    }
}
