package com.hulibuld.healthhub.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "daily_health")
data class DailyHealthEntity(
    @PrimaryKey val dateKey: String, // yyyy-MM-dd
    val steps: Int = 0,
    val distanceMeters: Int = 0,
    val activeCalories: Int = 0,
    val activeMinutes: Int = 0,
    val restingHeartRate: Int? = null,
    val avgHeartRate: Int? = null,
    val minHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    val spo2Avg: Float? = null,
    val stressAvg: Int? = null,
    val sleepTotalMinutes: Int = 0,
    val sleepDeepMinutes: Int = 0,
    val sleepLightMinutes: Int = 0,
    val sleepRemMinutes: Int = 0,
    val sleepScore: Int? = null,
    val bedtimeMinuteOfDay: Int? = null, // 0..1439
    val waterMl: Int = 0,
    val moodRating: Int? = null, // 1..5
    val source: String = "snapshot",
    val syncedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "workouts",
    indices = [Index(value = ["startTimeEpochMs"])]
)
data class WorkoutEntity(
    @PrimaryKey val id: String,
    val dateKey: String,
    val sportType: String,
    val startTimeEpochMs: Long,
    val durationSeconds: Int,
    val distanceMeters: Int = 0,
    val calories: Int = 0,
    val avgHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    val source: String = "xiaomi_cloud"
)

@Entity(
    tableName = "body_metrics",
    indices = [Index(value = ["dateKey"])]
)
data class BodyMetricEntity(
    @PrimaryKey val dateKey: String, // yyyy-MM-dd, manual overrides sync for same day
    val measuredAtEpochMs: Long,
    val weightKg: Float,
    val bmi: Float? = null,
    val isManual: Boolean = false,
    val source: String = "xiaomi_cloud"
)

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String = "BUILD", // BUILD | QUIT | MEASURE
    val scheduleType: String = "DAILY", // DAILY | WEEKLY_N | WEEKDAYS | INTERVAL_N
    val scheduleParam: String = "", // e.g. "3" or "1,3,5"
    val targetVal: Double = 1.0,
    val minTargetVal: Double? = null,
    val unit: String = "次",
    val colorHex: String = "#1C1C1E",
    val startDateKey: String,
    val vacationUntilKey: String? = null,
    val isArchived: Boolean = false,
    val sortOrder: Int = 0,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "habit_logs",
    primaryKeys = ["habitId", "dateKey"],
    foreignKeys = [
        ForeignKey(
            entity = HabitEntity::class,
            parentColumns = ["id"],
            childColumns = ["habitId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["dateKey"])]
)
data class HabitLogEntity(
    val habitId: String,
    val dateKey: String,
    val value: Double = 0.0,
    val skipped: Boolean = false,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "tasks",
    indices = [Index(value = ["isCompleted", "dueDateKey"])]
)
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val dueDateKey: String,
    val reminderTime: String? = null, // HH:mm
    val alarmId: Int = 0,
    val isCompleted: Boolean = false,
    val completedAtEpochMs: Long? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "focus_sessions",
    indices = [Index(value = ["dateKey", "startedAtEpochMs"])]
)
data class FocusSessionEntity(
    @PrimaryKey val id: String,
    val dateKey: String,
    val taskId: String? = null,
    val mode: String = "focus", // focus | short_break | long_break
    val startedAtEpochMs: Long,
    val durationSec: Int,
    val quality: Int? = null, // 1=分心 2=一般 3=心流
    val isCompleted: Boolean = true
)

@Entity(
    tableName = "chat_messages",
    indices = [Index(value = ["sessionId", "createdAtEpochMs"])]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String, // user | assistant | tool
    val content: String,
    val reasoningContent: String? = null,
    val toolMetaJson: String? = null,
    val proposalJson: String? = null,
    val proposalStatus: String? = null, // pending | accepted | rejected
    val modelName: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_summaries")
data class ChatSummaryEntity(
    @PrimaryKey val sessionId: String,
    val rollingSummary: String,
    val compactedUpToEpochMs: Long = 0L,
    val compactedCount: Int = 0,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "installed_plugins")
data class InstalledPluginEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: String,
    val author: String = "",
    val description: String = "",
    val manifestJson: String,
    val sourceUrl: String = "",
    val isEnabled: Boolean = true,
    val installedAtEpochMs: Long = System.currentTimeMillis()
)
