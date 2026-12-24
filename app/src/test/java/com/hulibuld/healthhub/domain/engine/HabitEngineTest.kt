package com.hulibuld.healthhub.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HabitEngineTest {

    @Test
    fun halfLifeStrengthHitsFiftyPercentAfter13Days() {
        val start = LocalDate.of(2026, 12, 1)
        val today = start.plusDays(12) // 13 days inclusive
        val habit = HabitDefinition("h1", HabitType.BUILD, HabitSchedule.Daily, 1.0, null, start)
        val logs = (0L..12L).map { HabitLogEntry(start.plusDays(it), 1.0) }
        val stats = HabitEngine.evaluate(habit, logs, today)
        assertEquals(50.0, stats.strengthPercent, 0.5)
        assertEquals(13, stats.currentStreak)
        assertEquals(13, stats.longestStreak)
    }

    @Test
    fun minimumViableFloorPreservesStreakAndStrength() {
        val start = LocalDate.of(2026, 12, 1)
        val today = start.plusDays(4)
        val habit = HabitDefinition("h2", HabitType.MEASURE, HabitSchedule.Daily, targetVal = 30.0, minTargetVal = 10.0, startDate = start)
        val logs = listOf(
            HabitLogEntry(start, 30.0),
            HabitLogEntry(start.plusDays(1), 30.0),
            HabitLogEntry(start.plusDays(2), 10.0), // low-energy floor
            HabitLogEntry(start.plusDays(3), 30.0),
            HabitLogEntry(start.plusDays(4), 30.0)
        )
        val stats = HabitEngine.evaluate(habit, logs, today)
        assertEquals(5, stats.currentStreak)
        assertEquals(DayStatus.COMPLETED, stats.todayStatus)
        assertTrue(stats.strengthPercent > 15.0)
    }

    @Test
    fun vacationPausesWithoutBreakingStreak() {
        val start = LocalDate.of(2026, 12, 1)
        val habit = HabitDefinition(
            id = "h3",
            type = HabitType.BUILD,
            schedule = HabitSchedule.Daily,
            startDate = start,
            vacationUntil = start.plusDays(3)
        )
        val logs = listOf(
            HabitLogEntry(start.plusDays(4), 1.0),
            HabitLogEntry(start.plusDays(5), 1.0)
        )
        val stats = HabitEngine.evaluate(habit, logs, start.plusDays(5))
        assertEquals(2, stats.currentStreak)
        assertEquals(16, stats.heatmap16Weeks.size)
        assertEquals(7, stats.heatmap16Weeks.first().size)
    }
}
