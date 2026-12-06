package com.hulibuld.healthhub

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class HomeWidgetDef(val key: String, val label: String)

val HomeWidgetCatalog = listOf(
    HomeWidgetDef("rings", "每日目标"),
    HomeWidgetDef("growth", "成长卡"),
    HomeWidgetDef("scores", "三分数"),
    HomeWidgetDef("habits", "习惯"),
    HomeWidgetDef("focus", "专注"),
    HomeWidgetDef("reminder", "提醒"),
    HomeWidgetDef("tasks", "待办")
)

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HomeWidgetEditor(current: String, usedKeys: Set<String>, onSave: (String) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var sel by remember { mutableStateOf(current) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("编辑卡片", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text("卡片内容（已用的不能再选）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HomeWidgetCatalog.forEach { d ->
                    val enabled = d.key == current || d.key !in usedKeys
                    FilterChip(selected = sel == d.key, onClick = { if (enabled) sel = d.key }, enabled = enabled, label = { Text(d.label, fontSize = 12.sp) })
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { onSave(sel) }, enabled = sel !in usedKeys || sel == current, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)) { Text("保存") }
                OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)) { Text("删除") }
            }
        }
    }
}
