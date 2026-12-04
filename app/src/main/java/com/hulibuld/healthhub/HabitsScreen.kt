package com.hulibuld.healthhub

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

/* ---------------- 主界面 ---------------- */

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HabitsScreen(prefs: Prefs, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(HabitRepo.load(ctx)) }
    var detailId by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Habit?>(null) }
    var creating by remember { mutableStateOf(false) }
    fun reload() { list = HabitRepo.load(ctx) }

    val dId = detailId
    if (dId != null) {
        val h = list.firstOrNull { it.id == dId }
        if (h == null) {
            detailId = null
        } else {
            HabitDetail(
                h = h,
                onBack = { detailId = null },
                onEdit = { editing = h },
                onChanged = { reload() }
            )
        }
    } else {
        BackHandler(enabled = !creating && editing == null) { onBack() }
        HabitListHome(
            list = list,
            onOpen = { detailId = it },
            onCreate = { creating = true },
            onQuickToggle = { id ->
                HabitRepo.toggle(ctx, id, Days.today()); reload()
            },
            onQuickAmount = { id ->
                val h = list.firstOrNull { it.id == id }
                if (h != null) {
                    val cur = h.entries[Days.today()] ?: 0
                    val g = h.goal.coerceAtLeast(1)
                    val next = if (cur >= g) 0 else cur + 1
                    HabitRepo.setAmount(ctx, id, Days.today(), next); reload()
                }
            },
            onBack = onBack
        )
    }

    if (creating || editing != null) {
        HabitEditor(
            base = editing,
            onDismiss = { creating = false; editing = null },
            onSave = { hb ->
                HabitRepo.upsert(ctx, hb)
                val wasNew = editing == null
                creating = false; editing = null; reload()
                if (wasNew) detailId = hb.id
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun HabitListHome(
    list: List<Habit>,
    onOpen: (String) -> Unit,
    onCreate: () -> Unit,
    onQuickToggle: (String) -> Unit,
    onQuickAmount: (String) -> Unit,
    onBack: () -> Unit
) {
    val active = list.filter { !it.archived }
    val scheduled = active.filter { HabitEngine.isExpected(it, Days.today()) }
    val doneCount = scheduled.count { HabitEngine.eval(it).todayDone }
    val perfect = remember(list) { perfectStreak(active) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") }
            Text("习惯", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = onCreate, shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Filled.Add, "新习惯", modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("新习惯")
            }
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            // 今日进度卡
            ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
                        val frac = if (scheduled.isEmpty()) 0f else doneCount.toFloat() / scheduled.size
                        val ringColor = MaterialTheme.colorScheme.primary
                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                            val sw = 8.dp.toPx()
                            drawArc(Color(0x22000000), 0f, 360f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
                            drawArc(ringColor, -90f, 360f * frac, false,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$doneCount", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                            Text("/${scheduled.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.width(18.dp))
                    Column {
                        Text(if (scheduled.isEmpty()) "今天没有排期" else if (doneCount >= scheduled.size) "今天全做完啦 🎉" else "今天还有 ${scheduled.size - doneCount} 项",
                            fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text("完美天连击 $perfect 天 · 共 ${active.size} 个习惯", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            if (active.isEmpty()) {
                EmptyHabits(onCreate)
            } else {
                if (scheduled.isNotEmpty()) {
                    SectionTitle("今日")
                    scheduled.forEach { h ->
                        TodayHabitRow(h, onToggle = { onQuickToggle(h.id) }, onAmount = { onQuickAmount(h.id) }, onOpen = { onOpen(h.id) })
                    }
                    Spacer(Modifier.height(8.dp))
                }
                SectionTitle("全部习惯")
                active.forEach { h -> HabitCompactRow(h, onOpen = { onOpen(h.id) }) }
            }
            val archived = list.filter { it.archived }
            if (archived.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("已归档 ${archived.size} 个", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                archived.forEach { h -> HabitCompactRow(h, onOpen = { onOpen(h.id) }) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionTitle(t: String) {
    Text(t, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
}

@Composable
private fun EmptyHabits(onCreate: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🌱", fontSize = 46.sp)
        Spacer(Modifier.height(12.dp))
        Text("还没有习惯", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("从一个每天能做到的小事开始，比如喝水、早睡、背单词", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onCreate, shape = RoundedCornerShape(14.dp)) { Text("建立第一个习惯") }
    }
}

@Composable
private fun TodayHabitRow(h: Habit, onToggle: () -> Unit, onAmount: () -> Unit, onOpen: () -> Unit) {
    val st = remember(h.entries) { HabitEngine.eval(h) }
    val col = Color(h.colorLong())
    val done = st.todayDone
    ElevatedCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.clickable { onOpen() }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(col.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Text(h.emoji, fontSize = 20.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(h.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(h.scheduleLabel() + " · 连击 " + st.streak + " 天", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (h.type == "amount") {
                val v = h.entries[Days.today()] ?: 0
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(col.copy(alpha = 0.12f))
                        .clickable { onAmount() }.padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text("$v", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = col)
                    Text("/${h.goal}", fontSize = 12.sp, color = col.copy(alpha = 0.7f))
                }
            } else {
                CheckCircle(done = done, col = col, onClick = onToggle)
            }
        }
    }
}

@Composable
private fun HabitCompactRow(h: Habit, onOpen: () -> Unit) {
    val st = remember(h.entries) { HabitEngine.eval(h) }
    val col = Color(h.colorLong())
    val recent = remember(h.entries) { HabitEngine.recentDays(h, 7) }
    ElevatedCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.clickable { onOpen() }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(col.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Text(h.emoji, fontSize = 19.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(h.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (h.archived) { Spacer(Modifier.width(6.dp)); Tag("已归档") }
                }
                Text(h.scheduleLabel() + " · 强度 " + st.strength + "%", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🔥", fontSize = 12.sp)
                    Text(" ${st.streak}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (st.streak > 0) col else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                MiniDots(recent, col)
            }
        }
    }
}

@Composable
private fun Tag(t: String) {
    Text(t, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
fun CheckCircle(done: Boolean, col: Color, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (done) 1f else 0.92f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow), label = "chk")
    Box(Modifier.size(38.dp).clickable { onClick() }, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(28.dp).scale(scale).clip(CircleShape)
                .background(if (done) col else Color.Transparent)
                .border(2.dp, if (done) col else MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (done) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun MiniDots(days: List<Pair<String, Int>>, col: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        days.forEach { (_, lv) ->
            val c = when (lv) {
                -1 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                2 -> col
                1 -> col.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.surfaceVariant
            }
            Box(Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(c))
        }
    }
}

/* ---------------- 详情页 ---------------- */

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HabitDetail(h: Habit, onBack: () -> Unit, onEdit: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val st = remember(h.entries) { HabitEngine.eval(h) }
    val col = Color(h.colorLong())
    var confirmDel by remember { mutableStateOf(false) }
    BackHandler { onBack() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") }
            Spacer(Modifier.width(2.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(h.emoji, fontSize = 22.sp); Spacer(Modifier.width(8.dp))
                    Text(h.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Text(h.typeLabel() + " · " + h.scheduleLabel(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "编辑") }
        }
        Column(Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatPill("当前连击", "${st.streak}", "天", col, Modifier.weight(1f))
                StatPill("最长连击", "${st.best}", "天", col, Modifier.weight(1f))
                StatPill("完成率", "${st.rate30}", "%", col, Modifier.weight(1f))
                StatPill("强度", "${st.strength}", "%", col, Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            Text("最近 16 周 · 点格子可补记/取消", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Heatmap(h, weeks = 16, col = col) { date ->
                        if (h.type == "amount") {
                            val cur = h.entries[date] ?: 0
                            HabitRepo.setAmount(ctx, h.id, date, if (cur > 0) 0 else h.goal.coerceAtLeast(1))
                        } else {
                            HabitRepo.toggle(ctx, h.id, date)
                        }
                        onChanged()
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("少", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(4.dp))
                        listOf(0.0f, 0.3f, 0.6f, 1.0f).forEach { a ->
                            Box(Modifier.padding(horizontal = 1.dp).size(11.dp).clip(RoundedCornerShape(3.dp))
                                .background(if (a == 0f) MaterialTheme.colorScheme.surfaceVariant else col.copy(alpha = a)))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("多", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            // 今日进度 / 打卡
            ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("今天", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        if (h.type == "amount") {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text("${h.entries[Days.today()] ?: 0}", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = col)
                                Text(" / ${h.goal} ${h.unit}", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            Text(if (st.todayDone) "已完成 ✓" else "还没打卡", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (h.type == "amount") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AmountStep(-1) {
                                val cur = h.entries[Days.today()] ?: 0
                                HabitRepo.setAmount(ctx, h.id, Days.today(), (cur - 1).coerceAtLeast(0)); onChanged()
                            }
                            Spacer(Modifier.width(8.dp))
                            AmountStep(1) {
                                val cur = h.entries[Days.today()] ?: 0
                                HabitRepo.setAmount(ctx, h.id, Days.today(), cur + 1); onChanged()
                            }
                        }
                    } else {
                        CheckCircle(st.todayDone, col) {
                            HabitRepo.toggle(ctx, h.id, Days.today()); onChanged()
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            // 管理
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val onVacation = h.vacationUntil.isNotBlank() && Days.today() <= h.vacationUntil
                OutlinedButton(onClick = {
                    val now = if (onVacation) "" else Days.shift(Days.today(), 7)
                    HabitRepo.upsert(ctx, h.copy(vacationUntil = now)); onChanged()
                }, modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(14.dp)) {
                    Text(if (onVacation) "结束休假" else "休假 7 天", fontSize = 13.sp)
                }
                OutlinedButton(onClick = {
                    HabitRepo.upsert(ctx, h.copy(archived = !h.archived)); onChanged(); onBack()
                }, modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(14.dp)) {
                    Text(if (h.archived) "恢复" else "归档", fontSize = 13.sp)
                }
                OutlinedButton(onClick = { onEdit() }, modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(14.dp)) {
                    Text("编辑", fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { confirmDel = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.DeleteOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("删除习惯", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            }
            Spacer(Modifier.height(22.dp))
        }
    }

    if (confirmDel) {
        AlertDialog(
            onDismissRequest = { confirmDel = false },
            title = { Text("删除这个习惯？") },
            text = { Text("历史记录也会一并删除，无法恢复。") },
            confirmButton = {
                TextButton(onClick = { HabitRepo.delete(ctx, h.id); confirmDel = false; onChanged(); onBack() }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDel = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun StatPill(label: String, value: String, unit: String, col: Color, mod: Modifier) {
    Column(mod.clip(RoundedCornerShape(16.dp)).background(col.copy(alpha = 0.10f)).padding(vertical = 10.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = col)
            Text(unit, fontSize = 10.sp, color = col.copy(alpha = 0.7f), modifier = Modifier.padding(bottom = 3.dp))
        }
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AmountStep(sign: Int, onTap: () -> Unit) {
    Box(Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable { onTap() }, contentAlignment = Alignment.Center) {
        Text(if (sign > 0) "+" else "−", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Heatmap(h: Habit, weeks: Int, col: Color, onTap: (String) -> Unit) {
    val today = Days.today()
    val start = Days.weekStart(Days.shift(today, -(weeks * 7 - 1)))
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        for (w in 0 until weeks) {
            Column(Modifier.padding(end = 3.dp)) {
                for (d in 0 until 7) {
                    val date = Days.shift(start, w * 7 + d)
                    if (date > today) {
                        Box(Modifier.padding(1.dp).size(13.dp))
                    } else {
                        val expected = HabitEngine.isExpected(h, date)
                        val v = h.entries[date] ?: 0
                        val base = when {
                            !expected -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            h.type == "avoid" -> if (v == 0) col else Color(0xFFFF453A)
                            h.type == "amount" -> if (v >= h.goal.coerceAtLeast(1)) col else if (v > 0) col.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceVariant
                            else -> if (v > 0) col else MaterialTheme.colorScheme.surfaceVariant
                        }
                        Box(
                            Modifier.padding(1.dp).size(13.dp).clip(RoundedCornerShape(3.dp))
                                .background(base).clickable { onTap(date) }
                        )
                    }
                }
            }
        }
    }
}

/* ---------------- 编辑面板 ---------------- */

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HabitEditor(base: Habit?, onSave: (Habit) -> Unit, onDismiss: () -> Unit) {
    var name by remember(base?.id) { mutableStateOf(base?.name ?: "") }
    var emoji by remember(base?.id) { mutableStateOf(base?.emoji ?: HabitEmojis.first()) }
    var colorIdx by remember(base?.id) { mutableIntStateOf(base?.colorIdx ?: 0) }
    var type by remember(base?.id) { mutableStateOf(base?.type ?: "build") }
    var schedule by remember(base?.id) { mutableStateOf(base?.schedule ?: "daily") }
    var weeklyTarget by remember(base?.id) { mutableIntStateOf(base?.weeklyTarget ?: 3) }
    var weekdayMask by remember(base?.id) { mutableIntStateOf(base?.weekdayMask ?: 0b1111111) }
    var intervalN by remember(base?.id) { mutableIntStateOf(base?.intervalN ?: 2) }
    var unit by remember(base?.id) { mutableStateOf(base?.unit ?: "次") }
    var goal by remember(base?.id) { mutableIntStateOf(base?.goal ?: 1) }
    val col = Color(HabitColors[colorIdx.coerceIn(0, HabitColors.size - 1)])

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 30.dp).verticalScroll(rememberScrollState())) {
            Text(if (base == null) "新建习惯" else "编辑习惯", fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))

            OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("名称") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))

            Spacer(Modifier.height(14.dp))
            Text("图标", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HabitEmojis.forEach { e ->
                    val sel = e == emoji
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (sel) col.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { emoji = e }, contentAlignment = Alignment.Center) { Text(e, fontSize = 18.sp) }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("颜色", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HabitColors.forEachIndexed { i, c ->
                    val sel = i == colorIdx
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color(c))
                        .then(if (sel) Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f), CircleShape) else Modifier)
                        .clickable { colorIdx = i })
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("类型", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("build" to "养成", "avoid" to "戒除", "amount" to "计量").forEach { (k, lb) ->
                    FilterChip(selected = type == k, onClick = { type = k }, label = { Text(lb, fontSize = 12.sp) })
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("频率", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("daily" to "每天", "weekly" to "每周 N 次", "weekdays" to "指定星期", "interval" to "每隔 N 天").forEach { (k, lb) ->
                    FilterChip(selected = schedule == k, onClick = { schedule = k }, label = { Text(lb, fontSize = 12.sp) })
                }
            }
            Spacer(Modifier.height(8.dp))
            when (schedule) {
                "weekly" -> Stepper("每周目标", weeklyTarget, 1, 7, "次") { weeklyTarget = it }
                "interval" -> Stepper("间隔天数", intervalN, 2, 30, "天") { intervalN = it }
                "weekdays" -> {
                    val names = "一二三四五六日"
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (0..6).forEach { i ->
                            val sel = weekdayMask and (1 shl i) != 0
                            Box(Modifier.size(36.dp).clip(CircleShape)
                                .background(if (sel) col else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { weekdayMask = if (sel) weekdayMask and (1 shl i).inv() else weekdayMask or (1 shl i) },
                                contentAlignment = Alignment.Center) {
                                Text(names[i].toString(), fontSize = 13.sp, color = if (sel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            if (type == "amount") {
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(unit, { unit = it }, singleLine = true, label = { Text("单位（如 杯/页/公里）") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
                Spacer(Modifier.height(8.dp))
                Stepper("每日目标", goal, 1, 99, unit) { goal = it }
            }

            Spacer(Modifier.height(22.dp))
            Button(
                onClick = {
                    val nm = name.trim().ifBlank { "新习惯" }
                    val hb = Habit(
                        id = base?.id ?: UUID.randomUUID().toString(),
                        name = nm, emoji = emoji, colorIdx = colorIdx, type = type, schedule = schedule,
                        weeklyTarget = weeklyTarget, weekdayMask = weekdayMask, intervalN = intervalN,
                        unit = unit.ifBlank { "次" }, goal = goal.coerceAtLeast(1),
                        createdAt = base?.createdAt ?: Days.today(),
                        archived = base?.archived ?: false, vacationUntil = base?.vacationUntil ?: "",
                        entries = base?.entries ?: emptyMap()
                    )
                    onSave(hb)
                },
                modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)
            ) { Text(if (base == null) "创建" else "保存", fontSize = 16.sp) }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, min: Int, max: Int, suffix: String, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f))
        AmountStep(-1) { if (value > min) onChange(value - 1) }
        Text("$value $suffix", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp).widthIn(min = 46.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        AmountStep(1) { if (value < max) onChange(value + 1) }
    }
}

/* ---------------- 今天页卡片 ---------------- */

@Composable
fun HabitsCard(version: Int, onOpen: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val active = remember(version) { HabitRepo.active(ctx) }
    val scheduled = remember(version) { HabitRepo.todayScheduled(ctx) }
    val done = scheduled.count { HabitEngine.eval(it).todayDone }

    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("今日习惯", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                if (scheduled.isNotEmpty()) {
                    Text("$done/${scheduled.size}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(10.dp))
            if (active.isEmpty()) {
                Text("还没有习惯，点这里建立第一个 →", fontSize = 14.sp, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpen() }.padding(vertical = 10.dp))
            } else {
                scheduled.take(4).forEach { h ->
                    val st = HabitEngine.eval(h)
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(h.emoji, fontSize = 17.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(h.name, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("🔥${st.streak}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        if (h.type == "amount") {
                            val v = h.entries[Days.today()] ?: 0
                            Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(h.colorLong()).copy(alpha = 0.14f)).clickable {
                                HabitRepo.toggle(ctx, h.id, Days.today()); onChanged()
                            }.padding(horizontal = 10.dp, vertical = 4.dp)) {
                                Text("$v/${h.goal}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(h.colorLong()))
                            }
                        } else {
                            CheckCircle(st.todayDone, Color(h.colorLong())) {
                                HabitRepo.toggle(ctx, h.id, Days.today()); onChanged()
                            }
                        }
                    }
                }
                if (scheduled.isEmpty()) Text("今天没有排期的习惯", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text("查看全部 / 管理 →", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onOpen() }.padding(vertical = 6.dp))
            }
        }
    }
}

/* ---------------- 辅助 ---------------- */

private fun perfectStreak(list: List<Habit>): Int {
    if (list.isEmpty()) return 0
    var streak = 0
    var d = Days.today()
    for (i in 0 until 120) {
        val scheduled = list.filter { HabitEngine.isExpected(it, d) }
        if (scheduled.isEmpty()) { d = Days.shift(d, -1); continue }
        val all = scheduled.all { HabitEngine.dayDone(it, d) }
        if (all) streak++ else { if (d != Days.today()) break }
        d = Days.shift(d, -1)
    }
    return streak
}
