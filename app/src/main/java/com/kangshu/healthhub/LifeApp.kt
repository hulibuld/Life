package com.kangshu.healthhub

import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

private val TITLES = mapOf("today" to "今天", "health" to "健康", "realm" to "修炼", "chat" to "教练", "plugins" to "插件", "me" to "我")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifeApp(prefs: Prefs, activity: Activity, sysDark: Boolean) {
    var tab by remember { mutableStateOf("today") }
    var theme by remember { mutableStateOf(prefs.theme) }
    var fontStep by remember { mutableStateOf(prefs.fontStep) }
    var healthVersion by remember { mutableStateOf(0) }
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> sysDark }
    val scale = listOf(0.9f, 0.95f, 1f, 1.06f, 1.13f)[fontStep.coerceIn(0, 4)]

    val ctx = LocalContext.current
    var pendingEvent by remember { mutableStateOf<GameEvent?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(15000)
            Engagement.addActive(ctx, 15)
            Events.maybeTrigger(ctx, prefs)?.let { pendingEvent = it }
        }
    }

    LifeTheme(dark, scale) {
        if (tab == "focus") {
            FocusScreen(activity) { tab = "today" }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = { Text(TITLES[tab] ?: "Life", fontWeight = FontWeight.Bold, fontSize = 24.sp) },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground
                        )
                    )
                },
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                        NavigationBarItem(selected = tab == "today", onClick = { tab = "today" },
                            icon = { Icon(Icons.Filled.Home, null) }, label = { Text("今天") })
                        NavigationBarItem(selected = tab == "health", onClick = { tab = "health" },
                            icon = { Icon(Icons.Filled.Favorite, null) }, label = { Text("健康") })
                        NavigationBarItem(selected = tab == "chat", onClick = { tab = "chat" },
                            icon = { Icon(Icons.Filled.Email, null) }, label = { Text("教练") })
                        NavigationBarItem(selected = tab == "plugins", onClick = { tab = "plugins" },
                            icon = { Icon(Icons.Filled.Star, null) }, label = { Text("插件") })
                        NavigationBarItem(selected = tab == "me", onClick = { tab = "me" },
                            icon = { Icon(Icons.Filled.Person, null) }, label = { Text("我") })
                    }
                }
            ) { pad ->
                Box(Modifier.padding(pad)) {
                    when (tab) {
                        "today" -> TodayScreen(prefs, onFocus = { tab = "focus" })
                        "health" -> HealthScreen(healthVersion)
                        "chat" -> ChatScreen(prefs)
                        "plugins" -> PluginsScreen(prefs)
                        else -> MeScreen(prefs, theme, fontStep,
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

@Composable
private fun TodayScreen(prefs: Prefs, onFocus: () -> Unit) {
    val ctx = LocalContext.current
    var showRem by remember { mutableStateOf(false) }
    var tasks by remember { mutableStateOf(prefs.tasks()) }
    var input by remember { mutableStateOf("") }
    var gv by remember { mutableIntStateOf(0) }
    val skinInstalled = remember { PluginRepo.skinInstalled(prefs) }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { GrowthCard(prefs, skinInstalled, gv, onChanged = { gv++ }) }
            item {
                ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("专注计时", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        Spacer(Modifier.height(4.dp))
                        Text("今日已专注 ${FocusStore.todayMinutes(ctx)} 分钟", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onFocus, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Text("开始专注 · 待机时钟", fontSize = 16.sp)
                        }
                    }
                }
            }
            item {
                ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("到点提醒", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text("设一个时间，到点弹通知", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton(onClick = { showRem = true }) { Text("设定") }
                    }
                }
            }
            item {
                Text("待办", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
            }
            items(tasks, key = { it.id }) { t ->
                ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = t.done, onCheckedChange = {
                            tasks = tasks.map { if (it.id == t.id) it.copy(done = !it.done) else it }.toMutableList()
                            prefs.saveTasks(tasks)
                            gv++
                        })
                        Text(t.title, Modifier.weight(1f), fontSize = 16.sp)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), singleLine = true,
                placeholder = { Text("加一件要做的事…") }, shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                val txt = input.trim()
                if (txt.isNotEmpty()) { tasks.add(TaskItem(UUID.randomUUID().toString(), txt, "", false)); prefs.saveTasks(tasks); input = "" }
            }, shape = RoundedCornerShape(14.dp)) { Text("加") }
        }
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
}

@Composable
private fun HealthScreen(version: Int) {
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
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(if (ref != null) "数据截至 ${ref.date}" else "暂无数据", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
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
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard("步数", "${ref?.steps ?: 0}", Modifier.weight(1f))
            MetricCard("活动千卡", "${ref?.activeKcal ?: 0}", Modifier.weight(1f))
            MetricCard("静息心率", if ((ref?.hrAvg ?: 0) > 0) "${ref!!.hrAvg}" else "—", Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard("今日专注", "$focusToday 分", Modifier.weight(1f))
            MetricCard("近 7 天专注", "$focusWeek 分", Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
        Text("步数 · 近 14 天", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        val steps = list.takeLast(14).map { it.steps }
        ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Canvas(Modifier.fillMaxWidth().height(120.dp).padding(14.dp)) {
                if (steps.isNotEmpty()) {
                    val max = (steps.maxOrNull() ?: 1).coerceAtLeast(1)
                    val bw = size.width / (steps.size * 1.6f)
                    steps.forEachIndexed { i, v ->
                        val h = size.height * v / max
                        val x = i * (size.width / steps.size) + bw * 0.3f
                        drawRoundRect(Color(0xFF3E6BFF), Offset(x, size.height - h), Size(bw, h),
                            androidx.compose.ui.geometry.CornerRadius(bw / 2, bw / 2))
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("专注 · 近 14 天（分钟）", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Canvas(Modifier.fillMaxWidth().height(120.dp).padding(14.dp)) {
                val max = (focus14.maxOrNull() ?: 0).coerceAtLeast(1)
                if (focus14.any { it > 0 }) {
                    val bw = size.width / (focus14.size * 1.6f)
                    focus14.forEachIndexed { i, v ->
                        val h = size.height * v / max
                        val x = i * (size.width / focus14.size) + bw * 0.3f
                        drawRoundRect(Color(0xFF2AD1C9), Offset(x, size.height - h), Size(bw, h),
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
}


@Composable
private fun MetricCard(label: String, value: String, mod: Modifier) {
    ElevatedCard(mod, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MeScreen(prefs: Prefs, theme: String, fontStep: Int,
                     onTheme: (String) -> Unit, onFont: (Int) -> Unit, onSynced: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(prefs.name) }
    var uid by remember { mutableStateOf(prefs.miUid) }
    var pass by remember { mutableStateOf(prefs.miPass) }
    var syncing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        SectionCard("资料") {
            OutlinedTextField(name, { name = it; prefs.name = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("称呼") }, shape = RoundedCornerShape(12.dp))
        }
        SectionCard("主题") {
            SegRow(listOf("auto" to "跟随系统", "light" to "浅色", "dark" to "深色"), theme) { onTheme(it) }
        }
        SectionCard("字体（五档）") {
            SegRow(listOf("0" to "小", "1" to "较小", "2" to "标准", "3" to "较大", "4" to "大"), fontStep.toString()) { onFont(it.toInt()) }
        }
        SectionCard("小米数据同步") {
            OutlinedTextField(uid, { uid = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("userId") }, shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("passToken") }, shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.height(10.dp))
            Button(onClick = {
                prefs.miUid = uid; prefs.miPass = pass
                if (uid.isBlank() || pass.isBlank()) { Toast.makeText(ctx, "先填 userId 和 passToken", Toast.LENGTH_SHORT).show(); return@Button }
                syncing = true
                scope.launch {
                    val res = withContext(Dispatchers.IO) { XiaomiCloud.sync(uid, pass, "cn", 7) }
                    syncing = false
                    try {
                        val o = JSONObject(res)
                        if (o.optBoolean("ok")) {
                            o.optJSONObject("snapshot")?.let { HealthRepo.file(ctx).writeText(it.toString()) }
                            prefs.miPass = o.optString("passToken", pass); pass = prefs.miPass
                            Toast.makeText(ctx, "同步完成", Toast.LENGTH_SHORT).show(); onSynced()
                        } else Toast.makeText(ctx, "同步失败：" + o.optString("msg"), Toast.LENGTH_LONG).show()
                    } catch (e: Exception) { Toast.makeText(ctx, "解析失败", Toast.LENGTH_SHORT).show() }
                }
            }, enabled = !syncing, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Text(if (syncing) "同步中…" else "立即同步（近 7 天）")
            }
        }
        SectionCard("AI 模型（BYOK）") {
            SegRow(listOf("openai" to "OpenAI兼容", "anthropic" to "Claude", "gemini" to "Gemini"), prefs.provider) { prefs.provider = it }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(prefs.baseUrl, { prefs.baseUrl = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Base URL") }, shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(prefs.model, { prefs.model = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("模型名") }, shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(prefs.apiKey, { prefs.apiKey = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("API Key（本地）") }, shape = RoundedCornerShape(12.dp))
        }
        Text("Life · 原生 · 数据本地优先", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp))
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(14.dp), content = content)
        }
    }
}

@Composable
private fun SegRow(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (id, label) ->
            FilterChip(selected = id == selected, onClick = { onPick(id) }, label = { Text(label, fontSize = 12.sp) }, modifier = Modifier.weight(1f))
        }
    }
}
