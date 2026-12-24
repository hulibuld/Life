package com.hulibuld.healthhub.domain.engine

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.sqrt

data class DailyBiometrics(
    val date: LocalDate,
    val weightKg: Double? = null,
    val restingHrBpm: Double? = null,
    val bedtimeMinuteOfDay: Int? = null,
    val sleepScore: Double? = null,
    val focusMinutes: Int = 0,
    val habitCompletionRate: Double? = null,
)

enum class MicroMetric {
    RESTING_HR,
    BEDTIME,
    SLEEP_SCORE,
    FOCUS_MINUTES,
    CORRELATION_FOCUS_SLEEP,
    CORRELATION_BEDTIME_COMPLETION,
}

data class MicroProgressInsight(
    val metric: MicroMetric,
    val title: String,
    val detail: String,
    val deltaValue: Double,
    val isPositive: Boolean,
)

data class CorrelationResult(
    val pearsonR: Double,
    val sampleSize: Int,
    val strengthLabel: String,
)

object MicroProgressEngine {
    const val RHR_DROP_THRESHOLD_BPM = 2.0
    const val BEDTIME_EARLIER_THRESHOLD_MIN = 15.0
    const val SLEEP_SCORE_GAIN_THRESHOLD = 5.0
    const val FOCUS_MINUTES_GAIN_RATIO = 0.20
    const val MIN_SAMPLES_PER_WINDOW = 3
    const val MIN_CORRELATION_SAMPLES = 7

    fun detectTrends(
        history: List<DailyBiometrics>,
        today: LocalDate,
    ): List<MicroProgressInsight> {
        val byDate = history.associateBy { it.date }
        val recent = (0L..6L).mapNotNull { byDate[today.minusDays(it)] }
        val prior = (7L..13L).mapNotNull { byDate[today.minusDays(it)] }

        val insights = mutableListOf<MicroProgressInsight>()

        val recentHr = recent.mapNotNull { it.restingHrBpm }
        val priorHr = prior.mapNotNull { it.restingHrBpm }
        if (recentHr.size >= MIN_SAMPLES_PER_WINDOW && priorHr.size >= MIN_SAMPLES_PER_WINDOW) {
            val drop = priorHr.average() - recentHr.average()
            if (drop >= RHR_DROP_THRESHOLD_BPM) {
                insights += MicroProgressInsight(
                    metric = MicroMetric.RESTING_HR,
                    title = "静息心率稳步下降",
                    detail = "近 7 天均值较前一周低 ${"%.1f".format(drop)} bpm（${"%.1f".format(recentHr.average())} vs ${"%.1f".format(priorHr.average())}），心肺恢复正在变好。",
                    deltaValue = -drop,
                    isPositive = true,
                )
            }
        }

        val recentBed = recent.mapNotNull { it.bedtimeMinuteOfDay?.let(::unwrapBedtimeMinutes) }
        val priorBed = prior.mapNotNull { it.bedtimeMinuteOfDay?.let(::unwrapBedtimeMinutes) }
        if (recentBed.size >= MIN_SAMPLES_PER_WINDOW && priorBed.size >= MIN_SAMPLES_PER_WINDOW) {
            val earlierMin = priorBed.average() - recentBed.average()
            if (earlierMin >= BEDTIME_EARLIER_THRESHOLD_MIN) {
                insights += MicroProgressInsight(
                    metric = MicroMetric.BEDTIME,
                    title = "入睡时间明显提前",
                    detail = "近 7 天平均入睡较前一周提前 ${"%.0f".format(earlierMin)} 分钟，作息节律更稳。",
                    deltaValue = -earlierMin,
                    isPositive = true,
                )
            }
        }

        val recentSleep = recent.mapNotNull { it.sleepScore }
        val priorSleep = prior.mapNotNull { it.sleepScore }
        if (recentSleep.size >= MIN_SAMPLES_PER_WINDOW && priorSleep.size >= MIN_SAMPLES_PER_WINDOW) {
            val gain = recentSleep.average() - priorSleep.average()
            if (gain >= SLEEP_SCORE_GAIN_THRESHOLD) {
                insights += MicroProgressInsight(
                    metric = MicroMetric.SLEEP_SCORE,
                    title = "睡眠质量抬升",
                    detail = "近 7 天睡眠均分提升 +${"%.1f".format(gain)} 分。",
                    deltaValue = gain,
                    isPositive = true,
                )
            }
        }

        val recentFocusSum = recent.sumOf { it.focusMinutes }.toDouble()
        val priorFocusSum = prior.sumOf { it.focusMinutes }.toDouble()
        if (priorFocusSum > 0.0) {
            val ratio = (recentFocusSum - priorFocusSum) / priorFocusSum
            if (ratio >= FOCUS_MINUTES_GAIN_RATIO) {
                insights += MicroProgressInsight(
                    metric = MicroMetric.FOCUS_MINUTES,
                    title = "深度专注势头上升",
                    detail = "本周专注时长增长 +${"%.0f".format(ratio * 100)}%（${recentFocusSum.toInt()} vs ${priorFocusSum.toInt()} 分钟）。",
                    deltaValue = ratio * 100.0,
                    isPositive = true,
                )
            }
        }

        val focusSleepPairs = history.mapNotNull { day ->
            day.sleepScore?.let { sleep -> day.focusMinutes.toDouble() to sleep }
        }
        pearsonCorrelation(focusSleepPairs)?.let { corr ->
            if (abs(corr.pearsonR) >= 0.35) {
                val desc = if (corr.pearsonR > 0) "专注越充分的日子，当晚睡眠分越高" else "高强度专注的日子，当晚睡眠分偏低，注意睡前放松"
                insights += MicroProgressInsight(
                    metric = MicroMetric.CORRELATION_FOCUS_SLEEP,
                    title = "专注与睡眠存在${corr.strengthLabel}相关",
                    detail = "$desc（r = ${"%.2f".format(corr.pearsonR)}，样本 ${corr.sampleSize} 天）。",
                    deltaValue = corr.pearsonR,
                    isPositive = corr.pearsonR > 0,
                )
            }
        }

        val bedtimeNextDayPairs = history.mapNotNull { day ->
            val bed = day.bedtimeMinuteOfDay?.let(::unwrapBedtimeMinutes)?.toDouble() ?: return@mapNotNull null
            val nextCompletion = byDate[day.date.plusDays(1)]?.habitCompletionRate ?: return@mapNotNull null
            bed to nextCompletion
        }
        pearsonCorrelation(bedtimeNextDayPairs)?.let { corr ->
            if (abs(corr.pearsonR) >= 0.35) {
                insights += MicroProgressInsight(
                    metric = MicroMetric.CORRELATION_BEDTIME_COMPLETION,
                    title = "早睡与次日执行力${corr.strengthLabel}相关",
                    detail = "入睡越早，次日习惯完成率越高（r = ${"%.2f".format(corr.pearsonR)}，样本 ${corr.sampleSize} 天）。",
                    deltaValue = corr.pearsonR,
                    isPositive = corr.pearsonR < 0,
                )
            }
        }

        return insights
    }

    fun unwrapBedtimeMinutes(minuteOfDay: Int): Int {
        val normalized = ((minuteOfDay % 1440) + 1440) % 1440
        return if (normalized < 12 * 60) normalized + 1440 else normalized
    }

    fun pearsonCorrelation(pairs: List<Pair<Double, Double>>): CorrelationResult? {
        if (pairs.size < MIN_CORRELATION_SAMPLES) return null
        val n = pairs.size.toDouble()
        val meanX = pairs.sumOf { it.first } / n
        val meanY = pairs.sumOf { it.second } / n
        var num = 0.0
        var denX = 0.0
        var denY = 0.0
        for ((x, y) in pairs) {
            val dx = x - meanX
            val dy = y - meanY
            num += dx * dy
            denX += dx * dx
            denY += dy * dy
        }
        val denom = sqrt(denX * denY)
        if (denom == 0.0) return null
        val r = (num / denom).coerceIn(-1.0, 1.0)
        val label = when {
            abs(r) >= 0.7 -> "强"
            abs(r) >= 0.45 -> "中等"
            else -> "弱"
        }
        return CorrelationResult(pearsonR = r, sampleSize = pairs.size, strengthLabel = label)
    }
}
