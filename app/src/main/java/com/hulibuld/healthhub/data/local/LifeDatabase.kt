package com.hulibuld.healthhub.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        DailyHealthEntity::class,
        WorkoutEntity::class,
        BodyMetricEntity::class,
        HabitEntity::class,
        HabitLogEntity::class,
        TaskEntity::class,
        FocusSessionEntity::class,
        ChatMessageEntity::class,
        ChatSummaryEntity::class,
        InstalledPluginEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class LifeDatabase : RoomDatabase() {
    abstract fun healthDao(): HealthDao
    abstract fun habitDao(): HabitDao
    abstract fun taskFocusDao(): TaskFocusDao
    abstract fun chatDao(): ChatDao
    abstract fun pluginDao(): PluginDao

    companion object {
        const val DB_NAME = "life_v2.db"

        fun create(context: Context): LifeDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                LifeDatabase::class.java,
                DB_NAME
            )
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
