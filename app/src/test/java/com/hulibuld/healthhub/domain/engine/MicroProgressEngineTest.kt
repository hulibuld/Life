package com.hulibuld.healthhub.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MicroProgressEngineTest {

    @Test
    fun unwrapBedtimeHandlesMidnightCrossing() {
        val b1 = MicroProgressEngine.unwrapBedtimeMinutes(23 * 60 + 30) // 1410
        val b2 = MicroProgressEngine.unwrapBedtimeMinutes(30)           // 1470
        assertEquals(1440.0, listOf(b1, b2).average(), 0.01)
    }

    @Test
    fun detectsRestingHrDropAndEarlierBedtime() {
        val today = LocalDate.of(2026, 12, 24)
        val history = (0L..13L).map { offset ->
            val isRecent = offset <= 6L
            DailyBiometrics(
                date = today.minusDays(offset),
                restingHrBpm = if (isRecent) 56.0 else 60.0,
                bedtimeMinuteOfDay = if (isRecent) 23 * 60 else 23 * 60 + 35,
                sleepScore = if (isRecent) 86.0 else 78.0,
                focusMinutes = if (isRecent) 90 else 50
            )
        }
        val insights = MicroProgressEngine.detectTrends(history, today)
        val metrics = insights.map { it.metric }.toSet()
        assertTrue(MicroMetric.RESTING_HR in metrics)
        assertTrue(MicroMetric.BEDTIME in metrics)
        assertTrue(MicroMetric.SLEEP_SCORE in metrics)
        assertTrue(MicroMetric.FOCUS_MINUTES in metrics)
    }

    @Test
    fun scoreCalculatorReweightsWhenSleepMissing() {
        val scores = ScoreCalculator.calculate(
            DailyScoreInput(
                sleepScore = null,
                restingHrBpm = 58.0,
                baselineRestingHrBpm = 60.0,
                stressAvg = 30
            )
        )
        assertTrue(scores.readiness in 70..95)
        assertTrue(scores.dataConfidence > 0.4)
    }
}
