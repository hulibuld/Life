package com.hulibuld.healthhub

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 开动面板。
 *
 * 三步，对应"内存满了 → 三个开关没打开"这个成因：
 *  1 清内存：把脑子里挂着的事写下来，写下来就不用再占着注意力。
 *  2 三个开关：一句话动作（清晰）、不做会怎样 / 做成会怎样（重要）、截止时间（紧迫）。
 *  3 计时：45 分钟起步，结束后把这段时间记进专注账本。
 *
 * 不评判、不打分、不算"专注力等级"。只把「开工前该想清楚的几件事」变成四个输入框和一次点击。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LaunchSheet(onOpenTimer: () -> Unit, onDismiss: () -> Unit) {
    val ctx: Context = androidx.compose.ui.platform.LocalContext.current
    var dump by remember { mutableStateOf(LaunchStore.dumpOf(ctx)) }
    var dumpInput by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf(LaunchStore.planOf(ctx)) }
    var saved by remember { mutableStateOf(false) }
    var nextStart by remember { mutableStateOf(LaunchStore.timerActiveUntil(ctx)) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text("开工前，先腾出地方", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "脑子同时能惦记的事是有限的。挂着的杂事不写下来，它就一直占着位置——写下来，它就不用再占着。",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))

            // ---------- 1 清内存 ----------
            SectionLabel("1 · 倒空脑子")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = dumpInput,
                    onValueChange = { dumpInput = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("还没回的消息 / 明天的会 / 要交的作业…", fontSize = 13.sp) },
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    if (dumpInput.isNotBlank()) {
                        LaunchStore.addDump(ctx, dumpInput)
                        dump = LaunchStore.dumpOf(ctx)
                        dumpInput = ""
                    }
                }, shape = RoundedCornerShape(12.dp)) { Text("放下") }
            }
            Spacer(Modifier.height(8.dp))
            if (dump.isEmpty()) {
                Text("现在脑子里是空的。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                dump.forEach { d ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("·", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text(d.text, Modifier.weight(1f), fontSize = 14.sp)
                        Text(
                            "划掉",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                LaunchStore.removeDump(ctx, d.at)
                                dump = LaunchStore.dumpOf(ctx)
                            }.padding(4.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            // ---------- 2 三个开关 ----------
            SectionLabel("2 · 写清四格")
            Text("动作要能立刻动手：动词开头，带个数字，有终点。", fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            PlanField(plan.action, "一句话动作", "例：做完第三章 5 道题") { plan = plan.copy(action = it); saved = false }
            val hints = remember(plan.action) { LaunchStore.checkAction(plan.action) }
            if (plan.action.isNotBlank() && hints.isNotEmpty()) {
                Text(hints.joinToString(" · "), fontSize = 11.sp,
                    color = Color(0xFFB06000), modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
            }
            Spacer(Modifier.height(6.dp))
            PlanField(plan.ifNot, "不做，一年后我在哪", "例：还在原地，作业交不上") { plan = plan.copy(ifNot = it); saved = false }
            Spacer(Modifier.height(6.dp))
            PlanField(plan.ifYes, "做成了，我能变成谁", "例：这门课稳过，不用补考") { plan = plan.copy(ifYes = it); saved = false }
            Spacer(Modifier.height(6.dp))
            PlanField(plan.deadline, "什么时候必须交", "例：今晚 22:30 前") { plan = plan.copy(deadline = it); saved = false }

            Spacer(Modifier.height(10.dp))
            val ok = LaunchStore.hasPlan(plan)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = {
                    LaunchStore.savePlan(ctx, plan)
                    saved = true
                }, enabled = ok, shape = RoundedCornerShape(12.dp)) { Text("存下今天的四格") }
                if (saved) {
                    Spacer(Modifier.width(10.dp))
                    Text("已存", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
            }

            Spacer(Modifier.height(20.dp))

            // ---------- 3 计时 ----------
            SectionLabel("3 · 45 分钟，只做这一件")
            Text("截止时间逼近时人效率最高，所以给自己造一个就在眼前的截止。", fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            val until = nextStart
            if (until != null) {
                Text("计时进行中：还剩 " + fmtLeft(until) + "，从「专注」卡片进去看表盘。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
            } else {
                Button(
                    onClick = {
                        LaunchStore.savePlan(ctx, plan)
                        LaunchStore.startTimer(ctx)
                        onOpenTimer()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("开始 45 分钟", fontSize = 16.sp) }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "结束时如果什么都没变，别怪自己——换一件更值得的事，比在原地加意志力有用。",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun fmtLeft(until: Long): String {
    val s = ((until - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
    return String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60)
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(bottom = 8.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanField(value: String, label: String, placeholder: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = { Text(placeholder, fontSize = 12.sp) },
        shape = RoundedCornerShape(12.dp),
    )
}
