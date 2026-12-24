package com.hulibuld.healthhub.domain.engine

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.pow

enum class HabitType { BUILD, QUIT, MEASURE }

sealed class HabitSchedule {
    data object Daily : HabitSchedule()
    data class WeeklyN(val timesPerWeek: Int) : HabitSchedule() {
        init { require(timesPerWeek in 1..7) { "timesPerWeek must be 1..7" } }
    }
    data class Weekdays(val days: Set<DayOfWeek>) : HabitSchedule() {
        init { require(days.isNotEmpty()) { "days must not be empty" } }
    }
    data class IntervalN(val everyDays: Int) : HabitSchedule() {
        init { require(everyDays >= 1) { "everyDays must be >= 1" } }
    }

    companion object {
        fun parse(type: String, param: String): HabitSchedule = when (type.uppercase()) {
            "WEEKLY_N" -> WeeklyN((param.toIntOrNull() ?: 3).coerceIn(1, 7))
            "WEEKDAYS" -> {
                val parsed = param.split(",").mapNotNull { it.trim().toIntOrNull() }
                    .filter { it in 1..7 }
                    .map { DayOfWeek.of(it) }
                    .toSet()
                Weekdays(parsed.ifEmpty { setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY) })
            }
            "INTERVAL_N" -> IntervalN((param.toIntOrNull() ?: 2).coerceAtLeast(1))
            else -> Daily
        }
    }
}

data class HabitDefinition(
    val id: String,
    val type: HabitType,
    val schedule: HabitSchedule,
    val targetVal: Double = 1.0,
    val minTargetVal: Double? = null,
    val startDate: LocalDate,
    val vacationUntil: LocalDate? = null,
)

data class HabitLogEntry(
    val date: LocalDate,
    val value: Double,
    val skipped: Boolean = false,
)

enum class DayStatus {
    COMPLETED,
    MINIMUM_VIABLE,
    MISSED,
    VACATION,
    NOT_DUE,
    FUTURE,
}

data class HeatmapCell(
    val date: LocalDate,
    val status: DayStatus,
    val ratio: Float,
)

data class HabitStats(
    val strengthPercent: Double,
    val currentStreak: Int,
    val longestStreak: Int,
    val completionRate30d: Double,
    val todayStatus: DayStatus,
    val heatmap16Weeks: List<List<HeatmapCell>>,
)

object HabitEngine {
    private val HALF_LIFE_MULTIPLIER: Double = 0.5.pow(1.0 / 13.0)
    private const val HEATMAP_WEEKS = 16

    fun evaluate(
        habit: HabitDefinition,
        logs: List<HabitLogEntry>,
        today: LocalDate,
    ): HabitStats {
        val logByDate = logs.associateBy { it.date }
        val effectiveStart = minOf(habit.startDate, today)

        var strength = 0.0
        var currentRun = 0
        var longestStreak = 0

        var date = effectiveStart
        while (!date.isAfter(today)) {
            when (resolveDayStatus(habit, date, logByDate[date], today)) {
                DayStatus.COMPLETED -> {
                    strength = strength * HALF_LIFE_MULTIPLIER + (1.0 - HALF_LIFE_MULTIPLIER)
                    currentRun++
                    if (currentRun > longestStreak) longestStreak = currentRun
                }
                DayStatus.MINIMUM_VIABLE -> {
                    currentRun++
                    if (currentRun > longestStreak) longestStreak = currentRun
                }
                DayStatus.VACATION, DayStatus.NOT_DUE, DayStatus.FUTURE -> Unit
                DayStatus.MISSED -> {
                    if (date != today) {
                        strength *= HALF_LIFE_MULTIPLIER
                        currentRun = 0
                    }
                }
            }
            date = date.plusDays(1)
        }

        val currentStreak = if (habit.schedule is HabitSchedule.WeeklyN) {
            calculateWeeklyStreak(habit, logByDate, today)
        } else {
            currentRun
        }
        val effectiveLongest = if (habit.schedule is HabitSchedule.WeeklyN) {
            maxOf(longestStreak, calculateLongestWeeklyStreak(habit, logByDate, today))
        } else {
            longestStreak
        }

        return HabitStats(
            strengthPercent = (strength * 100.0).coerceIn(0.0, 100.0),
            currentStreak = currentStreak,
            longestStreak = effectiveLongest,
            completionRate30d = calculateCompletionRate(habit, logByDate, today, 30),
            todayStatus = resolveDayStatus(habit, today, logByDate[today], today),
            heatmap16Weeks = buildHeatmap16Weeks(habit, logByDate, today),
        )
    }

    fun isDueOn(habit: HabitDefinition, date: LocalDate): Boolean {
        if (date.isBefore(habit.startDate)) return false
        return when (val s = habit.schedule) {
            is HabitSchedule.Daily -> true
            is HabitSchedule.Weekdays -> date.dayOfWeek in s.days
            is HabitSchedule.IntervalN -> {
                val days = ChronoUnit.DAYS.between(habit.startDate, date)
                days >= 0 && days % s.everyDays == 0L
            }
            is HabitSchedule.WeeklyN -> true
        }
    }

    fun isOnVacation(habit: HabitDefinition, date: LocalDate): Boolean {
        val until = habit.vacationUntil ?: return false
        return !date.isBefore(habit.startDate) && !date.isAfter(until)
    }

    fun resolveDayStatus(
        habit: HabitDefinition,
        date: LocalDate,
        log: HabitLogEntry?,
        today: LocalDate,
    ): DayStatus {
        if (date.isAfter(today)) return DayStatus.FUTURE
        if (date.isBefore(habit.startDate)) return DayStatus.NOT_DUE
        if (isOnVacation(habit, date) || log?.skipped == true) return DayStatus.VACATION
        if (!isDueOn(habit, date)) return DayStatus.NOT_DUE

        return when (habit.type) {
            HabitType.BUILD, HabitType.MEASURE -> {
                val v = log?.value ?: return DayStatus.MISSED
                when {
                    v >= habit.targetVal -> DayStatus.COMPLETED
                    habit.minTargetVal != null && v >= habit.minTargetVal -> DayStatus.MINIMUM_VIABLE
                    else -> DayStatus.MISSED
                }
            }
            HabitType.QUIT -> {
                val v = log?.value ?: return DayStatus.MISSED
                when {
                    v <= 0.0 -> DayStatus.COMPLETED
                    habit.minTargetVal != null && v <= habit.minTargetVal -> DayStatus.MINIMUM_VIABLE
                    else -> DayStatus.MISSED
                }
            }
        }
    }

    fun calculateCompletionRate(
        habit: HabitDefinition,
        logByDate: Map<LocalDate, HabitLogEntry>,
        today: LocalDate,
        windowDays: Int = 30,
    ): Double {
        val start = maxOf(habit.startDate, today.minusDays(windowDays.toLong() - 1))
        var dueCount = 0
        var metCount = 0
        var d = start
        while (!d.isAfter(today)) {
            when (resolveDayStatus(habit, d, logByDate[d], today)) {
                DayStatus.COMPLETED, DayStatus.MINIMUM_VIABLE -> {
                    dueCount++
                    metCount++
                }
                DayStatus.MISSED -> {
                    if (d != today || logByDate.containsKey(d)) dueCount++
                }
                DayStatus.VACATION, DayStatus.NOT_DUE, DayStatus.FUTURE -> Unit
            }
            d = d.plusDays(1)
        }
        return if (dueCount == 0) 1.0 else (metCount.toDouble() / dueCount).coerceIn(0.0, 1.0)
    }

    fun buildHeatmap16Weeks(
        habit: HabitDefinition,
        logByDate: Map<LocalDate, HabitLogEntry>,
        today: LocalDate,
    ): List<List<HeatmapCell>> {
        val currentWeekMonday = today.with(DayOfWeek.MONDAY)
        val gridStart = currentWeekMonday.minusWeeks((HEATMAP_WEEKS - 1).toLong())
        return (0 until HEATMAP_WEEKS).map { weekOffset ->
            val weekStart = gridStart.plusWeeks(weekOffset.toLong())
            (0 until 7).map { dayOffset ->
                val date = weekStart.plusDays(dayOffset.toLong())
                val log = logByDate[date]
                val status = resolveDayStatus(habit, date, log, today)
                val ratio = when (status) {
                    DayStatus.COMPLETED -> 1f
                    DayStatus.MINIMUM_VIABLE -> 0.55f
                    DayStatus.VACATION -> 0.25f
                    DayStatus.MISSED -> {
                        val v = log?.value ?: 0.0
                        if (habit.type != HabitType.QUIT && habit.targetVal > 0.0 && v > 0.0) {
                            (v / habit.targetVal).toFloat().coerceIn(0.1f, 0.45f)
                        } else 0f
                    }
                    DayStatus.NOT_DUE, DayStatus.FUTURE -> 0f
                }
                HeatmapCell(date = date, status = status, ratio = ratio)
            }
        }
    }

    private fun calculateWeeklyStreak(
        habit: HabitDefinition,
        logByDate: Map<LocalDate, HabitLogEntry>,
        today: LocalDate,
    ): Int {
        val target = (habit.schedule as HabitSchedule.WeeklyN).timesPerWeek
        var streak = 0
        var weekMon = today.with(DayOfWeek.MONDAY)
        val startMon = habit.startDate.with(DayOfWeek.MONDAY)
        var checkingCurrent = true

        while (!weekMon.isBefore(startMon)) {
            val (hits, allVacation) = countWeekHits(habit, logByDate, weekMon, today)
            when {
                allVacation -> Unit
                hits >= target -> streak++
                checkingCurrent -> Unit
                else -> break
            }
            checkingCurrent = false
            weekMon = weekMon.minusWeeks(1)
        }
        return streak
    }

    private fun calculateLongestWeeklyStreak(
        habit: HabitDefinition,
        logByDate: Map<LocalDate, HabitLogEntry>,
        today: LocalDate,
    ): Int {
        val target = (habit.schedule as HabitSchedule.WeeklyN).timesPerWeek
        var best = 0
        var run = 0
        var weekMon = habit.startDate.with(DayOfWeek.MONDAY)
        val endMon = today.with(DayOfWeek.MONDAY)

        while (!weekMon.isAfter(endMon)) {
            val (hits, allVacation) = countWeekHits(habit, logByDate, weekMon, today)
            when {
                allVacation -> Unit
                hits >= target -> {
                    run++
                    if (run > best) best = run
                }
                weekMon != endMon -> run = 0
            }
            weekMon = weekMon.plusWeeks(1)
        }
        return best
    }

    private fun countWeekHits(
        habit: HabitDefinition,
        logByDate: Map<LocalDate, HabitLogEntry>,
        weekMon: LocalDate,
        today: LocalDate,
    ): Pair<Int, Boolean> {
        var hits = 0
        var vacationDays = 0
        var activeDays = 0
        for (i in 0 until 7) {
            val d = weekMon.plusDays(i.toLong())
            if (d.isBefore(habit.startDate) || d.isAfter(today)) continue
            activeDays++
            when (resolveDayStatus(habit, d, logByDate[d], today)) {
                DayStatus.COMPLETED, DayStatus.MINIMUM_VIABLE -> hits++
                DayStatus.VACATION -> vacationDays++
                else -> Unit
            }
        }
        return hits to (activeDays > 0 && vacationDays == activeDays)
    }
}
