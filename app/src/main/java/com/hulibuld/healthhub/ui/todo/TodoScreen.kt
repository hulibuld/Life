package com.hulibuld.healthhub.ui.todo

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hulibuld.healthhub.core.ui.charts.ProgressRing
import com.hulibuld.healthhub.core.ui.theme.LocalLifeColors
import com.hulibuld.healthhub.data.local.HabitEntity
import com.hulibuld.healthhub.di.AppContainer
import com.hulibuld.healthhub.domain.engine.DayStatus
import com.hulibuld.healthhub.system.FocusTimerService
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

@Composable
fun TodoScreen(
    container: AppContainer,
    onOpenHabits: () -> Unit,
    onOpenFocus: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sem = LocalLifeColors.current
    val tasks by container.taskRepository.observeAllTasks().collectAsStateWithLifecycle(emptyList())
    val habitsWithStats by container.habitRepository.observeHabitsWithStats().collectAsStateWithLifecycle(emptyList())
    val focusState by FocusTimerService.state.collectAsStateWithLifecycle()

    var showAddTask by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddTask = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Filled.Add, contentDescription = "新增待办")
            }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("待办", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }

            // Two deep-dive capsules: Habits (pro) & StandBy Focus (pro)
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Card(
                        modifier = Modifier.weight(1f).clickable { onOpenHabits() },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text("习惯引擎", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Spacer(Modifier.height(4.dp))
                            val doneCount = habitsWithStats.count {
                                it.second.todayStatus == DayStatus.COMPLETED || it.second.todayStatus == DayStatus.MINIMUM_VIABLE
                            }
                            Text(
                                "今日 $doneCount / ${habitsWithStats.size} · 16周热力图 ›",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Card(
                        modifier = Modifier.weight(1f).clickable { onOpenFocus() },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (focusState.running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                        )
                    ) {
                        val fg = if (focusState.running) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        Column(Modifier.padding(14.dp)) {
                            Text("StandBy 专注", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = fg)
                            Spacer(Modifier.height(4.dp))
                            val sub = if (focusState.running) {
                                "计时中 %02d:%02d".format(focusState.remainingSeconds / 60, focusState.remainingSeconds % 60)
                            } else "横屏待机时钟 · 防漂移 ›"
                            Text(sub, fontSize = 11.sp, color = fg.copy(alpha = 0.78f))
                        }
                    }
                }
            }

            // Quick today habits check strip
            if (habitsWithStats.isNotEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("今日习惯快打", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            habitsWithStats.take(5).forEach { (habit, stats) ->
                                val isDone = stats.todayStatus == DayStatus.COMPLETED || stats.todayStatus == DayStatus.MINIMUM_VIABLE
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        scope.launch { container.habitRepository.toggleOrIncrement(habit) }
                                    }.padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(habit.name, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        Text(
                                            "强度 ${stats.strengthPercent.toInt()}% · 连击 ${stats.currentStreak}天",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { scope.launch { container.habitRepository.toggleOrIncrement(habit) } },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text(if (isDone) "已达标" else "打卡", fontSize = 12.sp, color = if (isDone) sem.positive else MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text("今日待办（${tasks.count { !it.isCompleted }} 项待完成）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }

            if (tasks.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Text(
                            "暂无待办，点右下角 + 添加，或让 AI 教练为你拆解。",
                            modifier = Modifier.padding(16.dp),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(tasks, key = { it.id }) { task ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = task.isCompleted,
                                onCheckedChange = { scope.launch { container.taskRepository.toggleTask(task) } }
                            )
                            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                                Text(
                                    text = task.title,
                                    fontSize = 15.sp,
                                    textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                                    color = if (task.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                )
                                task.reminderTime?.let { rt ->
                                    Text("闹钟提醒 $rt", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            IconButton(onClick = { scope.launch { container.taskRepository.deleteTask(task) } }) {
                                Icon(Icons.Filled.Delete, contentDescription = "删除", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddTask) {
        var title by remember { mutableStateOf("") }
        var reminder by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddTask = false },
            title = { Text("新增待办") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("待办内容") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = reminder,
                        onValueChange = { reminder = it },
                        label = { Text("可选提醒时间 (HH:mm)") },
                        placeholder = { Text("例如 22:30") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (title.isNotBlank()) {
                        scope.launch { container.taskRepository.addTask(title, reminder.trim().ifBlank { null }) }
                        showAddTask = false
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAddTask = false }) { Text("取消") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitsDetailScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sem = LocalLifeColors.current
    val habitsWithStats by container.habitRepository.observeHabitsWithStats().collectAsStateWithLifecycle(emptyList())
    var showCreate by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("习惯引擎", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "返回") }
                },
                actions = {
                    TextButton(onClick = { showCreate = true }) { Text("新建") }
                }
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (habitsWithStats.isEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                        Text(
                            "还没有习惯。点右上角「新建」，支持养成/戒除/计量与低电量保底线。",
                            modifier = Modifier.padding(16.dp),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            items(habitsWithStats, key = { it.first.id }) { (habit, stats) ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(habit.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(
                                    "强度 ${stats.strengthPercent.toInt()}% · 连击 ${stats.currentStreak} · 30天 ${(stats.completionRate30d * 100).toInt()}%",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (habit.minTargetVal != null && habit.type == "MEASURE") {
                                    TextButton(onClick = {
                                        scope.launch { container.habitRepository.toggleOrIncrement(habit, useMinFloor = true) }
                                    }) { Text("保底", fontSize = 12.sp) }
                                }
                                FilledTonalButton(onClick = {
                                    scope.launch { container.habitRepository.toggleOrIncrement(habit) }
                                }) {
                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        // 16-week interactive heatmap (tap any past cell to backfill/toggle)
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            stats.heatmap16Weeks.forEach { week ->
                                Column(
                                    Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    week.forEach { cell ->
                                        val color = when (cell.status) {
                                            DayStatus.COMPLETED -> sem.positive
                                            DayStatus.MINIMUM_VIABLE -> sem.warning
                                            DayStatus.VACATION -> MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                            else -> MaterialTheme.colorScheme.surfaceVariant
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(color)
                                                .clickable(enabled = cell.status != DayStatus.FUTURE) {
                                                    scope.launch {
                                                        container.habitRepository.toggleOrIncrement(habit, cell.date.toString())
                                                    }
                                                }
                                        )
                                    }
                                }
                            }
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { scope.launch { container.habitRepository.setVacation(habit.id, 7) } }) {
                                Text(if (habit.vacationUntilKey != null) "休假至 ${habit.vacationUntilKey}" else "休假 7 天", fontSize = 11.sp)
                            }
                            TextButton(onClick = { scope.launch { container.habitRepository.deleteHabit(habit.id) } }) {
                                Text("删除", fontSize = 11.sp, color = sem.danger)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf("BUILD") }
        var target by remember { mutableStateOf("1") }
        var minFloor by remember { mutableStateOf("") }
        var unit by remember { mutableStateOf("次") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("新建习惯") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("BUILD" to "养成", "QUIT" to "戒除", "MEASURE" to "计量").forEach { (k, l) ->
                            FilterChip(selected = type == k, onClick = { type = k }, label = { Text(l, fontSize = 12.sp) })
                        }
                    }
                    if (type == "MEASURE") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("满血目标") }, modifier = Modifier.weight(1f), singleLine = true)
                            OutlinedTextField(value = minFloor, onValueChange = { minFloor = it }, label = { Text("低电量保底") }, modifier = Modifier.weight(1f), singleLine = true)
                        }
                        OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("单位（分钟/页/km）") }, singleLine = true)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) {
                        scope.launch {
                            container.habitRepository.createHabit(
                                HabitEntity(
                                    id = UUID.randomUUID().toString(),
                                    name = name.trim(),
                                    type = type,
                                    targetVal = target.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0,
                                    minTargetVal = minFloor.toDoubleOrNull(),
                                    unit = unit.ifBlank { "次" },
                                    startDateKey = LocalDate.now().toString()
                                )
                            )
                        }
                        showCreate = false
                    }
                }) { Text("创建") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("取消") } }
        )
    }
}

@Composable
fun StandByFocusScreen(
    activity: Activity,
    onExit: () -> Unit
) {
    val ctx = LocalContext.current
    val focusState by FocusTimerService.state.collectAsStateWithLifecycle()
    var presetMinutes by remember { mutableIntStateOf(25) }

    // Landscape immersive while in StandBy; restore UNSPECIFIED (never hard-lock portrait!) on exit
    DisposableEffect(Unit) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val w = activity.window
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val c = WindowCompat.getInsetsController(w, w.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            c.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    val rem = if (focusState.running) focusState.remainingSeconds else presetMinutes * 60
    val tot = if (focusState.running) focusState.totalSeconds.coerceAtLeast(1) else presetMinutes * 60
    val progress = 1f - (rem.toFloat() / tot.toFloat())
    val nowClock = remember(focusState.remainingSeconds) {
        LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
    }

    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0A0A0C)).padding(28.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            // Left: Big StandBy Desk Clock
            Column(horizontalAlignment = Alignment.Start) {
                Text(nowClock, fontSize = 82.sp, fontWeight = FontWeight.Light, color = Color(0xFFF4EEE6))
                Text(
                    if (focusState.running) "前台服务防漂移计时中 · 可安全锁屏" else "StandBy 待机专注时钟",
                    fontSize = 13.sp,
                    color = Color(0xFF9B9288)
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 25, 45, 60).forEach { m ->
                        FilterChip(
                            selected = presetMinutes == m && !focusState.running,
                            onClick = { if (!focusState.running) presetMinutes = m },
                            label = { Text("${m}m", color = Color(0xFFF4EEE6)) }
                        )
                    }
                }
            }

            // Right: Countdown Ring + Controls
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(180.dp)) {
                    ProgressRing(
                        progress = progress,
                        color = Color(0xFFE7C9A0),
                        modifier = Modifier.fillMaxSize(),
                        strokeWidth = 10f
                    )
                    Text(
                        "%02d:%02d".format(rem / 60, rem % 60),
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFF4EEE6)
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!focusState.running) {
                        Button(
                            onClick = { FocusTimerService.start(ctx, presetMinutes, "focus") },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE7C9A0), contentColor = Color.Black)
                        ) { Text("开始专注") }
                    } else {
                        Button(
                            onClick = {
                                if (focusState.paused) FocusTimerService.resume(ctx) else FocusTimerService.pause(ctx)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE7C9A0), contentColor = Color.Black)
                        ) { Text(if (focusState.paused) "继续" else "暂停") }
                        OutlinedButton(onClick = { FocusTimerService.stop(ctx) }) {
                            Text("结束并落账", color = Color(0xFFF4EEE6))
                        }
                    }
                    TextButton(onClick = onExit) { Text("退出", color = Color(0xFF9B9288)) }
                }
            }
        }
    }
}
