package com.hulibuld.healthhub

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val Gold = Color(0xFFB4863B)
private val GoldDeep = Color(0xFF8A5E1E)
private val PopGreen = Color(0xFF30B15A)

/**
 * 成长卡：即时显示的进步反馈。
 * skin=false → 健康 app 原生口径（活力等级 / 成长值）。
 * skin=true  → 装饰皮肤口径（境界 / 灵气），只换皮不换数据。
 */
@Composable
fun GrowthCard(prefs: Prefs, skin: Boolean, version: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val st = remember(version) { Growth.load(ctx, prefs) }
    val cult = if (skin) remember(version) { Cultivation.load(ctx, prefs) } else null

    val accent = if (skin) Gold else MaterialTheme.colorScheme.primary
    val todayVal = (if (skin) cult!!.todayGain else st.todayXp).toInt()
    val progress = if (skin) cult!!.progress else st.progress
    val levelText = if (skin) cult!!.realmName else "Lv.${st.level}"
    val captionTop = if (skin) "今日灵气" else "今日成长值"
    val nextText = if (skin) "距「${cult!!.nextName}」还差 ${(cult.nextNeed - cult.total).coerceAtLeast(0)} 修为"
    else "距 Lv.${st.level + 1} 还差 ${(st.xpForLevel - st.xpIntoLevel).coerceAtLeast(0)} 成长值"

    val animated by animateIntAsState(todayVal, tween(700), label = "today")

    // 即时 +N 弹出
    var prevToday by remember { mutableIntStateOf(todayVal) }
    var popDelta by remember { mutableIntStateOf(0) }
    LaunchedEffect(todayVal) {
        val d = todayVal - prevToday
        if (d > 0) popDelta = d
        prevToday = todayVal
    }
    LaunchedEffect(popDelta) { if (popDelta != 0) { delay(1400); popDelta = 0 } }

    // 升级提示（仅原生口径）
    var prevLevel by remember { mutableIntStateOf(st.level) }
    var celebrate by remember { mutableStateOf(false) }
    LaunchedEffect(st.level) {
        if (!skin && st.level > prevLevel) { celebrate = true; delay(2000); celebrate = false }
        prevLevel = st.level
    }

    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(18.dp)) {
            if (skin) {
                Text("装饰皮肤 · 卸载「修真皮肤」插件即可关闭", fontSize = 10.sp, color = GoldDeep)
                Spacer(Modifier.height(6.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(captionTop, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$animated", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = accent)
                        AnimatedVisibility(popDelta > 0, enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut()) {
                            Text(" +$popDelta", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = PopGreen,
                                modifier = Modifier.padding(start = 2.dp, bottom = 6.dp))
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(levelText, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = accent)
                    Text("连续 ${st.streak} 天 🔥", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(10.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress)
                    .background(Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.6f))), RoundedCornerShape(6.dp)))
            }
            Spacer(Modifier.height(6.dp))
            Text(nextText, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

            AnimatedVisibility(celebrate) {
                Box(Modifier.fillMaxWidth().padding(top = 10.dp)
                    .background(Brush.horizontalGradient(listOf(Color(0xFFFFD66B), Color(0xFFFFB020))), RoundedCornerShape(12.dp))
                    .padding(10.dp)) {
                    Text("升级！活力 Lv.${st.level} —— 继续保持", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4A3200))
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStat("步数", "${st.steps}", "${st.stepGoal}", Modifier.weight(1f))
                MiniStat("专注", "${st.focusMin}", "分钟", Modifier.weight(1f))
                MiniStat("总成长", "${st.totalXp}", "值", Modifier.weight(1f))
            }

            Spacer(Modifier.height(12.dp))
            FlowChips(st.milestones)

            if (skin && cult != null && cult.canBreak) {
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    if (Cultivation.breakthrough(ctx, cult)) onChanged()
                }, modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(12.dp)) {
                    Text("冲击 ${cult.nextName}", fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, unit: String, mod: Modifier) {
    Column(mod.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(10.dp)) {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("$label · $unit", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FlowChips(items: List<Milestone>) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items.forEach { m ->
            val bg = if (m.done) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            val fg = if (m.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Text(
                (if (m.done) "✓ " else "") + m.title,
                fontSize = 11.sp, color = fg, fontWeight = if (m.done) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.background(bg, RoundedCornerShape(20.dp)).padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}
