package com.hulibuld.healthhub.ui.status

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hulibuld.healthhub.core.result.AppResult
import com.hulibuld.healthhub.core.ui.charts.MiniBarChart
import com.hulibuld.healthhub.core.ui.charts.ProgressRing
import com.hulibuld.healthhub.core.ui.charts.SmoothAreaChart
import com.hulibuld.healthhub.core.ui.theme.LocalLifeColors
import com.hulibuld.healthhub.di.AppContainer
import com.hulibuld.healthhub.domain.engine.DailyBiometrics
import com.hulibuld.healthhub.domain.engine.DailyScoreInput
import com.hulibuld.healthhub.domain.engine.DayStatus
import com.hulibuld.healthhub.domain.engine.MicroProgressEngine
import com.hulibuld.healthhub.domain.engine.ScoreCalculator
import com.hulibuld.healthhub.domain.plugin.PluginEncounterSpec
import com.hulibuld.healthhub.domain.plugin.PluginEngine
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun StatusScreen(
    container: AppContainer,
    onOpenHabits: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sem = LocalLifeColors.current
    val healthList by container.healthRepository.observeRecentHealth(90).collectAsStateWithLifecycle(emptyList())
    val weights by container.healthRepository.observeBodyMetrics(90).collectAsStateWithLifecycle(emptyList())
    val habitsWithStats by container.habitRepository.observeHabitsWithStats().collectAsStateWithLifecycle(emptyList())
    val focusSessions by container.focusRepository.observeSessions().collectAsStateWithLifecycle(emptyList())
    val settings by container.settingsDataStore.settingsFlow.collectAsStateWithLifecycle(
        com.hulibuld.healthhub.data.local.UserSettings()
    )
    val enabledPlugins by container.pluginRepository.observeEnabledManifests().collectAsStateWithLifecycle(emptyList())

    var windowDays by remember { mutableIntStateOf(14) }
    var syncing by remember { mutableStateOf(false) }
    var syncMsg by remember { mutableStateOf<String?>(null) }
    var showWeightDialog by remember { mutableStateOf(false) }
    var activeEncounter by remember { mutableStateOf<PluginEncounterSpec?>(null) }
    var encounterOutcome by remember { mutableStateOf<String?>(null) }

    val todayKey = LocalDate.now().toString()
    val latest = healthList.firstOrNull()
    val todayRow = healthList.firstOrNull { it.dateKey == todayKey } ?: latest
    val todayFocusMin = remember(focusSessions, todayKey) {
        focusSessions.filter { it.dateKey == todayKey && it.mode == "focus" }.sumOf { it.durationSec } / 60
    }
    val habitRate = remember(habitsWithStats) {
        if (habitsWithStats.isEmpty()) null else {
            val done = habitsWithStats.count {
                it.second.todayStatus == DayStatus.COMPLETED || it.second.todayStatus == DayStatus.MINIMUM_VIABLE
            }
            done.toDouble() / habitsWithStats.size
        }
    }
    val baselineHr = remember(healthList) {
        healthList.take(14).mapNotNull { it.restingHeartRate?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
    }

    val scores = remember(todayRow, baselineHr, todayFocusMin, habitRate, settings) {
        ScoreCalculator.calculate(
            DailyScoreInput(
                sleepScore = todayRow?.sleepScore?.toDouble(),
                restingHrBpm = todayRow?.restingHeartRate?.toDouble(),
                baselineRestingHrBpm = baselineHr,
                stressAvg = todayRow?.stressAvg,
                steps = todayRow?.steps,
                stepsGoal = settings.goalSteps,
                focusMinutes = todayFocusMin,
                focusGoalMinutes = settings.goalFocusMin,
                habitCompletionRate = habitRate,
                moodRating = todayRow?.moodRating
            )
        )
    }

    val microInsights = remember(healthList, weights, focusSessions) {
        val wMap = weights.associateBy { it.dateKey }
        val fMap = focusSessions.filter { it.mode == "focus" }
            .groupBy { it.dateKey }
            .mapValues { (_, l) -> l.sumOf { it.durationSec } / 60 }
        val bio = healthList.take(30).mapNotNull { h ->
            runCatching { LocalDate.parse(h.dateKey) }.getOrNull()?.let { d ->
                DailyBiometrics(
                    date = d,
                    weightKg = wMap[h.dateKey]?.weightKg?.toDouble(),
                    restingHrBpm = h.restingHeartRate?.toDouble(),
                    bedtimeMinuteOfDay = h.bedtimeMinuteOfDay,
                    sleepScore = h.sleepScore?.toDouble(),
                    focusMinutes = fMap[h.dateKey] ?: 0
                )
            }
        }
        MicroProgressEngine.detectTrends(bio, LocalDate.now())
    }

    val pluginCards = remember(enabledPlugins) { enabledPlugins.flatMap { it.statusCards } }
    val pluginEncounters = remember(enabledPlugins) { enabledPlugins.flatMap { it.encounters } }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + sync button
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = sem.titlePrefix + "状态",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = latest?.let { "数据更新至 ${it.dateKey} (${it.source})" } ?: "暂无数据",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = {
                        if (syncing) return@FilledTonalButton
                        syncing = true
                        syncMsg = null
                        scope.launch {
                            syncMsg = when (val res = container.healthRepository.syncFromXiaomi(14)) {
                                is AppResult.Success -> "已同步 ${res.data} 天小米数据"
                                is AppResult.Failure -> res.error.userMessage
                            }
                            syncing = false
                        }
                    },
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(if (syncing) "同步中…" else "同步", fontSize = 13.sp)
                }
            }
            syncMsg?.let { msg ->
                Spacer(Modifier.height(6.dp))
                Text(msg, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Core Rhythm Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("今日就绪度", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "${scores.readiness}",
                                fontSize = 36.sp,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    scores.readiness >= 80 -> sem.positive
                                    scores.readiness >= 60 -> MaterialTheme.colorScheme.onSurface
                                    else -> sem.warning
                                }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            RhythmMiniRing("健康", scores.health, sem.positive)
                            RhythmMiniRing("效率", scores.efficiency, MaterialTheme.colorScheme.primary)
                            RhythmMiniRing("心智", scores.mind, sem.warning)
                        }
                    }
                    Text(
                        scores.headline,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 19.sp
                    )
                }
            }
        }

        // Optional Plugin Status Cards (ONLY rendered when user explicitly installs a plugin)
        if (pluginCards.isNotEmpty()) {
            items(pluginCards, key = { it.id }) { card ->
                val subtitle = PluginEngine.renderTemplate(
                    template = card.subtitleTemplate,
                    steps = todayRow?.steps ?: 0,
                    sleepMin = todayRow?.sleepTotalMinutes ?: 0,
                    focusMin = todayFocusMin,
                    readiness = scores.readiness,
                    habitRatePercent = ((habitRate ?: 0.0) * 100).toInt()
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(card.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Opt-in Encounter trigger (ONLY visible when an encounter plugin is installed; NEVER auto-popped)
        if (pluginEncounters.isNotEmpty()) {
            item {
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth().clickable {
                        activeEncounter = pluginEncounters.random()
                        encounterOutcome = null
                    },
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("插件扩展 · 今日奇遇", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("主动点开触发，绝不打断心流", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("开启 ›", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // 4 Biometric KPI Tiles
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricTile(
                    label = "步数",
                    value = "${todayRow?.steps ?: 0}",
                    sub = "目标 ${settings.goalSteps}",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "睡眠",
                    value = todayRow?.sleepTotalMinutes?.takeIf { it > 0 }?.let { "${"%.1f".format(it / 60.0)}h" } ?: "--",
                    sub = todayRow?.sleepScore?.let { "评分 $it" } ?: "待同步",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricTile(
                    label = "静息心率",
                    value = todayRow?.restingHeartRate?.let { "$it bpm" } ?: "--",
                    sub = todayRow?.stressAvg?.let { "压力 $it" } ?: "心肺基准",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "体重 / 专注",
                    value = weights.firstOrNull()?.let { "${"%.1f".format(it.weightKg)}kg" } ?: "--",
                    sub = "今日专注 ${todayFocusMin}m",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Quick 2-second Capture Bar (Water / Weight / Mood)
        item {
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
                        Text(
                            "喝水 ${todayRow?.waterMl ?: 0} / ${settings.goalWaterMl} ml",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { scope.launch { container.healthRepository.addWater(todayKey, 250) } }) {
                                Text("+250ml", fontSize = 12.sp)
                            }
                            TextButton(onClick = { showWeightDialog = true }) {
                                Text("记体重", fontSize = 12.sp)
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("今日心情", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val moods = listOf(1 to "疲惫", 2 to "偏低", 3 to "平稳", 4 to "不错", 5 to "充沛")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            moods.forEach { (lvl, txt) ->
                                val selected = todayRow?.moodRating == lvl
                                FilterChip(
                                    selected = selected,
                                    onClick = { scope.launch { container.healthRepository.setMood(todayKey, lvl) } },
                                    label = { Text(txt, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Micro-Progress & Correlations
        if (microInsights.isNotEmpty()) {
            item {
                Text("微进步与跨维度规律", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            items(microInsights) { insight ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier
                                .padding(top = 5.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (insight.isPositive) sem.positive else sem.warning)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(insight.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(2.dp))
                            Text(insight.detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // Trend Charts with 7 / 30 / 90 day toggle
        item {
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
                        Text("趋势曲线（步数 & 睡眠）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(7, 30, 90).forEach { d ->
                                FilterChip(
                                    selected = windowDays == d,
                                    onClick = { windowDays = d },
                                    label = { Text("${d}天", fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                    val sliced = healthList.take(windowDays).reversed()
                    val stepSeries = sliced.map { it.steps.toFloat() }
                    val sleepSeries = sliced.map { it.sleepTotalMinutes / 60f }
                    Text("步数趋势", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MiniBarChart(values = stepSeries.takeLast(14), barColor = MaterialTheme.colorScheme.primary)
                    Text("睡眠时长（小时）", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SmoothAreaChart(values = sleepSeries, lineColor = sem.positive)
                }
            }
        }

        // Quick entry to Habits
        item {
            OutlinedButton(
                onClick = onOpenHabits,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("查看习惯强度与 16 周热力图（活跃 ${habitsWithStats.size} 项）")
            }
        }
    }

    if (showWeightDialog) {
        var input by remember { mutableStateOf(weights.firstOrNull()?.weightKg?.toString().orEmpty()) }
        AlertDialog(
            onDismissRequest = { showWeightDialog = false },
            title = { Text("记录今日体重 (kg)") },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    placeholder = { Text("例如 62.5") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val v = input.toFloatOrNull()
                    if (v != null && v in 20f..250f) {
                        scope.launch { container.healthRepository.logManualWeight(todayKey, v) }
                        showWeightDialog = false
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showWeightDialog = false }) { Text("取消") } }
        )
    }

    activeEncounter?.let { enc ->
        AlertDialog(
            onDismissRequest = { activeEncounter = null },
            title = { Text(enc.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(encounterOutcome ?: enc.prompt, fontSize = 14.sp)
                    if (encounterOutcome == null) {
                        enc.options.forEach { opt ->
                            FilledTonalButton(
                                onClick = { encounterOutcome = opt.outcomeText },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(opt.label) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { activeEncounter = null }) {
                    Text(if (encounterOutcome == null) "稍后" else "收下")
                }
            }
        )
    }
}

@Composable
private fun RhythmMiniRing(label: String, score: Int, color: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
            ProgressRing(progress = score / 100f, color = color, modifier = Modifier.fillMaxSize(), strokeWidth = 7f)
            Text("$score", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MetricTile(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
