package com.hulibuld.healthhub.di

import android.content.Context
import com.hulibuld.healthhub.core.security.SecureVault
import com.hulibuld.healthhub.data.local.LifeDatabase
import com.hulibuld.healthhub.data.local.SettingsDataStore
import com.hulibuld.healthhub.data.remote.health.LocalAssetSnapshotSource
import com.hulibuld.healthhub.data.remote.health.XiaomiCloudDataSource
import com.hulibuld.healthhub.data.remote.llm.ContextCompactor
import com.hulibuld.healthhub.data.remote.llm.LlmClient
import com.hulibuld.healthhub.data.repository.ChatRepository
import com.hulibuld.healthhub.data.repository.FocusRepository
import com.hulibuld.healthhub.data.repository.HabitRepository
import com.hulibuld.healthhub.data.repository.HealthRepository
import com.hulibuld.healthhub.data.repository.PluginRepository
import com.hulibuld.healthhub.data.repository.TaskRepository
import com.hulibuld.healthhub.domain.tools.CoachTools
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    val secureVault: SecureVault by lazy { SecureVault(appContext) }
    val settingsDataStore: SettingsDataStore by lazy { SettingsDataStore(appContext) }
    val database: LifeDatabase by lazy { LifeDatabase.create(appContext) }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val llmClient: LlmClient by lazy { LlmClient(okHttpClient, json) }
    val contextCompactor: ContextCompactor by lazy { ContextCompactor(database.chatDao(), llmClient) }

    private val xiaomiSource by lazy { XiaomiCloudDataSource(secureVault) }
    private val assetSource by lazy { LocalAssetSnapshotSource(appContext) }

    val healthRepository: HealthRepository by lazy {
        HealthRepository(database.healthDao(), database.taskFocusDao(), database.habitDao(), xiaomiSource, assetSource)
    }
    val habitRepository: HabitRepository by lazy { HabitRepository(database.habitDao()) }
    val taskRepository: TaskRepository by lazy { TaskRepository(appContext, database.taskFocusDao()) }
    val focusRepository: FocusRepository by lazy { FocusRepository(database.taskFocusDao()) }
    val chatRepository: ChatRepository by lazy { ChatRepository(database.chatDao()) }
    val pluginRepository: PluginRepository by lazy {
        PluginRepository(database.pluginDao(), habitRepository, taskRepository, json)
    }

    val coachTools: CoachTools by lazy {
        CoachTools(healthRepository, habitRepository, taskRepository, focusRepository, json)
    }
}
