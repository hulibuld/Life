package com.hulibuld.healthhub

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 每日目标环：步数 / 活动分钟 / 睡眠 三个进度环 + 喝水记录。
 * 数据来自本机同步与手动记录，点右上角可改目标。
 */
@Composable
fun GoalRingsCard(prefs: Prefs, version: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val ref = remember(version) { HealthRepo.refDay(HealthRepo.load(ctx)) }
    val steps = ref?.steps ?: 0
    val activeMin = ref?.activeMin ?: 0
    val sleepH = (ref?.sleepMin ?: 0) / 60f
    val water = remember(version) { prefs.waterOf(Days.today()) }
    val accent = MaterialTheme.colorScheme.primary
    var editing by remember { mutableStateOf(false) }

    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("每日目标", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text("设置", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { editing = true }.padding(horizontal = 8.dp, vertical = 3.dp))
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                RingItem("步数", steps, prefs.goalSteps, "$steps") { }
                RingItem("活动", activeMin, prefs.goalActiveMin, "${activeMin}′") { }
                RingItem("睡眠", (sleepH * 10).toInt(), prefs.goalSleepTenths, "%.1f".format(sleepH) + "h") { }
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)))
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("💧 喝水", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text("$water / ${prefs.goalWaterMl} ml", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                SmallBtn("+250") { prefs.addWater(Days.today(), 250); onChanged() }
                Spacer(Modifier.width(6.dp))
                SmallBtn("−250") { prefs.addWater(Days.today(), -250); onChanged() }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((water.toFloat() / prefs.goalWaterMl.coerceAtLeast(1)).coerceIn(0f, 1f)).background(accent, RoundedCornerShape(5.dp)))
            }
        }
    }

    if (editing) GoalEditorDialog(prefs, onDismiss = { editing = false }, onSaved = { onChanged() })
}

@Composable
private fun GoalEditorDialog(prefs: Prefs, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var steps by remember { mutableIntStateOf(prefs.goalSteps) }
    var active by remember { mutableIntStateOf(prefs.goalActiveMin) }
    var sleepT by remember { mutableIntStateOf(prefs.goalSleepTenths) }
    var water by remember { mutableIntStateOf(prefs.goalWaterMl) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("每日目标") },
        text = {
            Column {
                GoalStep("步数", "${steps}", "-1000", "+1000",
                    onMinus = { steps = (steps - 1000).coerceAtLeast(1000) }, onPlus = { steps = (steps + 1000).coerceAtMost(30000) })
                GoalStep("活动分钟", "${active} 分钟", "-5", "+5",
                    onMinus = { active = (active - 5).coerceAtLeast(5) }, onPlus = { active = (active + 5).coerceAtMost(180) })
                GoalStep("睡眠", "%.1f 小时".format(sleepT / 10f), "-0.5", "+0.5",
                    onMinus = { sleepT = (sleepT - 5).coerceAtLeast(50) }, onPlus = { sleepT = (sleepT + 5).coerceAtMost(120) })
                GoalStep("喝水", "${water} ml", "-250", "+250",
                    onMinus = { water = (water - 250).coerceAtLeast(500) }, onPlus = { water = (water + 250).coerceAtMost(6000) })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                prefs.goalSteps = steps; prefs.goalActiveMin = active; prefs.goalSleepTenths = sleepT; prefs.goalWaterMl = water
                onSaved(); onDismiss()
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun GoalStep(label: String, value: String, minus: String, plus: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 13.sp)
            Text(value, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(minus, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { onMinus() }.padding(horizontal = 10.dp, vertical = 6.dp))
        Spacer(Modifier.width(8.dp))
        Text(plus, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { onPlus() }.padding(horizontal = 10.dp, vertical = 6.dp))
    }
}

@Composable
private fun RingItem(label: String, value: Int, goal: Int, valueText: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ProgressRing(
            progress = if (goal <= 0) 0f else value.toFloat() / goal,
            size = 78.dp, thickness = 8.dp,
            color = MaterialTheme.colorScheme.primary,
            centerTop = valueText, centerBottom = "/" + (if (label == "睡眠") "%.1f".format(goal / 10f) else "$goal")
        )
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SmallBtn(text: String, onClick: () -> Unit) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { onClick() }.padding(horizontal = 10.dp, vertical = 6.dp))
}
