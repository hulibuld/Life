package com.hulibuld.healthhub.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.hulibuld.healthhub.core.security.LlmProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.lifeSettingsStore: DataStore<Preferences> by preferencesDataStore(name = "life_v2_settings")

data class UserSettings(
    val themeMode: String = "auto", // auto | light | dark
    val fontStep: Int = 2, // 0..4
    val userName: String = "你",
    val goalSteps: Int = 8000,
    val goalSleepMin: Int = 450, // 7.5h
    val goalWaterMl: Int = 2000,
    val goalFocusMin: Int = 90,
    val activeProvider: LlmProvider = LlmProvider.DEEPSEEK,
    val providerBaseUrls: Map<LlmProvider, String> = emptyMap(),
    val providerModels: Map<LlmProvider, String> = emptyMap(),
    val enableThinking: Boolean = true,
    val backgroundSyncEnabled: Boolean = false
) {
    fun baseUrlFor(provider: LlmProvider): String =
        providerBaseUrls[provider]?.takeIf { it.isNotBlank() } ?: provider.defaultBaseUrl

    fun modelFor(provider: LlmProvider): String =
        providerModels[provider]?.takeIf { it.isNotBlank() } ?: provider.defaultModel
}

class SettingsDataStore(context: Context) {
    private val store = context.applicationContext.lifeSettingsStore

    val settingsFlow: Flow<UserSettings> = store.data.map { p ->
        val provider = LlmProvider.fromId(p[KEY_PROVIDER])
        UserSettings(
            themeMode = p[KEY_THEME] ?: "auto",
            fontStep = (p[KEY_FONT_STEP] ?: 2).coerceIn(0, 4),
            userName = p[KEY_USER_NAME] ?: "你",
            goalSteps = p[KEY_GOAL_STEPS] ?: 8000,
            goalSleepMin = p[KEY_GOAL_SLEEP] ?: 450,
            goalWaterMl = p[KEY_GOAL_WATER] ?: 2000,
            goalFocusMin = p[KEY_GOAL_FOCUS] ?: 90,
            activeProvider = provider,
            providerBaseUrls = LlmProvider.entries.associateWith { p[stringPreferencesKey("base_${it.id}")].orEmpty() },
            providerModels = LlmProvider.entries.associateWith { p[stringPreferencesKey("model_${it.id}")].orEmpty() },
            enableThinking = p[KEY_ENABLE_THINKING] ?: true,
            backgroundSyncEnabled = p[KEY_BG_SYNC] ?: false
        )
    }

    suspend fun current(): UserSettings = settingsFlow.first()

    suspend fun setThemeMode(mode: String) {
        store.edit { it[KEY_THEME] = mode }
    }

    suspend fun setFontStep(step: Int) {
        store.edit { it[KEY_FONT_STEP] = step.coerceIn(0, 4) }
    }

    suspend fun setGoals(steps: Int, sleepMin: Int, waterMl: Int, focusMin: Int) {
        store.edit {
            it[KEY_GOAL_STEPS] = steps.coerceIn(1000, 50000)
            it[KEY_GOAL_SLEEP] = sleepMin.coerceIn(240, 720)
            it[KEY_GOAL_WATER] = waterMl.coerceIn(500, 6000)
            it[KEY_GOAL_FOCUS] = focusMin.coerceIn(15, 600)
        }
    }

    suspend fun setLlmConfig(provider: LlmProvider, baseUrl: String, model: String, enableThinking: Boolean) {
        store.edit {
            it[KEY_PROVIDER] = provider.id
            it[stringPreferencesKey("base_${provider.id}")] = baseUrl.trim()
            it[stringPreferencesKey("model_${provider.id}")] = model.trim()
            it[KEY_ENABLE_THINKING] = enableThinking
        }
    }

    suspend fun setBackgroundSyncEnabled(enabled: Boolean) {
        store.edit { it[KEY_BG_SYNC] = enabled }
    }

    private companion object {
        val KEY_THEME = stringPreferencesKey("theme_mode")
        val KEY_FONT_STEP = intPreferencesKey("font_step")
        val KEY_USER_NAME = stringPreferencesKey("user_name")
        val KEY_GOAL_STEPS = intPreferencesKey("goal_steps")
        val KEY_GOAL_SLEEP = intPreferencesKey("goal_sleep_min")
        val KEY_GOAL_WATER = intPreferencesKey("goal_water_ml")
        val KEY_GOAL_FOCUS = intPreferencesKey("goal_focus_min")
        val KEY_PROVIDER = stringPreferencesKey("active_provider")
        val KEY_ENABLE_THINKING = booleanPreferencesKey("enable_thinking")
        val KEY_BG_SYNC = booleanPreferencesKey("bg_sync_enabled")
    }
}
