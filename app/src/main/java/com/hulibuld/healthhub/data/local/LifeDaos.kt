package com.hulibuld.healthhub.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface HealthDao {
    @Query("SELECT * FROM daily_health WHERE dateKey = :dateKey LIMIT 1")
    fun observeDailyHealth(dateKey: String): Flow<DailyHealthEntity?>

    @Query("SELECT * FROM daily_health WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getDailyHealth(dateKey: String): DailyHealthEntity?

    @Query("SELECT * FROM daily_health ORDER BY dateKey DESC LIMIT :days")
    fun observeRecentHealth(days: Int = 90): Flow<List<DailyHealthEntity>>

    @Query("SELECT * FROM daily_health ORDER BY dateKey DESC LIMIT :days")
    suspend fun getRecentHealth(days: Int = 90): List<DailyHealthEntity>

    @Query("SELECT COUNT(*) FROM daily_health")
    suspend fun countDailyHealth(): Int

    @Upsert
    suspend fun upsertDailyHealth(entry: DailyHealthEntity)

    @Upsert
    suspend fun upsertDailyHealthList(entries: List<DailyHealthEntity>)

    @Query("SELECT * FROM workouts ORDER BY startTimeEpochMs DESC LIMIT :limit")
    fun observeRecentWorkouts(limit: Int = 50): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workouts ORDER BY startTimeEpochMs DESC LIMIT :limit")
    suspend fun getRecentWorkouts(limit: Int = 50): List<WorkoutEntity>

    @Upsert
    suspend fun upsertWorkouts(workouts: List<WorkoutEntity>)

    @Query("SELECT * FROM body_metrics ORDER BY dateKey DESC LIMIT :limit")
    fun observeBodyMetrics(limit: Int = 90): Flow<List<BodyMetricEntity>>

    @Query("SELECT * FROM body_metrics ORDER BY dateKey DESC LIMIT :limit")
    suspend fun getBodyMetrics(limit: Int = 90): List<BodyMetricEntity>

    @Query("SELECT * FROM body_metrics WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getBodyMetric(dateKey: String): BodyMetricEntity?

    @Upsert
    suspend fun upsertBodyMetric(metric: BodyMetricEntity)
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits WHERE isArchived = 0 ORDER BY sortOrder ASC, createdAtEpochMs ASC")
    fun observeActiveHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits WHERE isArchived = 0 ORDER BY sortOrder ASC, createdAtEpochMs ASC")
    suspend fun getActiveHabits(): List<HabitEntity>

    @Query("SELECT * FROM habits WHERE isArchived = 1 ORDER BY createdAtEpochMs DESC")
    fun observeArchivedHabits(): Flow<List<HabitEntity>>

    @Upsert
    suspend fun upsertHabit(habit: HabitEntity)

    @Query("UPDATE habits SET isArchived = :archived WHERE id = :habitId")
    suspend fun setArchived(habitId: String, archived: Boolean)

    @Query("UPDATE habits SET vacationUntilKey = :untilKey WHERE id = :habitId")
    suspend fun setVacation(habitId: String, untilKey: String?)

    @Query("DELETE FROM habits WHERE id = :habitId")
    suspend fun deleteHabit(habitId: String)

    @Query("SELECT * FROM habit_logs WHERE dateKey >= :sinceDateKey ORDER BY dateKey ASC")
    fun observeLogsSince(sinceDateKey: String): Flow<List<HabitLogEntity>>

    @Query("SELECT * FROM habit_logs WHERE dateKey >= :sinceDateKey ORDER BY dateKey ASC")
    suspend fun getLogsSince(sinceDateKey: String): List<HabitLogEntity>

    @Query("SELECT * FROM habit_logs WHERE habitId = :habitId AND dateKey = :dateKey LIMIT 1")
    suspend fun getLog(habitId: String, dateKey: String): HabitLogEntity?

    @Upsert
    suspend fun upsertLog(log: HabitLogEntity)

    @Query("DELETE FROM habit_logs WHERE habitId = :habitId AND dateKey = :dateKey")
    suspend fun deleteLog(habitId: String, dateKey: String)
}

@Dao
interface TaskFocusDao {
    @Query("SELECT * FROM tasks ORDER BY isCompleted ASC, createdAtEpochMs DESC")
    fun observeAllTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE isCompleted = 0 ORDER BY createdAtEpochMs DESC")
    suspend fun getOpenTasks(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE isCompleted = 0 AND reminderTime IS NOT NULL")
    suspend fun getTasksWithReminders(): List<TaskEntity>

    @Upsert
    suspend fun upsertTask(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :taskId")
    suspend fun deleteTask(taskId: String)

    @Query("SELECT * FROM focus_sessions ORDER BY startedAtEpochMs DESC LIMIT :limit")
    fun observeFocusSessions(limit: Int = 200): Flow<List<FocusSessionEntity>>

    @Query("SELECT * FROM focus_sessions WHERE dateKey >= :sinceDateKey ORDER BY startedAtEpochMs DESC")
    suspend fun getFocusSessionsSince(sinceDateKey: String): List<FocusSessionEntity>

    @Upsert
    suspend fun upsertFocusSession(session: FocusSessionEntity)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY createdAtEpochMs ASC")
    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY createdAtEpochMs ASC")
    suspend fun getMessages(sessionId: String): List<ChatMessageEntity>

    @Upsert
    suspend fun upsertMessage(message: ChatMessageEntity)

    @Query("UPDATE chat_messages SET proposalStatus = :status WHERE id = :messageId")
    suspend fun updateProposalStatus(messageId: String, status: String)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun clearSession(sessionId: String)

    @Query("SELECT * FROM chat_summaries WHERE sessionId = :sessionId LIMIT 1")
    fun observeSummary(sessionId: String): Flow<ChatSummaryEntity?>

    @Query("SELECT * FROM chat_summaries WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getSummary(sessionId: String): ChatSummaryEntity?

    @Upsert
    suspend fun upsertSummary(summary: ChatSummaryEntity)

    @Query("DELETE FROM chat_summaries WHERE sessionId = :sessionId")
    suspend fun clearSummary(sessionId: String)
}

@Dao
interface PluginDao {
    @Query("SELECT * FROM installed_plugins ORDER BY installedAtEpochMs DESC")
    fun observeAllPlugins(): Flow<List<InstalledPluginEntity>>

    @Query("SELECT * FROM installed_plugins WHERE isEnabled = 1 ORDER BY installedAtEpochMs DESC")
    fun observeEnabledPlugins(): Flow<List<InstalledPluginEntity>>

    @Query("SELECT * FROM installed_plugins WHERE isEnabled = 1")
    suspend fun getEnabledPlugins(): List<InstalledPluginEntity>

    @Upsert
    suspend fun upsertPlugin(plugin: InstalledPluginEntity)

    @Query("UPDATE installed_plugins SET isEnabled = :enabled WHERE id = :pluginId")
    suspend fun setEnabled(pluginId: String, enabled: Boolean)

    @Query("DELETE FROM installed_plugins WHERE id = :pluginId")
    suspend fun deletePlugin(pluginId: String)
}
