package com.kangshu.healthhub

import android.widget.Toast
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginsScreen(prefs: Prefs) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableStateOf(0) }
    val plugins = remember(version) { PluginRepo.load(prefs) }
    var showMarket by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text("我的插件", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(plugins) { p ->
                    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(p.emoji, fontSize = 22.sp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                val sub = if (p.kind == "skin") "装饰皮肤 · 已启用" else "${p.items.size} 项 · ${p.desc}"
                                Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = {
                                PluginRepo.remove(prefs, p.id); version++
                                Toast.makeText(ctx, "已卸载：${p.name}", Toast.LENGTH_SHORT).show()
                            }) { Text("卸载", fontSize = 13.sp) }
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(onClick = { showMarket = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
            Text("插件市场")
        }
    }

    if (showMarket) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var npmKw by remember { mutableStateOf("life-plugin") }
        var npmResults by remember { mutableStateOf<List<NpmPkg>>(emptyList()) }
        var searching by remember { mutableStateOf(false) }
        ModalBottomSheet(onDismissRequest = { showMarket = false }, sheetState = sheetState) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Text("插件市场 · 精选", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(Market.curated()) { p ->
                        val installed = plugins.any { it.name == p.name && it.kind == p.kind }
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(p.emoji, fontSize = 20.sp); Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) { Text(p.name, fontWeight = FontWeight.SemiBold); Text(p.desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            if (installed) {
                                Text("已安装", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                            } else {
                                FilledTonalButton(onClick = {
                                    PluginRepo.add(prefs, p); version++
                                    val tip = if (p.kind == "skin") "已安装：${p.name}，回今天页看效果" else "已安装：${p.name}"
                                    Toast.makeText(ctx, tip, Toast.LENGTH_SHORT).show()
                                }) { Text("安装") }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("npm 插件市场", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(npmKw, { npmKw = it }, Modifier.weight(1f), singleLine = true, label = { Text("npm 关键词 / 包名") }, shape = RoundedCornerShape(12.dp))
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        searching = true
                        scope.launch {
                            npmResults = withContext(Dispatchers.IO) { try { Market.searchNpm(npmKw) } catch (e: Exception) { emptyList() } }
                            searching = false
                        }
                    }, enabled = !searching) { Text(if (searching) "…" else "搜索") }
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 240.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(npmResults) { pkg ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text(pkg.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp); Text(pkg.desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            FilledTonalButton(onClick = {
                                scope.launch {
                                    val p = withContext(Dispatchers.IO) { try { Market.installNpm(pkg.name) } catch (e: Exception) { null } }
                                    if (p != null) { PluginRepo.add(prefs, p); version++; Toast.makeText(ctx, "已安装：${p.name}", Toast.LENGTH_SHORT).show() }
                                    else Toast.makeText(ctx, "该包不含 life-plugin.json / plugin.json", Toast.LENGTH_LONG).show()
                                }
                            }) { Text("安装") }
                        }
                    }
                }
            }
        }
    }
}
