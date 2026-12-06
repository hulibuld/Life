package com.hulibuld.healthhub

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 今日健康洞察：本地规则先给一段，配了模型可一键让 AI 精读。全部本地取数。 */
object Insight {

    fun contextLine(ctx: Context, prefs: Prefs): String {
        val ref = HealthRepo.refDay(HealthRepo.load(ctx))
        val steps = ref?.steps ?: 0
        val sleepMin = ref?.sleepMin ?: 0
        val sleepScore = ref?.sleepScore ?: 0
        val hr = ref?.hrAvg ?: 0
        val stress = ref?.stress ?: 0
        val spo2 = ref?.spo2 ?: 0
        val activeMin = ref?.activeMin ?: 0
        val focusMin = FocusStore.todayMinutes(ctx)
        val tasks = prefs.tasks()
        val doneTasks = tasks.count { it.done }
        val sched = HabitRepo.todayScheduled(ctx)
        val doneH = sched.count { HabitEngine.dayDone(it, Days.today()) }
        val sc = Scores.compute(ctx, prefs)
        return buildString {
            append("日期 ${Days.today()}。")
            append("步数 $steps（目标 ${prefs.goalSteps}）；")
            append("活动分钟 $activeMin（目标 ${prefs.goalActiveMin}）；")
            append("睡眠 ${"%.1f".format(sleepMin / 60f)} 小时，睡眠分 $sleepScore（目标 ${"%.1f".format(prefs.goalSleepH)}）；")
            append("静息心率 $hr 次/分；压力 $stress；血氧 $spo2%；")
            append("专注 $focusMin 分钟；待办完成 $doneTasks/${tasks.size}；习惯完成 $doneH/${sched.size}；")
            append("三分数：效率 ${sc.efficiency}、健康 ${sc.health}、心智 ${sc.mind}。")
        }
    }

    fun local(ctx: Context, prefs: Prefs): String {
        val ref = HealthRepo.refDay(HealthRepo.load(ctx))
        val sleepH = (ref?.sleepMin ?: 0) / 60f
        val steps = ref?.steps ?: 0
        val stress = ref?.stress ?: 0
        val focusMin = FocusStore.todayMinutes(ctx)
        val doneTasks = prefs.tasks().count { it.done }
        val sched = HabitRepo.todayScheduled(ctx)
        val doneH = sched.count { HabitEngine.dayDone(it, Days.today()) }
        val sc = Scores.compute(ctx, prefs)
        val parts = mutableListOf<String>()
        parts.add(
            when {
                sleepH <= 0f -> "今天还没有睡眠记录"
                sleepH < 6f -> "昨晚只睡了 ${"%.1f".format(sleepH)} 小时，偏短，今天优先补觉、别硬练"
                sleepH < 7f -> "昨晚 ${"%.1f".format(sleepH)} 小时，略短，今晚提前 20 分钟上床"
                else -> "昨晚 ${"%.1f".format(sleepH)} 小时，睡眠时长够"
            }
        )
        parts.add(if (steps >= prefs.goalSteps) "步数已达标（$steps）" else "步数 $steps，离目标还差 ${(prefs.goalSteps - steps).coerceAtLeast(0)} 步")
        if (stress >= 75) parts.add("压力偏高，先安排 2 分钟深呼吸或散步")
        if (focusMin > 0 || doneTasks > 0 || doneH > 0) parts.add("今天专注 $focusMin 分钟、完成待办 $doneTasks、习惯 $doneH 项")
        parts.add("综合效率 ${sc.efficiency}、健康 ${sc.health}、心智 ${sc.mind}")
        return parts.joinToString("；") + "。"
    }

    /** 配了模型就用 AI 精读，失败/没配就退回本地规则。 */
    fun generate(ctx: Context, prefs: Prefs): String {
        if (prefs.apiKey.isBlank()) return local(ctx, prefs)
        val sys = "你是健康数据解读助手。用简体中文，口语化，2 到 3 句，先给结论再给一条可执行建议；只依据用户给的数据，不要编造、不要客套、不要加标题。"
        val user = "根据今天的数据，给我一段简短的健康点评：" + contextLine(ctx, prefs)
        return try {
            val r = ChatApi.quick(prefs, sys, user, 220).trim()
            if (r.isBlank()) local(ctx, prefs) else r
        } catch (e: Exception) {
            local(ctx, prefs)
        }
    }
}

@Composable
fun InsightCard(prefs: Prefs) {
    val ctx = LocalContext.current
    val today = Days.today()
    var text by remember { mutableStateOf(prefs.insightOf(today).ifBlank { Insight.local(ctx, prefs) }) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("今日洞察", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text(if (loading) "生成中…" else "AI 精读", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = if (loading) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(6.dp).then(
                        if (loading) Modifier else Modifier.clickable {
                            loading = true
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { Insight.generate(ctx, prefs) }
                                prefs.setInsight(today, r); text = r; loading = false
                            }
                        }
                    ))
            }
            Spacer(Modifier.height(8.dp))
            Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface, lineHeight = 21.sp)
        }
    }
}

