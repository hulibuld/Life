package com.hulibuld.healthhub

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class HealthTile(val metric: String, val span: String = "1x1")

object TileCatalog {
    data class Def(val key: String, val label: String, val detail: String)
    val defs = listOf(
        Def("steps", "步数", "steps"), Def("sleep", "睡眠", "sleep"), Def("kcal", "活动千卡", "kcal"),
        Def("stress", "压力", "stress"), Def("dist", "距离", "dist"), Def("hr", "心率", "hr"),
        Def("focus", "专注", "focus"), Def("weight", "体重", "weight"), Def("spo2", "血氧", "spo2"),
        Def("floors", "楼层", "floors"), Def("activeMin", "活动分钟", "activeMin"), Def("totalKcal", "总消耗", "totalKcal"),
        Def("sleepScore", "睡眠分", "sleep"), Def("workouts", "运动记录", "workouts")
    )
    fun def(key: String): Def = defs.firstOrNull { it.key == key } ?: defs[0]
    val spans = listOf("1x1" to "小 1×1", "1x2" to "半宽 1×2", "2x2" to "大方 2×2")
    fun units(span: String): Int = when (span) { "1x2" -> 2; "2x2" -> 4; else -> 1 }
}

fun tileValue(key: String, ref: DayStat?, body: List<BodyStat>, focusToday: Int): Pair<String, String> {
    val dist = ref?.dist ?: 0
    return when (key) {
        "steps" -> "${ref?.steps ?: 0}" to "步"
        "sleep" -> "%.1f".format((ref?.sleepMin ?: 0) / 60f) to "小时"
        "kcal" -> "${ref?.activeKcal ?: 0}" to "千卡"
        "stress" -> "${ref?.stress ?: 0}" to "压力"
        "dist" -> if (dist >= 1000) "%.1f".format(dist / 1000.0) to "km" else "$dist" to "m"
        "hr" -> (if ((ref?.hrAvg ?: 0) > 0) "${ref?.hrAvg}" else "—") to "次/分"
        "focus" -> "$focusToday" to "分钟"
        "weight" -> (if (body.isNotEmpty()) "%.1f".format(body.last().weight) else "—") to "kg"
        "spo2" -> (if ((ref?.spo2 ?: 0) > 0) "${ref?.spo2}" else "—") to "%"
        "floors" -> "${ref?.floors ?: 0}" to "层"
        "activeMin" -> "${ref?.activeMin ?: 0}" to "分钟"
        "totalKcal" -> "${ref?.totalKcal ?: 0}" to "千卡"
        "sleepScore" -> "${ref?.sleepScore ?: 0}" to "分"
        "workouts" -> "—" to "记录"
        else -> "—" to ""
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HealthTileGrid(tiles: List<HealthTile>, ref: DayStat?, body: List<BodyStat>, focusToday: Int,
                   onOpenDetail: (String) -> Unit, onEdit: (Int) -> Unit) {
    // 4 列网格：1x1=1格、1x2=2格、2x2=整行(4格且双高)
    val rows = mutableListOf<List<Int>>()
    var buf = mutableListOf<Int>(); var used = 0
    tiles.forEachIndexed { i, t ->
        val u = TileCatalog.units(t.span)
        if (used + u > 4) { if (buf.isNotEmpty()) { rows.add(buf.toList()); buf = mutableListOf() }; used = 0 }
        buf.add(i); used += u
        if (used >= 4) { rows.add(buf.toList()); buf = mutableListOf(); used = 0 }
    }
    if (buf.isNotEmpty()) rows.add(buf.toList())

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            val rowUnits = row.sumOf { TileCatalog.units(tiles[it].span) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { idx ->
                    val t = tiles[idx]
                    val def = TileCatalog.def(t.metric)
                    val (v, u) = tileValue(t.metric, ref, body, focusToday)
                    val h = if (t.span == "2x2") 168.dp else 88.dp
                    ElevatedCard(
                        Modifier.weight(TileCatalog.units(t.span).toFloat()).height(h)
                            .combinedClickable(onClick = { onOpenDetail(def.detail) }, onLongClick = { onEdit(idx) }),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center) {
                            Text(def.label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(3.dp))
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(v, fontSize = if (t.span == "2x2") 36.sp else 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                if (u.isNotBlank()) { Spacer(Modifier.width(3.dp)); Text(u, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp)) }
                            }
                        }
                    }
                }
                if (rowUnits < 4) Spacer(Modifier.weight((4 - rowUnits).toFloat()))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HealthTileEditor(tile: HealthTile, isNew: Boolean, usedMetrics: Set<String>,
                     onSave: (HealthTile) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var metric by remember { mutableStateOf(tile.metric) }
    var span by remember { mutableStateOf(tile.span) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(if (isNew) "添加小组件" else "编辑小组件", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text("显示内容（已用的不能再选）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TileCatalog.defs.forEach { d ->
                    val enabled = d.key == metric || d.key !in usedMetrics
                    FilterChip(selected = metric == d.key, onClick = { if (enabled) metric = d.key }, enabled = enabled, label = { Text(d.label, fontSize = 12.sp) })
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("大小", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TileCatalog.spans.forEach { (key, label) ->
                    FilterChip(selected = span == key, onClick = { span = key }, label = { Text(label, fontSize = 12.sp) })
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { onSave(HealthTile(metric, span)) }, enabled = metric !in usedMetrics || metric == tile.metric, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)) { Text("保存") }
                if (!isNew) OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)) { Text("删除") }
            }
        }
    }
}
