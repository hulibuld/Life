package com.hulibuld.healthhub

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

private data class Sec(val h: String, val b: String)
private data class Stat(val avg: Int, val max: Int, val min: Int, val sum: Int, val n: Int)

private fun statOf(list: List<DayStat>, days: Int, sel: (DayStat) -> Int): Stat {
    val xs = list.takeLast(days).map(sel).filter { it > 0 }
    if (xs.isEmpty()) return Stat(0, 0, 0, 0, 0)
    return Stat(xs.average().toInt(), xs.max(), xs.min(), xs.sum(), xs.size)
}

/** 健康指标详情页：数值 + 14/30 天统计 + 与参考区间对比 + 结合你的数据 + 建议。 */
@Composable
fun HealthDetail(type: String, list: List<DayStat>, ref: DayStat?, focusToday: Int, focusWeek: Int,
                 focus14: List<Int>, workouts: List<Workout>, body: List<BodyStat>, onBack: () -> Unit) {
    val steps = ref?.steps ?: 0
    val kcal = ref?.activeKcal ?: 0
    val hr = ref?.hrAvg ?: 0
    val sleepMin = ref?.sleepMin ?: 0
    val sleepH = sleepMin / 60f
    val sleepScore = ref?.sleepScore ?: 0
    val stress = ref?.stress ?: 0
    val dist = ref?.dist ?: 0
    val floors = ref?.floors ?: 0
    val activeMin = ref?.activeMin ?: 0
    val totalKcal = ref?.totalKcal ?: 0
    val spo2 = ref?.spo2 ?: 0
    val deep = ref?.deep ?: 0
    val light = ref?.light ?: 0
    val rem = ref?.rem ?: 0
    val weight = if (body.isNotEmpty()) body.last().weight else 0.0
    val bmi = if (body.isNotEmpty()) body.last().bmi else 0.0

    val readiness = if (ref == null) 60 else {
        ((minOf(1f, sleepH / 8f)) * 55 + (1 - minOf(1f, stress / 100f)) * 25 + minOf(1f, steps / 9000f) * 12 + 8f).toInt().coerceIn(28, 100)
    }

    var title = ""
    var big = ""
    var sub = ""
    val secs = mutableListOf<Sec>()

    when (type) {
        "steps" -> {
            val s14 = statOf(list, 14) { it.steps }; val s30 = statOf(list, 30) { it.steps }
            title = "步数"; big = "$steps"; sub = "今日 · 目标 ${Growth.stepGoal} · 14 天均 ${s14.avg}"
            secs += Sec("怎么理解", "步数是最容易坚持的日常活动量。成年人每天 6000–8000 步算达标，10000 步以上更好。它反映全天零碎活动的总量，不只是运动。")
            secs += Sec("近 14 天", "日均 ${s14.avg} 步，最高 ${s14.max}，最低 ${s14.min}，有记录 ${s14.n} 天，累计 ${s14.sum} 步。")
            secs += Sec("近 30 天", "日均 ${s30.avg} 步，最高 ${s30.max} 步。${trendText(s30.avg, s14.avg)}")
            secs += Sec("结合你的数据", if (steps <= 0) "本机还没有今天的步数，去「设置 → 小米数据同步」拉一次。" else if (steps >= Growth.stepGoal) "今天 $steps 步，已达标。" else "今天 $steps 步，离 ${Growth.stepGoal} 步还差 ${Growth.stepGoal - steps} 步。")
            secs += Sec("建议", "久坐每小时起身走 3–5 分钟；晚饭后散步 15 分钟，比一次练很猛更容易长期坚持。")
        }
        "kcal" -> {
            val s14 = statOf(list, 14) { it.activeKcal }
            title = "活动千卡"; big = "$kcal"; sub = "今日 · 14 天均 ${s14.avg}"
            secs += Sec("怎么理解", "活动千卡是基础代谢之外、由走动和运动额外消耗的热量。和步数、运动强度一起看，别单独盯着。")
            secs += Sec("近 14 天", "日均 ${s14.avg} 千卡，最高 ${s14.max} 千卡，累计 ${s14.sum} 千卡。")
            secs += Sec("结合你的数据", if (kcal <= 0) "今天还没有活动热量记录。" else "今天活动消耗约 $kcal 千卡。")
            secs += Sec("建议", "减脂靠日常活动 + 饮食；增肌配合力量训练，别只靠走路堆热量。")
        }
        "hr" -> {
            title = "静息心率"; big = if (hr > 0) "$hr" else "—"; sub = "次/分 · 最低 ${ref?.hrMin ?: 0} / 最高 ${ref?.hrMax ?: 0}"
            secs += Sec("怎么理解", "静息心率是安静时的心跳次数，常年锻炼的人通常更低。成人一般 60–100 次/分。持续偏高可能说明疲劳、睡眠不足或压力大。")
            secs += Sec("结合你的数据", when {
                hr <= 0 -> "本机还没有心率数据，同步后可看到。"
                hr < 60 -> "$hr 次/分，偏低但在规律运动人群里常见；若伴头晕乏力要注意。"
                hr <= 90 -> "$hr 次/分，在正常区间。"
                else -> "$hr 次/分，偏高，留意最近是否熬夜、压力大或身体不适。"
            })
            secs += Sec("建议", "早晨醒来躺着测一次最准；连续几天明显升高时，当天别硬练，降强度。")
        }
        "sleep" -> {
            title = "睡眠"; big = "%.1f".format(sleepH) + " h"; sub = "睡眠分 $sleepScore · 深睡 $deep 分"
            secs += Sec("怎么理解", "睡眠建议 7–9 小时。睡眠分综合时长、深睡比例和规律性；深睡负责身体修复，REM 与记忆情绪有关。")
            secs += Sec("睡眠结构", "深睡 $deep 分钟、浅睡 $light 分钟、REM $rem 分钟" + (if ((ref?.asleepMin ?: 0) > 0) "、入睡 ${ref!!.asleepMin} 分钟" else "") + "。")
            val tot = (deep + light + rem).coerceAtLeast(1)
            secs += Sec("深睡 / 浅睡 / REM 占比", "深睡 ${deep * 100 / tot}% · 浅睡 ${light * 100 / tot}% · REM ${rem * 100 / tot}%。深睡理想 15–25%，负责身体修复；REM 理想 20–25%，跟记忆与情绪有关；浅睡占比过高常见于睡不踏实、易醒。")
            secs += Sec("结合你的数据", when {
                sleepMin <= 0 -> "本机还没有昨夜睡眠记录。"
                sleepH < 6 -> "昨晚只睡 ${"%.1f".format(sleepH)} 小时，明显偏短，白天专注和情绪都会受影响。"
                sleepH < 7 -> "昨晚睡 ${"%.1f".format(sleepH)} 小时，略短，可再提前 20 分钟上床。"
                else -> "昨晚睡 ${"%.1f".format(sleepH)} 小时，睡眠分 $sleepScore，时长基本够。"
            })
            secs += Sec("建议", "固定起床时间比固定入睡更管用；睡前一小时别刷短视频，调低屏幕亮度。")
        }
        "stress" -> {
            val s14 = statOf(list, 14) { it.stress }
            title = "压力"; big = "$stress"; sub = "0–100 · 14 天均 ${s14.avg}"
            secs += Sec("怎么理解", "压力值来自心率变异性等生理信号，越高代表身体越紧绷。它不是情绪，是身体负荷的参考。")
            secs += Sec("近 14 天", "日均 ${s14.avg}，最高 ${s14.max}，最低 ${s14.min}。")
            secs += Sec("结合你的数据", when {
                stress >= 75 -> "今天压力 $stress，偏高，身体在紧张状态。"
                stress >= 55 -> "今天压力 $stress，中等偏高，注意别连续高强度。"
                stress > 0 -> "今天压力 $stress，较轻松。"
                else -> "本机还没有压力数据。"
            })
            secs += Sec("建议", "压力高时优先睡眠和慢走；4 秒吸气、6 秒呼气的呼吸练习做 2 分钟能降一点。")
        }
        "readiness" -> {
            title = "就绪分"; big = "$readiness"; sub = "睡眠 · 压力 · 步数 综合"
            secs += Sec("怎么理解", "就绪分把睡眠、压力、活动量综合成 0–100 分，判断今天适合练多狠。75 以上状态在线，60–75 稳中偏平，60 以下建议轻量或休息。")
            secs += Sec("各项贡献", "睡眠 ${"%.1f".format(sleepH)}h（睡眠分 $sleepScore，占最大权重）、压力 $stress、步数 $steps。")
            secs += Sec("结合你的数据", "综合得出 $readiness 分。")
            secs += Sec("建议", when {
                readiness >= 75 -> "今天可安排一次正常强度训练或较长专注。"
                readiness >= 60 -> "今天做中等强度就好，别硬冲。"
                else -> "今天优先恢复：散步、拉伸、早睡，把状态养回来。"
            })
        }
        "focus" -> {
            val f14avg = if (focus14.isEmpty()) 0 else focus14.average().toInt()
            title = "专注"; big = "$focusToday 分"; sub = "今日 · 近 7 天 $focusWeek 分"
            secs += Sec("怎么理解", "专注时长记录你在待机看板里实际投入的时间，既是效率指标，也会转为成长值。")
            secs += Sec("近 14 天", "日均约 $f14avg 分钟，有记录 ${focus14.count { it > 0 }} 天。")
            secs += Sec("结合你的数据", "今天 $focusToday 分钟，近 7 天累计 $focusWeek 分钟。")
            secs += Sec("建议", "用 25 分钟一段的节奏，比一口气熬两小时更稳；专注完休息 5 分钟再继续。")
        }
        "steps14" -> {
            val s14 = statOf(list, 14) { it.steps }; val s30 = statOf(list, 30) { it.steps }
            title = "步数趋势"; big = "${s14.avg}"; sub = "近 14 天日均 · 最高 ${s14.max}"
            secs += Sec("怎么理解", "看趋势比看单天更有意义。连续多天偏低往往意味着久坐，或在恢复。")
            secs += Sec("近 14 天", "日均 ${s14.avg} 步，最高 ${s14.max}，最低 ${s14.min}，共 ${s14.n} 天。")
            secs += Sec("近 30 天", "日均 ${s30.avg} 步。${trendText(s30.avg, s14.avg)}")
            secs += Sec("建议", "给自己定一个稳定下限（如每天 6000），比偶尔冲一次一万更有效。")
        }
        "focus14" -> {
            val f14avg = if (focus14.isEmpty()) 0 else focus14.average().toInt()
            title = "专注趋势"; big = "$f14avg 分"; sub = "近 14 天日均"
            secs += Sec("怎么理解", "专注趋势反映近两周投入的稳定性。日均稳步上升，比某天特别高更有价值。")
            secs += Sec("近 14 天", "日均约 $f14avg 分钟，有记录 ${focus14.count { it > 0 }} 天，最高 ${(focus14.maxOrNull() ?: 0)} 分钟。")
            secs += Sec("建议", "把最难的任务放在专注最稳的时段，杂事放到低峰。")
        }
        "dist" -> {
            val s14 = statOf(list, 14) { it.dist }
            title = "距离"; big = if (dist >= 1000) "%.1f".format(dist / 1000.0) + " km" else "$dist m"; sub = "14 天均 ${s14.avg} m"
            secs += Sec("怎么理解", "日常活动距离。骑行、步行都算在内，配合步数看更准。")
            secs += Sec("近 14 天", "日均约 ${s14.avg} 米，最高 ${s14.max} 米。")
            secs += Sec("建议", "把通勤里的一段改成步行或骑行，距离自然就上去了。")
        }
        "floors" -> {
            val s14 = statOf(list, 14) { it.floors }
            title = "楼层"; big = "$floors"; sub = "14 天均 ${s14.avg} 层"
            secs += Sec("怎么理解", "爬楼层数，是短时强度活动。爬楼对心肺和下肢都有好处。")
            secs += Sec("近 14 天", "日均 ${s14.avg} 层，最高 ${s14.max} 层。")
            secs += Sec("建议", "能走楼梯就别坐电梯，一次两三层也算。")
        }
        "activeMin" -> {
            val s14 = statOf(list, 14) { it.activeMin }
            title = "活动分钟"; big = "$activeMin 分"; sub = "14 天均 ${s14.avg} 分"
            secs += Sec("怎么理解", "中高强度活动的累计分钟数。世卫建议每周至少 150 分钟中等强度活动。")
            secs += Sec("近 14 天", "日均 ${s14.avg} 分钟，最高 ${s14.max} 分钟。")
            secs += Sec("建议", "每周凑够 150 分钟即可，拆成每天 20 分钟更好坚持。")
        }
        "totalKcal" -> {
            title = "总消耗"; big = "$totalKcal"; sub = "基础代谢 + 活动"
            secs += Sec("怎么理解", "一天总热量消耗，包含基础代谢和活动。它比活动千卡更能反映全天能量支出。")
            secs += Sec("结合你的数据", if (totalKcal > 0) "今天总消耗约 $totalKcal 千卡。活动部分 $kcal 千卡。" else "今天总消耗未记录，活动 $kcal 千卡。")
            secs += Sec("建议", "想控制体重看总消耗与摄入的差；别只看运动那一段。")
        }
        "spo2" -> {
            val s14 = statOf(list, 14) { it.spo2 }
            title = "血氧"; big = "$spo2 %"; sub = "14 天均 ${s14.avg}%"
            secs += Sec("怎么理解", "血氧饱和度正常一般在 95% 以上。夜间偏低可能与睡眠呼吸有关。")
            secs += Sec("近 14 天", "日均 ${s14.avg}%，最低 ${s14.min}%。")
            secs += Sec("结合你的数据", when { spo2 <= 0 -> "本机还没有血氧数据。"; spo2 >= 95 -> "$spo2%，正常。"; else -> "$spo2%，偏低，留意是否夜间呼吸不畅。" })
            secs += Sec("建议", "持续低于 94% 或伴打鼾憋醒，建议就医检查，别只当参考。")
        }
        "weight" -> {
            title = "体重 / BMI"; big = if (weight > 0) "%.1f".format(weight) + " kg" else "—"; sub = if (bmi > 0) "BMI %.1f".format(bmi) else "BMI —"
            val ws = body.takeLast(30)
            val change = if (ws.size >= 2) ws.last().weight - ws.first().weight else 0.0
            secs += Sec("怎么理解", "BMI = 体重(kg)/身高(m)²。中国标准 18.5–23.9 正常，24–27.9 超重，28 以上肥胖，18.5 以下偏瘦。")
            secs += Sec("近 30 次记录", if (ws.size >= 2) "从 %.1f 到 %.1f kg，变化 %+.1f kg。".format(ws.first().weight, ws.last().weight, change) else "记录不足两次。")
            secs += Sec("结合你的数据", when { bmi <= 0 -> "没有 BMI 数据。"; bmi < 18.5 -> "BMI %.1f，偏瘦，注意蛋白质和总热量摄入。".format(bmi); bmi < 24 -> "BMI %.1f，正常区间。".format(bmi); else -> "BMI %.1f，偏高，建议增加活动、控制精制糖。".format(bmi) })
            secs += Sec("建议", "看趋势别看单天；每周固定时间称一次，波动 0.5kg 内属正常。")
        }
        "workouts" -> {
            val recent = workouts.takeLast(10)
            val totalMin = workouts.sumOf { it.min }
            title = "运动记录"; big = "${workouts.size} 次"; sub = "累计 $totalMin 分钟"
            secs += Sec("怎么理解", "运动记录是你主动开始的活动（跑步、骑行、走路等），有类型、时长、距离、消耗和心率。")
            secs += Sec("最近记录", if (recent.isEmpty()) "本机还没有运动记录。" else recent.reversed().joinToString("\n") { "· ${it.date} ${workoutName(it.type)} ${it.min} 分钟" + (if (it.kcal > 0) " · ${it.kcal} 千卡" else "") + (if (it.maxhr > 0) " · 峰值心率 ${it.maxhr}" else "") })
            secs += Sec("建议", "每周 2–3 次有氧 + 1–2 次力量，比只做一种更全面。")
        }
    }

    refNote(type).takeIf { it.isNotBlank() }?.let { secs += Sec("参考区间", it) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(22.dp)) {
                Text(big, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold)
                Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(14.dp))
        if (type == "sleep") { SleepStructureCard(ref); Spacer(Modifier.height(10.dp)) }
        val series = seriesFor(type, list)
        if (series != null && series.second.size >= 2) {
            StatGridCard(series.second, series.first)
            Spacer(Modifier.height(10.dp))
            TrendBars(series.second.takeLast(14), series.first)
            Spacer(Modifier.height(10.dp))
            TableCard(series.second.takeLast(7), series.first)
            Spacer(Modifier.height(10.dp))
        }
        secs.forEach { s ->
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(s.h, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text(s.b, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface, lineHeight = 21.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Text("以上为基于本机数据的参考分析，不是医疗诊断。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 10.dp))
        Spacer(Modifier.height(16.dp))
    }
}

private fun trendText(old: Int, recently: Int): String = when {
    old <= 0 -> ""
    recently > old + maxOf(300, old / 10) -> "近期比上月明显上升。"
    recently < old - maxOf(300, old / 10) -> "近期比上月有所下降。"
    else -> "与上月基本持平。"
}

private fun workoutName(t: String): String = when (t) {
    "walking" -> "步行"; "running" -> "跑步"; "outdoor_riding", "indoor_cycling" -> "骑行"
    "pool_swimming", "swimming" -> "游泳"; "strength_training" -> "力量"
    else -> t
}

@Composable
private fun SleepStructureCard(ref: DayStat?) {
    val deep = ref?.deep ?: 0
    val light = ref?.light ?: 0
    val rem = ref?.rem ?: 0
    val total = deep + light + rem
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("睡眠结构（时间占比）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(10.dp))
            if (total <= 0) {
                Text("本机没有深睡 / 浅睡 / REM 结构数据，同步后显示。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Row(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(8.dp))) {
                    if (deep > 0) Box(Modifier.weight(deep.toFloat()).fillMaxHeight().background(Color(0xFF2C2C2E)))
                    if (light > 0) Box(Modifier.weight(light.toFloat()).fillMaxHeight().background(Color(0xFF8A8A8E)))
                    if (rem > 0) Box(Modifier.weight(rem.toFloat()).fillMaxHeight().background(Color(0xFFC7C7CC)))
                }
                Spacer(Modifier.height(10.dp))
                LegendDot("深睡", deep, total, Color(0xFF2C2C2E))
                LegendDot("浅睡", light, total, Color(0xFF8A8A8E))
                LegendDot("REM", rem, total, Color(0xFFC7C7CC))
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, min: Int, total: Int, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text("$min 分钟 · ${min * 100 / total.coerceAtLeast(1)}%", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 该指标近 30 天逐日序列（只取有值的天），返回 单位 与 (日期,值)。 */
private fun seriesFor(type: String, list: List<DayStat>): Pair<String, List<Pair<String, Int>>>? {
    val sel = when (type) {
        "steps", "steps14" -> { d: DayStat -> d.steps }
        "kcal" -> { d: DayStat -> d.activeKcal }
        "hr" -> { d: DayStat -> d.hrAvg }
        "sleep" -> { d: DayStat -> d.sleepMin }
        "stress" -> { d: DayStat -> d.stress }
        "dist" -> { d: DayStat -> d.dist }
        "floors" -> { d: DayStat -> d.floors }
        "activeMin" -> { d: DayStat -> d.activeMin }
        "totalKcal" -> { d: DayStat -> d.totalKcal }
        "spo2" -> { d: DayStat -> d.spo2 }
        else -> null
    } ?: return null
    val unit = when (type) {
        "steps", "steps14" -> "步"; "kcal" -> "千卡"; "hr" -> "次/分"; "sleep" -> "分钟"
        "stress" -> "分"; "dist" -> "米"; "floors" -> "层"; "activeMin" -> "分钟"
        "totalKcal" -> "千卡"; "spo2" -> "%"; else -> ""
    }
    val s = list.takeLast(30).map { it.date to sel(it) }.filter { it.second > 0 }
    return unit to s
}

private fun refNote(type: String): String = when (type) {
    "steps", "steps14" -> "成人每天 6000–8000 步为达标，10000 步以上更好；长期低于 4000 步属久坐偏高。"
    "kcal" -> "日常活动消耗因人而异，常见参考 300–600 千卡；强度越大、体重越大，数值越高。"
    "hr" -> "静息心率成人一般 60–100 次/分；规律运动者常在 50–70。持续高于 100 或低于 50 且伴不适要留意。"
    "sleep" -> "建议 7–9 小时；深睡理想占 15–25%，REM 20–25%，浅睡约 50–60%。"
    "stress" -> "0–100，越高越紧绷；持续高于 75 说明身体负荷偏大，宜降强度、补睡眠。"
    "spo2" -> "正常 95% 以上；持续低于 94% 或夜间伴打鼾憋醒，建议就医检查。"
    "activeMin" -> "世卫建议每周 ≥150 分钟中等强度活动，折合每天约 20–30 分钟。"
    "weight" -> "BMI 中国标准：18.5–23.9 正常，24–27.9 超重，28 以上肥胖，18.5 以下偏瘦。"
    else -> ""
}

@Composable
private fun StatGridCard(series: List<Pair<String, Int>>, unit: String) {
    fun avg(n: Int): Int { val xs = series.takeLast(n).map { it.second }; return if (xs.isEmpty()) 0 else xs.average().toInt() }
    val today = series.lastOrNull { it.first == Days.today() }?.second ?: series.lastOrNull()?.second ?: 0
    val max = series.maxOfOrNull { it.second } ?: 0
    val min = series.minOfOrNull { it.second } ?: 0
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("关键数据", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                GridCell("今日", today, unit, Modifier.weight(1f))
                GridCell("7 日均", avg(7), unit, Modifier.weight(1f))
                GridCell("14 日均", avg(14), unit, Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                GridCell("30 日均", avg(30), unit, Modifier.weight(1f))
                GridCell("最高", max, unit, Modifier.weight(1f))
                GridCell("最低", min, unit, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun GridCell(label: String, value: Int, unit: String, mod: Modifier) {
    Column(mod, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$value", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            Text(unit, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 2.dp, start = 1.dp))
        }
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TrendBars(values: List<Pair<String, Int>>, unit: String) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("近 ${values.size} 天趋势（$unit）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(10.dp))
            Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                val nums = values.map { it.second }
                if (nums.isNotEmpty()) {
                    val max = (nums.maxOrNull() ?: 1).coerceAtLeast(1)
                    val bw = size.width / (nums.size * 1.6f)
                    nums.forEachIndexed { i, v ->
                        val h = size.height * v / max
                        val x = i * (size.width / nums.size) + bw * 0.3f
                        drawRoundRect(Color(0xFF4A4A4E), Offset(x, size.height - h), Size(bw, h),
                            androidx.compose.ui.geometry.CornerRadius(bw / 2, bw / 2))
                    }
                }
            }
        }
    }
}

@Composable
private fun TableCard(values: List<Pair<String, Int>>, unit: String) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("逐日明细（最近 ${values.size} 天）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            values.forEachIndexed { i, (date, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (date.length >= 10) date.substring(5) else date, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text("$v $unit", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    if (i > 0) {
                        val diff = v - values[i - 1].second
                        val c = if (diff >= 0) Color(0xFF30B15A) else Color(0xFFFF453A)
                        Text((if (diff >= 0) "  +" else "  ") + diff, fontSize = 12.sp, color = c, modifier = Modifier.width(56.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                    } else {
                        Spacer(Modifier.width(56.dp))
                    }
                }
            }
        }
    }
}
