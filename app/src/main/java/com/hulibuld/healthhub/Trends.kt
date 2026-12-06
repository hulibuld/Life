package com.hulibuld.healthhub

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class TrendRow(val type: String, val title: String, val unit: String, val today: String, val delta: Int, val series: List<Int>)

/** 趋势总览：一屏看全所有指标的走势卡片，点进各自详情。 */
@Composable
fun TrendsScreen(list: List<DayStat>, body: List<BodyStat>, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val rows = remember(list, body) {
        fun mk(type: String, title: String, unit: String, sel: (DayStat) -> Int, fmt: (Int) -> String): TrendRow? {
            val s = list.takeLast(14).map { it.date to sel(it) }.filter { it.second > 0 }
            if (s.isEmpty()) return null
            val ser = s.map { it.second }
            val today = ser.last()
            val avg7 = ser.takeLast(7).average().toInt()
            return TrendRow(type, title, unit, fmt(today), today - avg7, ser)
        }
        val r = mutableListOf<TrendRow>()
        mk("steps", "步数", "步", { it.steps }, { "$it" })?.let { r.add(it) }
        mk("kcal", "活动千卡", "千卡", { it.activeKcal }, { "$it" })?.let { r.add(it) }
        mk("activeMin", "活动分钟", "分钟", { it.activeMin }, { "$it" })?.let { r.add(it) }
        mk("hr", "静息心率", "次/分", { it.hrAvg }, { "$it" })?.let { r.add(it) }
        mk("sleep", "睡眠", "小时", { it.sleepMin }, { "%.1f".format(it / 60f) })?.let { r.add(it) }
        mk("stress", "压力", "分", { it.stress }, { "$it" })?.let { r.add(it) }
        mk("spo2", "血氧", "%", { it.spo2 }, { "$it" })?.let { r.add(it) }
        if (body.size >= 2) {
            val ser = body.takeLast(14).map { (it.weight * 10).toInt() }
            r.add(TrendRow("weight", "体重", "kg", "%.1f".format(body.last().weight), ser.last() - ser.takeLast(7).average().toInt(), ser))
        }
        r
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            Text("趋势总览", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        if (rows.isEmpty()) {
            Text("还没有足够的数据，去「设置 → 小米数据同步」拉一次。", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        rows.forEach { row ->
            ElevatedCard(Modifier.fillMaxWidth().padding(bottom = 10.dp).clickable { onOpen(row.type) }, shape = RoundedCornerShape(18.dp)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(row.title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(row.today, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                            Text(" ${row.unit}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp))
                        }
                        Spacer(Modifier.height(2.dp))
                        val d = row.delta
                        Text(if (d == 0) "与上周持平" else (if (d > 0) "较上周 +$d" else "较上周 $d"),
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (row.series.size >= 2) {
                        LineAreaChart(row.series, Modifier.width(120.dp).height(52.dp),
                            line = MaterialTheme.colorScheme.primary, fill = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
