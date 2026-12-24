package com.hulibuld.healthhub.ui

import android.app.Activity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.hulibuld.healthhub.core.ui.theme.LifeTheme
import com.hulibuld.healthhub.data.local.UserSettings
import com.hulibuld.healthhub.di.AppContainer
import com.hulibuld.healthhub.domain.plugin.PluginThemeSpec
import com.hulibuld.healthhub.ui.ai.CoachScreen
import com.hulibuld.healthhub.ui.ai.CoachViewModel
import com.hulibuld.healthhub.ui.settings.SettingsScreen
import com.hulibuld.healthhub.ui.status.StatusScreen
import com.hulibuld.healthhub.ui.todo.HabitsDetailScreen
import com.hulibuld.healthhub.ui.todo.StandByFocusScreen
import com.hulibuld.healthhub.ui.todo.TodoScreen

private data class BottomTab(val route: String, val label: String, val icon: ImageVector)

private val FOUR_TABS = listOf(
    BottomTab("status", "状态", Icons.Filled.Favorite),
    BottomTab("todo", "待办", Icons.Filled.Check),
    BottomTab("ai", "AI", Icons.Filled.Email),
    BottomTab("settings", "设置", Icons.Filled.Settings)
)

@Composable
fun LifeNavHost(
    container: AppContainer,
    activity: Activity
) {
    val navController = rememberNavController()
    val settings by container.settingsDataStore.settingsFlow.collectAsStateWithLifecycle(UserSettings())
    val enabledPlugins by container.pluginRepository.observeEnabledManifests().collectAsStateWithLifecycle(emptyList())
    var previewTheme by remember { mutableStateOf<PluginThemeSpec?>(null) }

    // Live theme preview overrides installed plugin theme; default mode stays clean monochrome
    val activePluginTheme = previewTheme ?: enabledPlugins.firstNotNullOfOrNull { it.theme }
    val coachVm: CoachViewModel = viewModel(factory = CoachViewModel.factory(container))

    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: "status"
    val showBottomBar = currentRoute in FOUR_TABS.map { it.route }

    LifeTheme(
        themeMode = settings.themeMode,
        fontStep = settings.fontStep,
        pluginTheme = activePluginTheme
    ) {
        Scaffold(
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar {
                        FOUR_TABS.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad)) {
                NavHost(navController = navController, startDestination = "status") {
                    composable("status") {
                        StatusScreen(
                            container = container,
                            onOpenHabits = { navController.navigate("habits") }
                        )
                    }
                    composable("todo") {
                        TodoScreen(
                            container = container,
                            onOpenHabits = { navController.navigate("habits") },
                            onOpenFocus = { navController.navigate("focus") }
                        )
                    }
                    composable("ai") {
                        CoachScreen(container = container, vm = coachVm)
                    }
                    composable("settings") {
                        SettingsScreen(
                            container = container,
                            previewTheme = previewTheme,
                            onPreviewThemeChange = { previewTheme = it }
                        )
                    }
                    composable("habits") {
                        HabitsDetailScreen(
                            container = container,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable("focus") {
                        StandByFocusScreen(
                            activity = activity,
                            onExit = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
