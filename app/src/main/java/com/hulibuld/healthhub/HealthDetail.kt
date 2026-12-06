package com.hulibuld.healthhub

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class MSpec(
    val title: String,
    val unit: String,
    val big: String,
    val todayVal: Int,
    val series: List<Pair<String, Int>>,
    val goal: Int? = null,
    val refLo: Int? = null,
    val refHi: Int? = null,
    val refText: String = "",
    val insights: List<String> = emptyList(),
    val special: String? = null
)

private val WD = "一二三四五六日"

/** 健康指标详情：图表优先，数字 + 趋势 + 区间 + 结构，文字只做补充。 */
@Composable
fun HealthDetail(
    type: String, list: List<DayStat>, ref: DayStat?, focusToday: Int, focusWeek: Int,
    focus14: List<Int>, workouts: List<Workout>, body: List<BodyStat>, onBack: () -> Unit
) {
    val spec = remember(type, list, ref, focus14, body, workouts) {
        buildSpec(type, list, ref, focusToday, focusWeek, focus14, workouts, body)
    }
    val accent = MaterialTheme.colorScheme.primary
    val range = remember { mutableStateOf(30) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            Text(spec.title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (ref != null) Text(ref.date, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // 1) 英雄卡：大数字 + 较 30 日均变化 + 迷你走势
        Card(shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(2.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(spec.big, fontSize = 46.sp, fontWeight = FontWeight.ExtraBold)
                    Text(" ${spec.unit}", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                    Spacer(Modifier.weight(1f))
                    val delta = deltaText(spec.series)
                    if (delta != null) {
                        val up = spec.series.lastOrNull()!!.second >= avgOf(spec.series, 30)
                        Text(delta, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            color = if (up) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
                if (spec.series.size >= 2) {
                    Spacer(Modifier.height(10.dp))
                    LineAreaChart(spec.series.takeLast(14).map { it.second }, Modifier.fillMaxWidth().height(72.dp), line = accent, fill = accent)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        // 时间范围切换
        if (spec.series.size >= 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7 to "7 天", 30 to "30 天", 90 to "90 天").forEach { (d, lbl) ->
                    FilterChip(selected = range.value == d, onClick = { range.value = d }, label = { Text(lbl, fontSize = 12.sp) })
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // 2) 统计六宫格
        if (spec.series.size >= 1) {
            StatGrid(spec.series, spec.unit)
            Spacer(Modifier.height(12.dp))
        }

        // 3) 趋势（按所选时间范围）
        if (spec.series.size >= 3) {
            val win = spec.series.takeLast(range.value)
            ChartCard("近 ${range.value} 天趋势") {
                LineAreaChart(win.map { it.second }, Modifier.fillMaxWidth().height(120.dp), line = accent, fill = accent)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("低 ${win.minOf { it.second }}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text("高 ${win.maxOf { it.second }}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // 4) 睡眠结构 / 体重 / 运动 专项
        when (spec.special) {
            "sleep" -> { SleepCard(ref); Spacer(Modifier.height(12.dp)) }
            "weight" -> { WeightCard(body); Spacer(Modifier.height(12.dp)) }
            "workouts" -> { WorkoutsCard(workouts); Spacer(Modifier.height(12.dp)) }
        }

        // 5) 本周柱状（近 7 天）
        if (spec.series.size >= 2) {
            val last7 = spec.series.takeLast(7)
            ChartCard("近 7 天") {
                ColumnBars(
                    values = last7.map { it.second },
                    labels = last7.map { WD[Days.weekday(it.first)] .toString() },
                    height = 110.dp, bar = accent, modifier = Modifier.fillMaxWidth(), goal = spec.goal
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        // 6) 区间 / 目标
        when {
            spec.goal != null && spec.goal > 0 && spec.special == "steps" -> {
                ChartCard("今日目标完成度") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProgressRing((spec.todayVal.toFloat() / spec.goal).coerceIn(0f, 1f), 96.dp, color = accent,
                            centerTop = "${spec.todayVal}", centerBottom = "/ ${spec.goal} 步")
                        Spacer(Modifier.width(18.dp))
                        Text(goalHint(spec.todayVal, spec.goal), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            spec.refLo != null && spec.refHi != null -> {
                ChartCard("今天在参考区间的位置") {
                    RangeGauge(spec.todayVal, spec.refLo, spec.refHi, Modifier.fillMaxWidth(), accent)
                    if (spec.refText.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(spec.refText, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        // 7) 简短解读
        if (spec.insights.isNotEmpty()) {
            ChartCard("解读") {
                spec.insights.forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text("•", color = accent, fontSize = 14.sp, modifier = Modifier.padding(end = 6.dp))
                        Text(s, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface, lineHeight = 20.sp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Text("基于本机数据的参考分析，不是医疗诊断。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
        Spacer(Modifier.height(20.dp))
    }
}

/* ---------- 构建每个指标的模型 ---------- */

private fun buildSpec(
    type: String, list: List<DayStat>, ref: DayStat?, focusToday: Int, focusWeek: Int,
    focus14: List<Int>, workouts: List<Workout>, body: List<BodyStat>
): MSpec {
    fun ser(sel: (DayStat) -> Int): List<Pair<String, Int>> =
        list.takeLast(90).map { it.date to sel(it) }.filter { it.second > 0 }
    fun focusSer(): List<Pair<String, Int>> =
        focus14.mapIndexed { i, v -> Days.shift(Days.today(), -(focus14.size - 1 - i)) to v }

    val steps = ref?.steps ?: 0; val kcal = ref?.activeKcal ?: 0; val hr = ref?.hrAvg ?: 0
    val sleepMin = ref?.sleepMin ?: 0; val sleepScore = ref?.sleepScore ?: 0; val stress = ref?.stress ?: 0
    val dist = ref?.dist ?: 0; val floors = ref?.floors ?: 0; val activeMin = ref?.activeMin ?: 0
    val totalKcal = ref?.totalKcal ?: 0; val spo2 = ref?.spo2 ?: 0
    val weight = body.lastOrNull()?.weight ?: 0.0; val bmi = body.lastOrNull()?.bmi ?: 0.0
    val readiness = if (ref == null) 0 else (((minOf(1f, sleepMin / 60f / 8f)) * 55 + (1 - minOf(1f, stress / 100f)) * 25 + minOf(1f, steps / 9000f) * 12 + 8f)).toInt().coerceIn(28, 100)

    return when (type) {
        "steps", "steps14" -> MSpec("步数", "步", "$steps", steps, ser { it.steps }, goal = Growth.stepGoal,
            insights = listOf("成人每天 6000–8000 步为达标，10000 步以上更好。", if (steps >= Growth.stepGoal) "今天已达标，保持。" else "今天还差 ${(Growth.stepGoal - steps).coerceAtLeast(0)} 步到目标。"))
        "kcal" -> MSpec("活动千卡", "千卡", "$kcal", kcal, ser { it.activeKcal }, refLo = 300, refHi = 600,
            refText = "日常活动消耗常见 300–600 千卡，强度越大越高。",
            insights = listOf("活动千卡是基础代谢之外、由走动运动额外消耗的热量。", "和步数、运动强度一起看，别单独盯。"))
        "hr" -> MSpec("静息心率", "次/分", if (hr > 0) "$hr" else "—", hr, ser { it.hrAvg }, refLo = 60, refHi = 100,
            refText = "成人静息心率一般 60–100，规律运动者常在 50–70。",
            insights = listOf("持续偏高可能是疲劳、睡眠不足或压力大。", "早晨醒来躺着测一次最准。"))
        "sleep" -> MSpec("睡眠", "小时", "%.1f".format(sleepMin / 60f), sleepMin, ser { it.sleepMin }, special = "sleep",
            insights = listOf("建议 7–9 小时；深睡理想 15–25%，REM 20–25%。", when { sleepMin <= 0 -> "本机还没有昨夜睡眠记录。"; sleepMin < 360 -> "昨晚偏短，白天专注和情绪会受影响。"; sleepMin < 420 -> "略短，可再提前 20 分钟上床。"; else -> "时长基本够，睡眠分 $sleepScore。" }))
        "stress" -> MSpec("压力", "分", "$stress", stress, ser { it.stress }, refLo = 0, refHi = 55,
            refText = "0–100，越高越紧绷；持续高于 75 说明身体负荷偏大。",
            insights = listOf(if (stress >= 75) "今天压力偏高，身体在紧张状态。" else if (stress >= 55) "中等偏高，注意别连续高强度。" else if (stress > 0) "今天较轻松。" else "本机还没有压力数据。", "压力高时优先睡眠和慢走，4 秒吸气 6 秒呼气做 2 分钟。"))
        "readiness" -> MSpec("就绪分", "分", "$readiness", readiness, emptyList(),
            insights = listOf("综合睡眠、压力、活动量得出 $readiness 分。", when { readiness >= 75 -> "状态在线，可正常强度训练。"; readiness >= 60 -> "做中等强度就好。"; else -> "优先恢复：散步、拉伸、早睡。" }))
        "focus" -> MSpec("专注", "分", "$focusToday", focusToday, focusSer(),
            insights = listOf("待机看板里实际投入的时间，也会转成成长值。", "近 7 天累计 $focusWeek 分钟。"))
        "focus14" -> MSpec("专注趋势", "分", "${if (focus14.isEmpty()) 0 else focus14.average().toInt()}", if (focus14.isEmpty()) 0 else focus14.average().toInt(), focusSer(),
            insights = listOf("日均稳步上升比某天特别高更有价值。", "有记录 ${focus14.count { it > 0 }} 天。"))
        "dist" -> MSpec("距离", "米", if (dist >= 1000) "%.1f".format(dist / 1000.0) else "$dist", dist, ser { it.dist },
            insights = listOf("日常活动距离，骑行步行都算，配合步数看更准。"))
        "floors" -> MSpec("楼层", "层", "$floors", floors, ser { it.floors },
            insights = listOf("短时强度活动，对心肺和下肢有好处。", "能走楼梯就别坐电梯，一次两三层也算。"))
        "activeMin" -> MSpec("活动分钟", "分钟", "$activeMin", activeMin, ser { it.activeMin }, refLo = 20, refHi = 60,
            refText = "世卫建议每周 ≥150 分钟中等强度，折合每天约 20–30 分钟。",
            insights = listOf("中高强度活动累计分钟。", "拆成每天 20 分钟更好坚持。"))
        "totalKcal" -> MSpec("总消耗", "千卡", "$totalKcal", totalKcal, ser { it.totalKcal },
            insights = listOf("含基础代谢和活动，比活动千卡更能反映全天支出。", if (totalKcal > 0) "活动部分 $kcal 千卡。" else "今天总消耗未记录。"))
        "spo2" -> MSpec("血氧", "%", "$spo2", spo2, ser { it.spo2 }, refLo = 95, refHi = 100,
            refText = "正常 95% 以上；持续低于 94% 建议就医。",
            insights = listOf(if (spo2 <= 0) "本机还没有血氧数据。" else if (spo2 >= 95) "正常。" else "偏低，留意是否夜间呼吸不畅。"))
        "weight" -> MSpec("体重 / BMI", "kg", if (weight > 0) "%.1f".format(weight) else "—", weight.toInt(),
            body.map { it.date to it.weight.toInt() }.filter { it.second > 0 }.takeLast(30), special = "weight",
            insights = listOf("BMI = 体重(kg)/身高(m)²，中国标准 18.5–23.9 正常。", if (bmi > 0) "当前 BMI %.1f。".format(bmi) else "无 BMI 数据。"))
        "workouts" -> MSpec("运动记录", "次", "${workouts.size}", workouts.size, emptyList(), special = "workouts",
            insights = listOf("主动开始的活动（跑步、骑行、走路等）。", "每周 2–3 次有氧 + 1–2 次力量更全面。"))
        else -> MSpec(type, "", "—", 0, emptyList())
    }
}

/* ---------- 组合组件 ---------- */

@Composable
private fun ChartCard(title: String, content: @Composable () -> Unit) {
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(1.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun StatGrid(series: List<Pair<String, Int>>, unit: String) {
    fun avg(n: Int): Int { val xs = series.takeLast(n).map { it.second }; return if (xs.isEmpty()) 0 else xs.average().toInt() }
    val today = series.lastOrNull { it.first == Days.today() }?.second ?: series.lastOrNull()?.second ?: 0
    val max = series.maxOfOrNull { it.second } ?: 0
    val min = series.minOfOrNull { it.second } ?: 0
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(1.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Cell("今日", today); Cell("7 日均", avg(7)); Cell("14 日均", avg(14))
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                Cell("30 日均", avg(30)); Cell("最高", max); Cell("最低", min)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Cell(label: String, value: Int) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$value", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SleepCard(ref: DayStat?) {
    val deep = ref?.deep ?: 0; val light = ref?.light ?: 0; val rem = ref?.rem ?: 0
    val total = deep + light + rem
    val c1 = Color(0xFF2C2C2E); val c2 = Color(0xFF8A8A8E); val c3 = Color(0xFFC7C7CC)
    ChartCard("睡眠结构") {
        if (total <= 0) {
            Text("本机没有深睡 / 浅睡 / REM 结构数据，同步后显示。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DonutChart(listOf(deep.toFloat(), light.toFloat(), rem.toFloat()), listOf(c1, c2, c3), 120.dp,
                    centerTop = "%.1f".format(total / 60f) + "h", centerBottom = "总睡眠")
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    LegendRow("深睡", deep, total, c1); LegendRow("浅睡", light, total, c2); LegendRow("REM", rem, total, c3)
                }
            }
        }
    }
}

@Composable
private fun LegendRow(label: String, min: Int, total: Int, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text("${min} 分钟 · ${min * 100 / total.coerceAtLeast(1)}%", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WeightCard(body: List<BodyStat>) {
    val ws = body.takeLast(30)
    val change = if (ws.size >= 2) ws.last().weight - ws.first().weight else 0.0
    ChartCard("体重变化") {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(if (ws.isNotEmpty()) "%.1f".format(ws.last().weight) else "—", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            Text(" kg", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
            Spacer(Modifier.weight(1f))
            if (ws.size >= 2) Text("%+.1f kg".format(change), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (ws.size >= 2) {
            Spacer(Modifier.height(8.dp))
            LineAreaChart(ws.map { (it.weight * 10).toInt() }, Modifier.fillMaxWidth().height(90.dp), line = MaterialTheme.colorScheme.primary, fill = MaterialTheme.colorScheme.primary)
        }
        Text("看趋势别看单天；波动 0.5kg 内属正常。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WorkoutsCard(workouts: List<Workout>) {
    val recent = workouts.takeLast(8).reversed()
    ChartCard("最近运动") {
        if (recent.isEmpty()) Text("本机还没有运动记录。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else recent.forEach { w ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(workoutName(w.type), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("${w.min} 分钟", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (w.kcal > 0) Text(" · ${w.kcal} 千卡", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/* ---------- 小工具 ---------- */

private fun avgOf(series: List<Pair<String, Int>>, n: Int): Int {
    val xs = series.takeLast(n).map { it.second }; return if (xs.isEmpty()) 0 else xs.average().toInt()
}

private fun deltaText(series: List<Pair<String, Int>>): String? {
    if (series.size < 2) return null
    val today = series.last().second
    val avg = avgOf(series, 30)
    if (avg <= 0) return null
    val d = today - avg
    if (d == 0) return "与均值持平"
    return (if (d > 0) "较均值 +$d" else "较均值 $d")
}

private fun goalHint(v: Int, goal: Int): String =
    if (v >= goal) "已达成今天的目标，保持这个节奏。"
    else "还差 ${goal - v} 步，出去走一段就够了。"

private fun workoutName(t: String): String = when (t) {
    "walking" -> "步行"; "running" -> "跑步"; "outdoor_riding", "indoor_cycling" -> "骑行"
    "pool_swimming", "swimming" -> "游泳"; "strength_training" -> "力量"; else -> t
}
