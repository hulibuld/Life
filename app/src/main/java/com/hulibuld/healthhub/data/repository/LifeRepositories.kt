package com.hulibuld.healthhub.data.repository

import android.content.Context
import com.hulibuld.healthhub.core.result.AppResult
import com.hulibuld.healthhub.data.local.BodyMetricEntity
import com.hulibuld.healthhub.data.local.ChatDao
import com.hulibuld.healthhub.data.local.ChatMessageEntity
import com.hulibuld.healthhub.data.local.ChatSummaryEntity
import com.hulibuld.healthhub.data.local.DailyHealthEntity
import com.hulibuld.healthhub.data.local.FocusSessionEntity
import com.hulibuld.healthhub.data.local.HabitDao
import com.hulibuld.healthhub.data.local.HabitEntity
import com.hulibuld.healthhub.data.local.HabitLogEntity
import com.hulibuld.healthhub.data.local.HealthDao
import com.hulibuld.healthhub.data.local.InstalledPluginEntity
import com.hulibuld.healthhub.data.local.PluginDao
import com.hulibuld.healthhub.data.local.TaskEntity
import com.hulibuld.healthhub.data.local.TaskFocusDao
import com.hulibuld.healthhub.data.local.WorkoutEntity
import com.hulibuld.healthhub.data.remote.health.HealthSyncSnapshot
import com.hulibuld.healthhub.data.remote.health.LocalAssetSnapshotSource
import com.hulibuld.healthhub.data.remote.health.XiaomiCloudDataSource
import com.hulibuld.healthhub.domain.engine.DailyBiometrics
import com.hulibuld.healthhub.domain.engine.DayStatus
import com.hulibuld.healthhub.domain.engine.HabitDefinition
import com.hulibuld.healthhub.domain.engine.HabitEngine
import com.hulibuld.healthhub.domain.engine.HabitLogEntry
import com.hulibuld.healthhub.domain.engine.HabitSchedule
import com.hulibuld.healthhub.domain.engine.HabitStats
import com.hulibuld.healthhub.domain.engine.HabitType
import com.hulibuld.healthhub.domain.plugin.PluginEngine
import com.hulibuld.healthhub.domain.plugin.PluginManifest
import com.hulibuld.healthhub.system.Reminders
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.util.UUID

class HealthRepository(
    private val healthDao: HealthDao,
    private val taskFocusDao: TaskFocusDao,
    private val habitDao: HabitDao,
    private val xiaomiSource: XiaomiCloudDataSource,
    private val assetSource: LocalAssetSnapshotSource
) {
    fun observeRecentHealth(days: Int = 90): Flow<List<DailyHealthEntity>> = healthDao.observeRecentHealth(days)
    fun observeRecentWorkouts(limit: Int = 30): Flow<List<WorkoutEntity>> = healthDao.observeRecentWorkouts(limit)
    fun observeBodyMetrics(limit: Int = 90): Flow<List<BodyMetricEntity>> = healthDao.observeBodyMetrics(limit)

    suspend fun getRecentHealth(days: Int): List<DailyHealthEntity> = healthDao.getRecentHealth(days)
    suspend fun getRecentWeights(limit: Int): List<BodyMetricEntity> = healthDao.getBodyMetrics(limit)

    suspend fun ensureSeeded() {
        if (healthDao.countDailyHealth() == 0) {
            val res = assetSource.sync(90)
            if (res is AppResult.Success) {
                mergeSnapshot(res.data)
            }
        }
    }

    suspend fun syncFromXiaomi(days: Int = 14): AppResult<Int> {
        return when (val res = xiaomiSource.sync(days)) {
            is AppResult.Success -> {
                mergeSnapshot(res.data)
                AppResult.Success(res.data.daily.size)
            }
            is AppResult.Failure -> res
        }
    }

    private suspend fun mergeSnapshot(snap: HealthSyncSnapshot) {
        val mergedDaily = snap.daily.map { incoming ->
            val existing = healthDao.getDailyHealth(incoming.dateKey)
            if (existing != null) {
                incoming.copy(
                    waterMl = existing.waterMl,
                    moodRating = existing.moodRating
                )
            } else incoming
        }
        if (mergedDaily.isNotEmpty()) healthDao.upsertDailyHealthList(mergedDaily)
        if (snap.workouts.isNotEmpty()) healthDao.upsertWorkouts(snap.workouts)
        for (bm in snap.bodyMetrics) {
            val existing = healthDao.getBodyMetric(bm.dateKey)
            if (existing == null || !existing.isManual) {
                healthDao.upsertBodyMetric(bm)
            }
        }
    }

    suspend fun addWater(dateKey: String, deltaMl: Int) {
        val existing = healthDao.getDailyHealth(dateKey) ?: DailyHealthEntity(dateKey = dateKey, source = "local")
        healthDao.upsertDailyHealth(existing.copy(waterMl = (existing.waterMl + deltaMl).coerceIn(0, 10000)))
    }

    suspend fun setMood(dateKey: String, mood: Int) {
        val existing = healthDao.getDailyHealth(dateKey) ?: DailyHealthEntity(dateKey = dateKey, source = "local")
        healthDao.upsertDailyHealth(existing.copy(moodRating = mood.coerceIn(1, 5)))
    }

    suspend fun logManualWeight(dateKey: String, weightKg: Float) {
        healthDao.upsertBodyMetric(
            BodyMetricEntity(
                dateKey = dateKey,
                measuredAtEpochMs = System.currentTimeMillis(),
                weightKg = weightKg,
                isManual = true,
                source = "manual"
            )
        )
    }

    suspend fun buildBiometricsHistory(days: Int = 30): List<DailyBiometrics> {
        val health = healthDao.getRecentHealth(days)
        val weights = healthDao.getBodyMetrics(days).associateBy { it.dateKey }
        val since = LocalDate.now().minusDays(days.toLong()).toString()
        val focusByDate = taskFocusDao.getFocusSessionsSince(since)
            .filter { it.mode == "focus" }
            .groupBy { it.dateKey }
            .mapValues { (_, list) -> list.sumOf { it.durationSec } / 60 }

        val habits = habitDao.getActiveHabits()
        val logsByDate = habitDao.getLogsSince(since).groupBy { it.dateKey }

        return health.mapNotNull { h ->
            val date = runCatching { LocalDate.parse(h.dateKey) }.getOrNull() ?: return@mapNotNull null
            val dayLogs = logsByDate[h.dateKey].orEmpty()
            val habitRate = if (habits.isEmpty()) null else {
                val met = dayLogs.count { it.value > 0.0 }
                (met.toDouble() / habits.size).coerceIn(0.0, 1.0)
            }
            DailyBiometrics(
                date = date,
                weightKg = weights[h.dateKey]?.weightKg?.toDouble(),
                restingHrBpm = h.restingHeartRate?.toDouble(),
                bedtimeMinuteOfDay = h.bedtimeMinuteOfDay,
                sleepScore = h.sleepScore?.toDouble(),
                focusMinutes = focusByDate[h.dateKey] ?: 0,
                habitCompletionRate = habitRate
            )
        }
    }
}

class HabitRepository(
    private val habitDao: HabitDao
) {
    fun observeHabitsWithStats(): Flow<List<Pair<HabitEntity, HabitStats>>> {
        val since = LocalDate.now().minusWeeks(17).toString()
        return combine(
            habitDao.observeActiveHabits(),
            habitDao.observeLogsSince(since)
        ) { habits, logs ->
            val byHabit = logs.groupBy { it.habitId }
            val today = LocalDate.now()
            habits.map { h ->
                val def = h.toDefinition()
                val entries = byHabit[h.id].orEmpty().mapNotNull { l ->
                    runCatching { LocalDate.parse(l.dateKey) }.getOrNull()?.let { d ->
                        HabitLogEntry(d, l.value, l.skipped)
                    }
                }
                h to HabitEngine.evaluate(def, entries, today)
            }
        }
    }

    suspend fun getHabitsWithStats(): List<Pair<HabitEntity, HabitStats>> {
        val since = LocalDate.now().minusWeeks(17).toString()
        val habits = habitDao.getActiveHabits()
        val byHabit = habitDao.getLogsSince(since).groupBy { it.habitId }
        val today = LocalDate.now()
        return habits.map { h ->
            val entries = byHabit[h.id].orEmpty().mapNotNull { l ->
                runCatching { LocalDate.parse(l.dateKey) }.getOrNull()?.let { d ->
                    HabitLogEntry(d, l.value, l.skipped)
                }
            }
            h to HabitEngine.evaluate(h.toDefinition(), entries, today)
        }
    }

    suspend fun createHabit(habit: HabitEntity) = habitDao.upsertHabit(habit)
    suspend fun deleteHabit(habitId: String) = habitDao.deleteHabit(habitId)
    suspend fun setVacation(habitId: String, days: Int) {
        val until = if (days <= 0) null else LocalDate.now().plusDays(days.toLong()).toString()
        habitDao.setVacation(habitId, until)
    }

    suspend fun toggleOrIncrement(habit: HabitEntity, dateKey: String = LocalDate.now().toString(), useMinFloor: Boolean = false) {
        val existing = habitDao.getLog(habit.id, dateKey)
        val newVal = when (habit.type.uppercase()) {
            "MEASURE" -> {
                if (useMinFloor && habit.minTargetVal != null) habit.minTargetVal
                else {
                    val cur = existing?.value ?: 0.0
                    val step = (habit.targetVal / 4.0).coerceAtLeast(1.0)
                    if (cur >= habit.targetVal) 0.0 else (cur + step).coerceAtMost(habit.targetVal)
                }
            }
            "QUIT" -> {
                // null -> 0.0 (clean); 0.0 -> 1.0 (relapse); 1.0 -> remove
                when {
                    existing == null -> 0.0
                    existing.value <= 0.0 -> 1.0
                    else -> {
                        habitDao.deleteLog(habit.id, dateKey)
                        return
                    }
                }
            }
            else -> {
                if (existing != null && existing.value >= habit.targetVal) {
                    habitDao.deleteLog(habit.id, dateKey)
                    return
                } else habit.targetVal
            }
        }
        habitDao.upsertLog(HabitLogEntity(habitId = habit.id, dateKey = dateKey, value = newVal))
    }

    private fun HabitEntity.toDefinition(): HabitDefinition = HabitDefinition(
        id = id,
        type = runCatching { HabitType.valueOf(type.uppercase()) }.getOrDefault(HabitType.BUILD),
        schedule = HabitSchedule.parse(scheduleType, scheduleParam),
        targetVal = targetVal,
        minTargetVal = minTargetVal,
        startDate = runCatching { LocalDate.parse(startDateKey) }.getOrDefault(LocalDate.now()),
        vacationUntil = vacationUntilKey?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    )
}

class TaskRepository(
    private val context: Context,
    private val taskFocusDao: TaskFocusDao
) {
    fun observeAllTasks(): Flow<List<TaskEntity>> = taskFocusDao.observeAllTasks()
    suspend fun getOpenTasks(): List<TaskEntity> = taskFocusDao.getOpenTasks()

    suspend fun addTask(title: String, reminderTime: String? = null) {
        val clean = title.trim()
        if (clean.isBlank()) return
        val alarmId = if (!reminderTime.isNullOrBlank()) (System.currentTimeMillis() % 100000).toInt() + 100 else 0
        val task = TaskEntity(
            id = UUID.randomUUID().toString(),
            title = clean,
            dueDateKey = LocalDate.now().toString(),
            reminderTime = reminderTime?.takeIf { it.isNotBlank() },
            alarmId = alarmId
        )
        taskFocusDao.upsertTask(task)
        if (alarmId != 0 && !reminderTime.isNullOrBlank()) {
            Reminders.schedule(context, alarmId, reminderTime, clean)
        }
    }

    suspend fun toggleTask(task: TaskEntity) {
        val nowDone = !task.isCompleted
        taskFocusDao.upsertTask(
            task.copy(
                isCompleted = nowDone,
                completedAtEpochMs = if (nowDone) System.currentTimeMillis() else null
            )
        )
        if (nowDone && task.alarmId != 0) {
            Reminders.cancel(context, task.alarmId)
        }
    }

    suspend fun deleteTask(task: TaskEntity) {
        if (task.alarmId != 0) Reminders.cancel(context, task.alarmId)
        taskFocusDao.deleteTask(task.id)
    }
}

class FocusRepository(
    private val taskFocusDao: TaskFocusDao
) {
    fun observeSessions(): Flow<List<FocusSessionEntity>> = taskFocusDao.observeFocusSessions()

    suspend fun getTodayFocusMinutes(): Int {
        val today = LocalDate.now().toString()
        return taskFocusDao.getFocusSessionsSince(today)
            .filter { it.dateKey == today && it.mode == "focus" }
            .sumOf { it.durationSec } / 60
    }

    suspend fun getFocusMinutesLastDays(days: Int): Int {
        val since = LocalDate.now().minusDays((days - 1).toLong()).toString()
        return taskFocusDao.getFocusSessionsSince(since)
            .filter { it.mode == "focus" }
            .sumOf { it.durationSec } / 60
    }
}

class ChatRepository(
    private val chatDao: ChatDao
) {
    companion object {
        const val DEFAULT_SESSION = "main"
    }

    fun observeMessages(sessionId: String = DEFAULT_SESSION): Flow<List<ChatMessageEntity>> =
        chatDao.observeMessages(sessionId)

    fun observeSummary(sessionId: String = DEFAULT_SESSION): Flow<ChatSummaryEntity?> =
        chatDao.observeSummary(sessionId)

    suspend fun saveMessage(msg: ChatMessageEntity) = chatDao.upsertMessage(msg)
    suspend fun updateProposalStatus(messageId: String, status: String) =
        chatDao.updateProposalStatus(messageId, status)

    suspend fun clearSession(sessionId: String = DEFAULT_SESSION) {
        chatDao.clearSession(sessionId)
        chatDao.clearSummary(sessionId)
    }
}

class PluginRepository(
    private val pluginDao: PluginDao,
    private val habitRepo: HabitRepository,
    private val taskRepo: TaskRepository,
    private val json: Json
) {
    fun observeAll(): Flow<List<InstalledPluginEntity>> = pluginDao.observeAllPlugins()

    fun observeEnabledManifests(): Flow<List<PluginManifest>> =
        pluginDao.observeEnabledPlugins().map { list ->
            list.mapNotNull { PluginEngine.parseManifest(json, it.manifestJson).getOrNull() }
        }

    suspend fun installManifest(manifest: PluginManifest, sourceUrl: String = "built-in") {
        val raw = json.encodeToString(manifest)
        pluginDao.upsertPlugin(
            InstalledPluginEntity(
                id = manifest.id,
                name = manifest.name,
                version = manifest.version,
                author = manifest.author,
                description = manifest.description,
                manifestJson = raw,
                sourceUrl = sourceUrl,
                isEnabled = true
            )
        )
    }

    suspend fun installRawJson(rawJson: String, sourceUrl: String = "manual"): Result<PluginManifest> =
        PluginEngine.parseManifest(json, rawJson).onSuccess { manifest ->
            installManifest(manifest, sourceUrl)
        }

    suspend fun setEnabled(pluginId: String, enabled: Boolean) = pluginDao.setEnabled(pluginId, enabled)
    suspend fun uninstall(pluginId: String) = pluginDao.deletePlugin(pluginId)

    suspend fun applyTemplate(manifest: PluginManifest): Int {
        var added = 0
        val today = LocalDate.now().toString()
        for (tpl in manifest.templates) {
            for (h in tpl.habits) {
                habitRepo.createHabit(
                    HabitEntity(
                        id = UUID.randomUUID().toString(),
                        name = h.name,
                        type = h.type,
                        targetVal = h.targetVal,
                        minTargetVal = h.minTargetVal,
                        unit = h.unit,
                        startDateKey = today
                    )
                )
                added++
            }
            for (t in tpl.tasks) {
                taskRepo.addTask(t)
                added++
            }
        }
        return added
    }

    suspend fun exportBackupSummary(healthRepo: HealthRepository): String {
        val healthCount = healthRepo.getRecentHealth(365).size
        val habitsCount = habitRepo.getHabitsWithStats().size
        val tasksCount = taskRepo.getOpenTasks().size
        return buildJsonObject {
            put("app", "Life v2.0")
            put("exported_at", System.currentTimeMillis())
            put("health_days", healthCount)
            put("active_habits", habitsCount)
            put("open_tasks", tasksCount)
        }.toString()
    }
}
