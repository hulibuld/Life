package com.hulibuld.healthhub.ui.settings

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hulibuld.healthhub.core.result.AppResult
import com.hulibuld.healthhub.core.security.LlmProvider
import com.hulibuld.healthhub.core.ui.theme.LocalLifeColors
import com.hulibuld.healthhub.di.AppContainer
import com.hulibuld.healthhub.domain.plugin.PluginEngine
import com.hulibuld.healthhub.domain.plugin.PluginThemeSpec
import com.hulibuld.healthhub.system.HealthSyncWorker
import com.hulibuld.healthhub.system.MiLoginActivity
import com.hulibuld.healthhub.system.MiuiHelper
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    previewTheme: PluginThemeSpec?,
    onPreviewThemeChange: (PluginThemeSpec?) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sem = LocalLifeColors.current
    val settings by container.settingsDataStore.settingsFlow.collectAsStateWithLifecycle(
        com.hulibuld.healthhub.data.local.UserSettings()
    )
    val installedPlugins by container.pluginRepository.observeAll().collectAsStateWithLifecycle(emptyList())

    var miUid by remember { mutableStateOf(container.secureVault.getMiUid()) }
    var miPass by remember { mutableStateOf(container.secureVault.getMiPass()) }
    var selectedProvider by remember(settings.activeProvider) { mutableStateOf(settings.activeProvider) }
    var baseUrl by remember(selectedProvider, settings) { mutableStateOf(settings.baseUrlFor(selectedProvider)) }
    var modelName by remember(selectedProvider, settings) { mutableStateOf(settings.modelFor(selectedProvider)) }
    var apiKey by remember(selectedProvider) { mutableStateOf(container.secureVault.getLlmApiKey(selectedProvider)) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var showJsonImport by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("设置与插件工坊", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            statusBanner?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, fontSize = 12.sp, color = sem.positive)
            }
        }

        // 1. Xiaomi Cloud Sync + MIUI Whitelist
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("小米穿戴数据同步（Keystore 加密存储）", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    OutlinedTextField(value = miUid, onValueChange = { miUid = it }, label = { Text("userId") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = miPass,
                        onValueChange = { miPass = it },
                        label = { Text("passToken") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = {
                            ctx.startActivity(Intent(ctx, MiLoginActivity::class.java))
                        }) { Text("网页登录抓取", fontSize = 12.sp) }
                        Button(onClick = {
                            container.secureVault.setMiUid(miUid)
                            container.secureVault.setMiPass(miPass)
                            scope.launch {
                                statusBanner = when (val res = container.healthRepository.syncFromXiaomi(14)) {
                                    is AppResult.Success -> "小米同步成功：${res.data} 天"
                                    is AppResult.Failure -> res.error.userMessage
                                }
                            }
                        }) { Text("保存并同步", fontSize = 12.sp) }
                    }

                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("定时后台同步（每 3 小时）", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("关闭也不影响主功能，开启后建议放行 MIUI 省电", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = settings.backgroundSyncEnabled,
                            onCheckedChange = { enabled ->
                                scope.launch { container.settingsDataStore.setBackgroundSyncEnabled(enabled) }
                                HealthSyncWorker.setEnabled(ctx, enabled)
                            }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { MiuiHelper.openAutoStartSettings(ctx) }) { Text("MIUI 自启动", fontSize = 12.sp) }
                        OutlinedButton(onClick = { MiuiHelper.openBatteryWhitelistSettings(ctx) }) { Text("省电无限制", fontSize = 12.sp) }
                    }
                }
            }
        }

        // 2. AI Model BYOK Config
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("AI 模型配置（BYOK · 本地加密）", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LlmProvider.entries.forEach { p ->
                            FilterChip(
                                selected = selectedProvider == p,
                                onClick = {
                                    selectedProvider = p
                                    baseUrl = settings.baseUrlFor(p)
                                    modelName = settings.modelFor(p)
                                    apiKey = container.secureVault.getLlmApiKey(p)
                                },
                                label = { Text(p.label, fontSize = 11.sp) }
                            )
                        }
                    }
                    OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = modelName, onValueChange = { modelName = it }, label = { Text("模型名") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Key（Keystore AES-256 加密）") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = {
                        container.secureVault.setLlmApiKey(selectedProvider, apiKey)
                        scope.launch {
                            container.settingsDataStore.setLlmConfig(selectedProvider, baseUrl, modelName, settings.enableThinking)
                            statusBanner = "已加密保存 ${selectedProvider.label} 配置"
                        }
                    }) { Text("保存模型配置", fontSize = 12.sp) }
                }
            }
        }

        // 3. L1 Declarative Plugin Workshop (with Zero-Disk Live Theme Preview)
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("插件工坊（L1 声明式原生协议）", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                TextButton(onClick = { showJsonImport = true }) { Text("导入 JSON", fontSize = 12.sp) }
            }
            if (previewTheme != null) {
                TextButton(onClick = { onPreviewThemeChange(null) }) {
                    Text("正在实时预览插件皮肤 · 点此还原", color = sem.warning, fontSize = 12.sp)
                }
            }
        }

        items(PluginEngine.builtInCatalog, key = { it.id }) { manifest ->
            val installed = installedPlugins.firstOrNull { it.id == manifest.id }
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(manifest.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("v${manifest.version}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(manifest.description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        manifest.theme?.let { th ->
                            OutlinedButton(onClick = {
                                onPreviewThemeChange(if (previewTheme == th) null else th)
                            }) { Text(if (previewTheme == th) "取消预览" else "实时预览", fontSize = 11.sp) }
                        }
                        if (installed == null) {
                            FilledTonalButton(onClick = {
                                scope.launch {
                                    container.pluginRepository.installManifest(manifest)
                                    val imported = container.pluginRepository.applyTemplate(manifest)
                                    onPreviewThemeChange(null)
                                    statusBanner = "已安装「${manifest.name}」" + if (imported > 0) "（导入 $imported 项模板）" else ""
                                }
                            }) { Text("安装", fontSize = 11.sp) }
                        } else {
                            OutlinedButton(onClick = {
                                scope.launch { container.pluginRepository.setEnabled(manifest.id, !installed.isEnabled) }
                            }) { Text(if (installed.isEnabled) "停用" else "启用", fontSize = 11.sp) }
                            TextButton(onClick = {
                                scope.launch { container.pluginRepository.uninstall(manifest.id) }
                                statusBanner = "已卸载「${manifest.name}」"
                            }) { Text("卸载", fontSize = 11.sp, color = sem.danger) }
                        }
                    }
                }
            }
        }

        // 4. Appearance & Backup
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("外观与数据主权", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("auto" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (k, l) ->
                            FilterChip(
                                selected = settings.themeMode == k,
                                onClick = { scope.launch { container.settingsDataStore.setThemeMode(k) } },
                                label = { Text(l, fontSize = 12.sp) }
                            )
                        }
                    }
                    Text("字号缩放（当前档位 ${settings.fontStep + 1}/5）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(
                        value = settings.fontStep.toFloat(),
                        onValueChange = { v -> scope.launch { container.settingsDataStore.setFontStep(v.toInt()) } },
                        valueRange = 0f..4f,
                        steps = 3
                    )
                    OutlinedButton(onClick = {
                        scope.launch {
                            val summary = container.pluginRepository.exportBackupSummary(container.healthRepository)
                            statusBanner = "本地库概览：$summary"
                        }
                    }) { Text("检验本地数据库概览", fontSize = 12.sp) }
                }
            }
        }
    }

    if (showJsonImport) {
        var rawJson by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showJsonImport = false },
            title = { Text("导入 life-plugin.json") },
            text = {
                OutlinedTextField(
                    value = rawJson,
                    onValueChange = { rawJson = it },
                    minLines = 4,
                    maxLines = 8,
                    placeholder = { Text("粘贴标准 L1 声明式插件 JSON…") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val res = container.pluginRepository.installRawJson(rawJson)
                        statusBanner = res.fold(
                            onSuccess = { "已导入插件：${it.name}" },
                            onFailure = { "导入失败：${it.message}" }
                        )
                        showJsonImport = false
                    }
                }) { Text("安装") }
            },
            dismissButton = { TextButton(onClick = { showJsonImport = false }) { Text("取消") } }
        )
    }
}
