package com.hulibuld.healthhub.domain.engine

import kotlin.math.roundToInt

data class DailyScoreInput(
    val sleepScore: Double? = null,
    val restingHrBpm: Double? = null,
    val baselineRestingHrBpm: Double? = null,
    val stressAvg: Int? = null,
    val steps: Int? = null,
    val stepsGoal: Int = 8000,
    val focusMinutes: Int = 0,
    val focusGoalMinutes: Int = 90,
    val habitCompletionRate: Double? = null,
    val moodRating: Int? = null,
)

data class DailyRhythmScores(
    val readiness: Int,
    val health: Int,
    val efficiency: Int,
    val mind: Int,
    val dataConfidence: Double,
    val headline: String,
)

object ScoreCalculator {
    private const val NEUTRAL_FALLBACK = 65.0

    fun calculate(input: DailyScoreInput): DailyRhythmScores {
        val (readiness, confidence) = computeReadiness(input)
        val health = computeHealth(input, readiness)
        val efficiency = computeEfficiency(input)
        val mind = computeMind(input)
        val rInt = readiness.roundToInt().coerceIn(0, 100)
        val headline = when {
            confidence < 0.2 -> "今日生理数据尚未同步，可下拉刷新或先开启一轮轻专注"
            rInt >= 82 -> "恢复充沛，适合安排深度专注与满血习惯目标"
            rInt >= 65 -> "状态平稳，按常规节奏推进核心任务即可"
            else -> "恢复偏低，建议启用习惯低电量保底线，今晚提前休息"
        }
        return DailyRhythmScores(
            readiness = rInt,
            health = health.roundToInt().coerceIn(0, 100),
            efficiency = efficiency.roundToInt().coerceIn(0, 100),
            mind = mind.roundToInt().coerceIn(0, 100),
            dataConfidence = confidence,
            headline = headline,
        )
    }

    private fun computeReadiness(input: DailyScoreInput): Pair<Double, Double> {
        val components = mutableListOf<Pair<Double, Double>>()
        input.sleepScore?.let { components += it.coerceIn(0.0, 100.0) to 0.50 }
        if (input.restingHrBpm != null && input.baselineRestingHrBpm != null) {
            val delta = input.restingHrBpm - input.baselineRestingHrBpm
            val hrScore = (80.0 - delta * 4.0).coerceIn(20.0, 100.0)
            components += hrScore to 0.30
        }
        input.stressAvg?.let { stress ->
            val stressScore = (100.0 - stress.coerceIn(0, 100)).coerceIn(15.0, 100.0)
            components += stressScore to 0.20
        }
        if (components.isEmpty()) return NEUTRAL_FALLBACK to 0.0
        val totalWeight = components.sumOf { it.second }
        val weightedSum = components.sumOf { (s, w) -> s * w }
        return (weightedSum / totalWeight) to totalWeight.coerceIn(0.0, 1.0)
    }

    private fun computeHealth(input: DailyScoreInput, readiness: Double): Double {
        val parts = mutableListOf<Pair<Double, Double>>()
        parts += readiness to 0.60
        input.steps?.let { steps ->
            val ratio = if (input.stepsGoal > 0) steps.toDouble() / input.stepsGoal else 1.0
            parts += (ratio.coerceIn(0.0, 1.2) / 1.2 * 100.0) to 0.40
        }
        val totalWeight = parts.sumOf { it.second }
        return parts.sumOf { it.first * it.second } / totalWeight
    }

    private fun computeEfficiency(input: DailyScoreInput): Double {
        val focusScore = if (input.focusGoalMinutes > 0) {
            (input.focusMinutes.toDouble() / input.focusGoalMinutes).coerceIn(0.0, 1.0) * 100.0
        } else 100.0
        val habitScore = input.habitCompletionRate?.let { it.coerceIn(0.0, 1.0) * 100.0 }
        return if (habitScore != null) focusScore * 0.55 + habitScore * 0.45 else focusScore
    }

    private fun computeMind(input: DailyScoreInput): Double {
        val parts = mutableListOf<Pair<Double, Double>>()
        input.moodRating?.let { parts += (((it.coerceIn(1, 5) - 1) / 4.0) * 100.0) to 0.45 }
        input.stressAvg?.let { parts += (100.0 - it.coerceIn(0, 100)).coerceIn(15.0, 100.0) to 0.25 }
        input.sleepScore?.let { parts += it.coerceIn(0.0, 100.0) to 0.30 }
        if (parts.isEmpty()) return NEUTRAL_FALLBACK
        val totalWeight = parts.sumOf { it.second }
        return parts.sumOf { it.first * it.second } / totalWeight
    }
}
