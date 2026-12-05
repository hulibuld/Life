package com.hulibuld.healthhub

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 三分数卡片：把今天的状态拆成 效率 / 健康 / 心智 三个 0–100，一眼看全。
 * 配一行「今日心情」快速记录，心情会喂给心智分。全部本地。
 */
@Composable
fun ScoresCard(prefs: Prefs, version: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val sc = remember(version) { Scores.compute(ctx, prefs) }
    val mood = remember(version) { prefs.moodOf(Days.today()) }

    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("今日三分数", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text("本地计算", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ScoreRing("效率", sc.efficiency, "专注·待办·习惯")
                ScoreRing("健康", sc.health, "睡眠·压力·步数")
                ScoreRing("心智", sc.mind, "心情·睡眠·放松")
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)))
            Spacer(Modifier.height(12.dp))
            Text("今日心情", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            val emojis = listOf("😖", "😕", "😐", "🙂", "😄")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                emojis.forEachIndexed { i, e ->
                    val sel = mood == i + 1
                    Box(
                        Modifier.size(46.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .clickable { prefs.setMood(Days.today(), if (sel) 0 else i + 1); onChanged() },
                        contentAlignment = Alignment.Center
                    ) { Text(e, fontSize = 22.sp) }
                }
            }
        }
    }
}

@Composable
private fun ScoreRing(label: String, value: Int, sub: String) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 7.dp.toPx()
                drawArc(track, 0f, 360f, false, style = Stroke(sw))
                drawArc(accent, -90f, 360f * (value / 100f), false, style = Stroke(sw, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$value", fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                Text("/100", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(sub, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
