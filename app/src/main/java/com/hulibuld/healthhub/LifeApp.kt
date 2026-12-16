package com.hulibuld.healthhub

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

private val NAV = listOf(
    NavItem("today", "今天", Icons.Filled.Home),
    NavItem("health", "健康", Icons.Filled.Favorite),
    NavItem("chat", "教练", Icons.Filled.Email),
    NavItem("me", "设置", Icons.Filled.Person)
)
private val TITLES = mapOf("today" to "今天", "health" to "健康", "chat" to "教练", "me" to "设置")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifeApp(prefs: Prefs, activity: Activity, sysDark: Boolean) {
    remember { prefs.ensureHabitsWidget() }
    remember { prefs.ensureScoresWidget() }
    remember { prefs.ensureRingsWidget() }
    var tab by remember { mutableStateOf("today") }
    var showHabits by remember { mutableStateOf(false) }
    var theme by remember { mutableStateOf(prefs.theme) }
    var fontStep by remember { mutableStateOf(prefs.fontStep) }
    var healthVersion by remember { mutableStateOf(0) }
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> sysDark }
    val scale = listOf(0.9f, 0.95f, 1f, 1.06f, 1.13f)[fontStep.coerceIn(0, 4)]

    val ctx = LocalContext.current
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    var pendingEvent by remember { mutableStateOf<GameEvent?>(null) }
    BackHandler(enabled = tab != "today") { tab = "today" }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(20000)
            Events.maybeTrigger(ctx, prefs)?.let { pendingEvent = it }
        }
    }

    LifeTheme(dark, scale) {
        if (tab == "focus") {
            FocusScreen(activity) { tab = "today" }
        } else if (showHabits) {
            HabitsScreen(prefs) { showHabits = false }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    if (tab != "me") TopAppBar(
                        title = { Text(TITLES[tab] ?: "Life", fontWeight = FontWeight.Bold, fontSize = 26.sp) },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground
                        )
                    )
                },
                bottomBar = {
                    if (!imeVisible) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            LifeBottomBar(NAV, tab) { tab = it }
                        }
                    }
                }
            ) { pad ->
                Box(Modifier.padding(pad)) {
                    when (tab) {
                        "today" -> TodayScreen(prefs, onFocus = { tab = "focus" }, onOpenHabits = { showHabits = true })
                        "health" -> HealthScreen(prefs, healthVersion)
                        "chat" -> ChatScreen(prefs)
                        else -> SettingsScreen(prefs, theme, fontStep,
                            onTheme = { theme = it; prefs.theme = it },
                            onFont = { fontStep = it; prefs.fontStep = it },
                            onSynced = { healthVersion++ })
                    }
                }
            }
        }
        pendingEvent?.let { ev ->
            EventDialog(ev) { opt ->
                Events.resolve(ctx, opt.delta)
                if (opt.result.isNotBlank()) android.widget.Toast.makeText(ctx, opt.result, android.widget.Toast.LENGTH_SHORT).show()
                pendingEvent = null
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TodayScreen(prefs: Prefs, onFocus: () -> Unit, onOpenHabits: () -> Unit) {
    val ctx = LocalContext.current
    var showRem by remember { mutableStateOf(false) }
    var tasks by remember { mutableStateOf(prefs.tasks()) }
    var gv by remember { mutableIntStateOf(0) }
    var hVer by remember { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    val skinInstalled = remember { PluginRepo.skinInstalled(prefs) }
    var widgets by remember { mutableStateOf(prefs.homeWidgets()) }
    var editingW by remember { mutableStateOf<Int?>(null) }
    var showLaunch by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        LaunchCard(onOpen = { showLaunch = true })
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("我的卡片 · 长按编辑", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            IconButton(onClick = {
                val used = widgets.toSet()
                val next = HomeWidgetCatalog.firstOrNull { it.key !in used }?.key
                if (next != null) { widgets = widgets.toMutableList().also { it.add(next) }; prefs.saveHomeWidgets(widgets) }
            }, modifier = Modifier.size(30.dp)) { Icon(Icons.Filled.Add, "添加卡片", tint = MaterialTheme.colorScheme.primary) }
        }
        widgets.forEachIndexed { idx, key ->
            Box(Modifier.fillMaxWidth().padding(bottom = 8.dp)
                .combinedClickable(onClick = {}, onLongClick = { editingW = idx })) {
                when (key) {
                    "rings" -> GoalRingsCard(prefs, gv, onChanged = { gv++ })
                    "growth" -> GrowthCard(prefs, skinInstalled, gv, onChanged = { gv++ })
                    "scores" -> ScoresCard(prefs, gv, onChanged = { gv++ })
                    "habits" -> HabitsCard(hVer, onOpen = onOpenHabits, onChanged = { hVer++ })
                    "focus" -> FocusCard(ctx, onFocus)
                    "reminder" -> ReminderCard { showRem = true }
                    "tasks" -> TasksCard(tasks, onToggle = { id ->
                        tasks = tasks.map { if (it.id == id) it.copy(done = !it.done) else it }.toMutableList()
                        prefs.saveTasks(tasks); gv++
                    }, onAdd = { showAdd = true })
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    if (showLaunch) {
        LaunchSheet(onOpenTimer = { showLaunch = false; onFocus() }, onDismiss = { showLaunch = false })
    }
    if (showRem) {
        var t by remember { mutableStateOf("07:00") }
        AlertDialog(
            onDismissRequest = { showRem = false },
            title = { Text("设定提醒") },
            text = { OutlinedTextField(t, { t = it }, singleLine = true, label = { Text("时间 HH:MM") }) },
            confirmButton = { TextButton(onClick = { Reminders.schedule(ctx, 7001, Reminders.nextAt(t), "Life 提醒", "到点了"); showRem = false; android.widget.Toast.makeText(ctx, "提醒已设 " + t, android.widget.Toast.LENGTH_SHORT).show() }) { Text("设定") } },
            dismissButton = { TextButton(onClick = { showRem = false }) { Text("取消") } }
        )
    }
    if (showAdd) {
        var t by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("新待办") },
            text = { OutlinedTextField(t, { t = it }, singleLine = true, placeholder = { Text("做什么") }, shape = RoundedCornerShape(12.dp)) },
            confirmButton = {
                TextButton(onClick = {
                    val s = t.trim()
                    if (s.isNotEmpty()) { tasks = tasks.toMutableList().also { it.add(TaskItem(UUID.randomUUID().toString(), s, "", false)) }; prefs.saveTasks(tasks) }
                    showAdd = false
                }) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("取消") } }
        )
    }
    editingW?.let { idx ->
        if (idx in widgets.indices) HomeWidgetEditor(widgets[idx],
            usedKeys = widgets.filterIndexed { i, _ -> i != idx }.toSet(),
            onSave = { k -> widgets = widgets.toMutableList().also { it[idx] = k }; prefs.saveHomeWidgets(widgets); editingW = null },
            onDelete = { widgets = widgets.toMutableList().also { it.removeAt(idx) }; prefs.saveHomeWidgets(widgets); editingW = null },
            onDismiss = { editingW = null })
    }
}

@Composable
private fun LaunchCard(onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val plan = remember { LaunchStore.planOf(ctx) }
    val dumped = remember { LaunchStore.dumpOf(ctx) }
    val open = LaunchStore.hasPlan(plan)
    ElevatedCard(Modifier.fillMaxWidth().clickable { onOpen() }, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("开动", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            if (open) {
                Text(plan.action.ifBlank { "四格已写，还差一句话动作" }, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                val tail = buildList {
                    if (plan.deadline.isNotBlank()) add("截止 " + plan.deadline)
                    if (dumped.isNotEmpty()) add("脑子外挂着 " + dumped.size + " 件")
                }
                Text(tail.joinToString(" · ").ifBlank { "写完了就点进去开工" }, fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("坐不住不是意志力问题", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("先倒空脑子里挂着的，再把今天这件事写清、写值得、写完截止", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            Button(onClick = onOpen, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Text(if (open) "继续 · 45 分钟" else "开工前 3 分钟", fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun FocusCard(ctx: android.content.Context, onFocus: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("专注计时", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            Spacer(Modifier.height(4.dp))
            Text("今日已专注 " + FocusStore.todayMinutes(ctx) + " 分钟", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Button(onClick = onFocus, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("开始专注 · 待机时钟", fontSize = 16.sp) }
        }
    }
}

@Composable
private fun ReminderCard(onSet: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("到点提醒", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text("设一个时间，到点弹通知", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(onClick = onSet) { Text("设定") }
        }
    }
}

@Composable
private fun TasksCard(tasks: List<TaskItem>, onToggle: (String) -> Unit, onAdd: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("待办", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = onAdd, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.Add, "添加待办", tint = MaterialTheme.colorScheme.primary) }
        }
        tasks.forEach { t ->
            ElevatedCard(Modifier.fillMaxWidth().padding(bottom = 6.dp), shape = RoundedCornerShape(14.dp)) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = t.done, onCheckedChange = { onToggle(t.id) })
                    Text(t.title, Modifier.weight(1f), fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun HealthScreen(prefs: Prefs, version: Int) {
    val ctx = LocalContext.current
    val list = remember(version) { HealthRepo.load(ctx) }
    val ref = remember(version) { HealthRepo.refDay(list) }
    val r = remember(ref) {
        if (ref == null) 60 else {
            val sleepH = ref.sleepMin / 60f
            ((minOf(1f, sleepH / 8f)) * 55 + (1 - minOf(1f, ref.stress / 100f)) * 25 + minOf(1f, ref.steps / 9000f) * 12 + 8f).toInt().coerceIn(28, 100)
        }
    }
    val focusToday = remember(version) { FocusStore.todayMinutes(ctx) }
    val focusWeek = remember(version) { FocusStore.totalLast(ctx, 7) }
    val focus14 = remember(version) { FocusStore.recent(ctx, 14).map { it.second } }
    val workouts = remember(version) { HealthRepo.workouts(ctx) }
    var wVer by remember { mutableIntStateOf(0) }
    val bodyList = remember(version, wVer) {
        val map = LinkedHashMap<String, BodyStat>()
        HealthRepo.body(ctx).forEach { map[it.date] = it }
        prefs.weightLog().forEach { (d, w) -> map[d] = BodyStat(d, w, 0.0) }
        map.values.sortedBy { it.date }
    }
    var detail by remember { mutableStateOf<String?>(null) }
    var tiles by remember { mutableStateOf(prefs.healthTiles()) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var addingNew by remember { mutableStateOf(false) }
    var showTrends by remember { mutableStateOf(false) }
    var showWeight by remember { mutableStateOf(false) }

    BackHandler(enabled = detail != null) { detail = null }
    BackHandler(enabled = detail == null && showTrends) { showTrends = false }
    if (detail != null) {
        HealthDetail(detail!!, list, ref, focusToday, focusWeek, focus14, workouts, bodyList) { detail = null }
        return
    }
    if (showTrends) {
        TrendsScreen(list, bodyList, onBack = { showTrends = false }, onOpen = { t -> detail = t; showTrends = false })
        return
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(if (ref != null) "数据截至 ${ref.date}" else "暂无数据", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        ElevatedCard(Modifier.fillMaxWidth().clickable { detail = "readiness" }, shape = RoundedCornerShape(24.dp)) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val sw = 9.dp.toPx()
                        drawArc(Color(0x22000000), 0f, 360f, false, style = Stroke(sw))
                        drawArc(if (r >= 75) Color(0xFF30D158) else if (r >= 60) Color(0xFFFF9F0A) else Color(0xFFFF453A),
                            -90f, 360f * r / 100f, false, style = Stroke(sw, cap = StrokeCap.Round))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$r", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                        Text("就绪", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(20.dp))
                Column {
                    Text(if (r >= 75) "状态在线" else if (r >= 60) "稳中偏平" else "建议轻量", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("睡眠 ${if (ref != null) "%.1f".format(ref.sleepMin / 60f) else "—"}h · 睡眠分 ${ref?.sleepScore ?: "—"} · 压力 ${ref?.stress ?: "—"}",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        InsightCard(prefs)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { showTrends = true }, modifier = Modifier.weight(1f).height(44.dp), shape = RoundedCornerShape(14.dp)) {
                Text("📈 趋势总览", fontSize = 14.sp)
            }
            OutlinedButton(onClick = { showWeight = true }, modifier = Modifier.weight(1f).height(44.dp), shape = RoundedCornerShape(14.dp)) {
                Text("⚖ 记录体重", fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        HealthTileGrid(tiles, ref, bodyList, focusToday,
            onOpenDetail = { detail = it },
            onEdit = { editing = it })
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { addingNew = true }, enabled = tiles.size < TileCatalog.defs.size, modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(14.dp)) {
            Text("＋ 添加小组件", fontSize = 14.sp)
        }
        Spacer(Modifier.height(16.dp))
        Text("步数 · 近 14 天", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        val steps = list.takeLast(14).map { it.steps }
        ElevatedCard(Modifier.fillMaxWidth().clickable { detail = "steps14" }, shape = RoundedCornerShape(20.dp)) {
            Canvas(Modifier.fillMaxWidth().height(120.dp).padding(14.dp)) {
                if (steps.isNotEmpty()) {
                    val max = (steps.maxOrNull() ?: 1).coerceAtLeast(1)
                    val bw = size.width / (steps.size * 1.6f)
                    steps.forEachIndexed { i, v ->
                        val h = size.height * v / max
                        val x = i * (size.width / steps.size) + bw * 0.3f
                        drawRoundRect(Color(0xFF4A4A4E), Offset(x, size.height - h), Size(bw, h),
                            androidx.compose.ui.geometry.CornerRadius(bw / 2, bw / 2))
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("专注 · 近 14 天（分钟）", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        ElevatedCard(Modifier.fillMaxWidth().clickable { detail = "focus14" }, shape = RoundedCornerShape(20.dp)) {
            Canvas(Modifier.fillMaxWidth().height(120.dp).padding(14.dp)) {
                val max = (focus14.maxOrNull() ?: 0).coerceAtLeast(1)
                if (focus14.any { it > 0 }) {
                    val bw = size.width / (focus14.size * 1.6f)
                    focus14.forEachIndexed { i, v ->
                        val h = size.height * v / max
                        val x = i * (size.width / focus14.size) + bw * 0.3f
                        drawRoundRect(Color(0xFF8A8A8E), Offset(x, size.height - h), Size(bw, h),
                            androidx.compose.ui.geometry.CornerRadius(bw / 2, bw / 2))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(if (focusToday == 0 && focusWeek == 0) "还没有专注记录 —— 去今天页「开始专注」跑一个 25 分钟。"
            else "本周累计 $focusWeek 分钟 · 今日 $focusToday 分钟",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
    }

    editing?.let { idx ->
        if (idx in tiles.indices) {
            val used = tiles.filterIndexed { i, _ -> i != idx }.map { it.metric }.toSet()
            HealthTileEditor(tiles[idx], isNew = false, usedMetrics = used,
                onSave = { nt -> tiles = tiles.toMutableList().also { it[idx] = nt }; prefs.saveHealthTiles(tiles); editing = null },
                onDelete = { tiles = tiles.toMutableList().also { it.removeAt(idx) }; prefs.saveHealthTiles(tiles); editing = null },
                onDismiss = { editing = null })
        }
    }
    if (addingNew) {
        HealthTileEditor(HealthTile("steps"), isNew = true, usedMetrics = tiles.map { it.metric }.toSet(),
            onSave = { nt -> tiles = tiles.toMutableList().also { it.add(nt) }; prefs.saveHealthTiles(tiles); addingNew = false },
            onDelete = { addingNew = false },
            onDismiss = { addingNew = false })
    }
    if (showWeight) {
        var w by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showWeight = false },
            title = { Text("记录体重") },
            text = { OutlinedTextField(w, { w = it }, singleLine = true, label = { Text("体重 kg") }, shape = RoundedCornerShape(12.dp)) },
            confirmButton = {
                TextButton(onClick = {
                    val v = w.trim().toDoubleOrNull()
                    if (v != null && v > 0) { prefs.addWeight(Days.today(), v); wVer++ }
                    showWeight = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showWeight = false }) { Text("取消") } }
        )
    }
}
