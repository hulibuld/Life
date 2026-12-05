package com.hulibuld.healthhub

import android.content.Intent
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

/** DeepChat 式设置：列表页 → 二级详情页。整体 iOS / ColorOS 简约风。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(prefs: Prefs, theme: String, fontStep: Int,
                   onTheme: (String) -> Unit, onFont: (Int) -> Unit, onSynced: () -> Unit) {
    var page by remember { mutableStateOf("home") }
    var v by remember { mutableIntStateOf(0) }
    BackHandler(enabled = page != "home") { page = "home" }
    val titles = mapOf(
        "home" to "设置", "profile" to "个人资料", "theme" to "主题", "font" to "字体",
        "xiaomi" to "小米数据同步", "ai" to "AI 模型", "plugins" to "插件", "about" to "关于"
    )
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (page != "home") {
                IconButton(onClick = { page = "home" }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            }
            Text(titles[page] ?: "设置", fontSize = 26.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(start = if (page == "home") 12.dp else 2.dp))
        }
        Box(Modifier.weight(1f)) {
            when (page) {
                "profile" -> ProfilePage(prefs) { v++ }
                "theme" -> ThemePage(theme) { onTheme(it); v++ }
                "font" -> FontPage(fontStep) { onFont(it); v++ }
                "xiaomi" -> XiaomiPage(prefs, onSynced) { v++ }
                "ai" -> AiPage(prefs) { v++ }
                "plugins" -> PluginsScreen(prefs)
                "about" -> AboutPage()
                else -> SettingsHome(prefs, theme, fontStep, v, onOpen = { page = it })
            }
        }
    }
}

private val providerLabel = mapOf("openai" to "OpenAI", "anthropic" to "Claude", "gemini" to "Gemini")

@Composable
private fun SettingsHome(prefs: Prefs, theme: String, fontStep: Int, version: Int, onOpen: (String) -> Unit) {
    val themeText = mapOf("auto" to "跟随系统", "light" to "浅色", "dark" to "深色")[theme] ?: "跟随系统"
    val fontText = listOf("小", "较小", "标准", "较大", "大")[fontStep.coerceIn(0, 4)]
    val miText = if (prefs.miUid.isBlank()) "未连接" else "已连接 · " + prefs.miUid.takeLast(4).padStart(4, '·')
    val aiText = (providerLabel[prefs.provider] ?: "OpenAI") + if (prefs.apiKey.isBlank()) " · 未配置 Key" else " · 已配置"
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp)) {
        // 资料头部卡
        Surface(onClick = { onOpen("profile") }, shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                AvatarView(prefs, 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(prefs.name.ifBlank { "你" }, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(prefs.bio.ifBlank { "点击编辑昵称、头像与签名" }, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(18.dp))
        GroupLabel("通用")
        SettingRow(Icons.Filled.Palette, Color(0xFF6E6E73), "主题", themeText) { onOpen("theme") }
        Spacer(Modifier.height(8.dp))
        SettingRow(Icons.Filled.TextFields, Color(0xFF6E6E73), "字体", fontText) { onOpen("font") }
        Spacer(Modifier.height(18.dp))
        GroupLabel("数据与模型")
        SettingRow(Icons.Filled.Sync, Color(0xFF6E6E73), "小米数据同步", miText) { onOpen("xiaomi") }
        Spacer(Modifier.height(8.dp))
        SettingRow(Icons.Filled.AutoAwesome, Color(0xFF6E6E73), "AI 模型", aiText) { onOpen("ai") }
        Spacer(Modifier.height(18.dp))
        GroupLabel("扩展")
        SettingRow(Icons.Filled.Extension, Color(0xFF6E6E73), "插件与市场", "计划 · npm · 装饰皮肤") { onOpen("plugins") }
        Spacer(Modifier.height(18.dp))
        GroupLabel("关于")
        SettingRow(Icons.Filled.Info, Color(0xFF8A8A8E), "关于 Life", "1.0.9 · 原生") { onOpen("about") }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
}

@Composable
private fun SettingRow(icon: ImageVector, tint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(19.dp), tint = tint)
            }
            Spacer(Modifier.width(12.dp))
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Filled.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
fun AvatarView(prefs: Prefs, size: Dp) {
    val path = prefs.avatarPath
    val bmp = remember(path) {
        if (path.isNotBlank()) runCatching { BitmapFactory.decodeFile(path) }.getOrNull() else null
    }
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0xFF1C1C1E), Color(0xFF6B6B70)))),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
        else Text(prefs.name.take(1).ifBlank { "L" }, color = Color.White, fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Bold)
    }
}

// ---------------- 个人资料 ----------------
@Composable
private fun ProfilePage(prefs: Prefs, onChange: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(prefs.name) }
    var bio by remember { mutableStateOf(prefs.bio) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching {
                val f = File(ctx.filesDir, "avatar.png")
                ctx.contentResolver.openInputStream(uri)?.use { ins -> f.outputStream().use { os -> ins.copyTo(os) } }
                prefs.avatarPath = f.absolutePath
                onChange()
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            AvatarView(prefs, 96.dp)
            Box(Modifier.align(Alignment.BottomEnd).size(30.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                .clickable { picker.launch("image/*") }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PhotoCamera, null, Modifier.size(16.dp), tint = Color.White)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("点击右下角换头像", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("昵称", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(name, { name = it; prefs.name = it; onChange() }, Modifier.fillMaxWidth(),
                    singleLine = true, shape = RoundedCornerShape(12.dp), placeholder = { Text("给自己起个名") })
                Spacer(Modifier.height(6.dp))
                Text("输入即保存", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                Text("签名", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(bio, { bio = it; prefs.bio = it; onChange() }, Modifier.fillMaxWidth(),
                    maxLines = 3, shape = RoundedCornerShape(12.dp), placeholder = { Text("写一句自我签名…") })
            }
        }
    }
}

// ---------------- 主题 ----------------
@Composable
private fun ThemePage(current: String, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        GroupLabel("外观")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemeCard("light", "浅色", current == "light", Modifier.weight(1f)) { onPick("light") }
            ThemeCard("dark", "深色", current == "dark", Modifier.weight(1f)) { onPick("dark") }
            ThemeCard("auto", "跟随系统", current == "auto", Modifier.weight(1f)) { onPick("auto") }
        }
        Spacer(Modifier.height(10.dp))
        Text("选完即时预览，全应用生效。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ThemeCard(mode: String, label: String, selected: Boolean, mod: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 1.dp, modifier = mod) {
        Column(Modifier.padding(9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(10.dp)).background(
                    when (mode) {
                        "light" -> Brush.verticalGradient(listOf(Color.White, Color(0xFFF2F2F7)))
                        "dark" -> Brush.verticalGradient(listOf(Color(0xFF1C1C1E), Color(0xFF000000)))
                        else -> Brush.verticalGradient(listOf(Color.White, Color(0xFF1C1C1E)))
                    }
                )
            ) {
                Column(Modifier.fillMaxSize().padding(8.dp)) {
                    val bar = if (mode == "dark") Color(0xFF3A3A3C) else Color(0xFFE2E2E7)
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(if (mode == "auto") Color(0xFF1C1C1E) else bar))
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth(0.72f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(bar))
                    Spacer(Modifier.height(5.dp))
                    Box(Modifier.fillMaxWidth(0.5f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(bar))
                }
                if (selected) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Check, null, Modifier.size(12.dp), tint = Color.White)
                }
            }
            Spacer(Modifier.height(7.dp))
            Text(label, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
}

@Composable
private fun FontPage(current: Int, onPick: (Int) -> Unit) {
    val labels = listOf("小", "较小", "标准", "较大", "大")
    val scales = listOf(0.9f, 0.95f, 1f, 1.06f, 1.13f)
    var valf by remember { mutableStateOf(current.toFloat()) }
    val idx = valf.roundToInt().coerceIn(0, 4)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        GroupLabel("字号")
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Text("Aa  健康 · 专注 · 成长", fontSize = (22 * scales[idx]).sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Text("示例文字会随字号实时变化", fontSize = (13 * scales[idx]).sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(16.dp))
        Slider(value = valf, onValueChange = { valf = it; onPick(it.roundToInt().coerceIn(0, 4)) },
            valueRange = 0f..4f, steps = 3)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("小", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${labels[idx]} · 第 ${idx + 1} 档", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("大", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OptionRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
        shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                if (subtitle.isNotBlank()) Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
    }
}

// ---------------- 小米同步 ----------------
@Composable
private fun XiaomiPage(prefs: Prefs, onSynced: () -> Unit, onChange: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var uid by remember { mutableStateOf(prefs.miUid) }
    var pass by remember { mutableStateOf(prefs.miPass) }
    var syncing by remember { mutableStateOf(false) }

    fun doSync() {
        if (uid.isBlank() || pass.isBlank()) { Toast.makeText(ctx, "先登录或填写 userId / passToken", Toast.LENGTH_SHORT).show(); return }
        prefs.miUid = uid; prefs.miPass = pass
        syncing = true
        scope.launch {
            val res = withContext(Dispatchers.IO) { XiaomiCloud.sync(uid, pass, "cn", 7) }
            syncing = false
            try {
                val o = JSONObject(res)
                if (o.optBoolean("ok")) {
                    o.optJSONObject("snapshot")?.let { HealthRepo.file(ctx).writeText(it.toString()); HealthRepo.invalidate() }
                    prefs.miPass = o.optString("passToken", pass); pass = prefs.miPass
                    Toast.makeText(ctx, "同步完成", Toast.LENGTH_SHORT).show(); onChange(); onSynced()
                } else Toast.makeText(ctx, "同步失败：" + o.optString("msg"), Toast.LENGTH_LONG).show()
            } catch (e: Exception) { Toast.makeText(ctx, "解析失败", Toast.LENGTH_SHORT).show() }
        }
    }

    val login = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) {
            val u = r.data?.getStringExtra("userId") ?: ""
            val p = r.data?.getStringExtra("passToken") ?: ""
            if (u.isNotBlank() && p.isNotBlank()) {
                uid = u; pass = p; prefs.miUid = u; prefs.miPass = p
                Toast.makeText(ctx, "已获取登录凭证，开始同步…", Toast.LENGTH_SHORT).show()
                onChange(); doSync()
            } else Toast.makeText(ctx, "没拿到凭证，请重试", Toast.LENGTH_SHORT).show()
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(if (prefs.miUid.isBlank()) "未连接" else "已连接", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("小米运动健康账号 · 用于拉取步数/睡眠/心率/压力", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                Button(onClick = { login.launch(Intent(ctx, MiLoginActivity::class.java)) },
                    modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Filled.Login, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text("去小米登录（自动获取凭证）", fontSize = 15.sp)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        GroupLabel("或手动填写")
        OutlinedTextField(uid, { uid = it; prefs.miUid = it; onChange() }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("userId") }, shape = RoundedCornerShape(12.dp))
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(pass, { pass = it; prefs.miPass = it; onChange() }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("passToken") }, shape = RoundedCornerShape(12.dp))
        Spacer(Modifier.height(14.dp))
        Button(onClick = { doSync() }, enabled = !syncing, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
            Text(if (syncing) "同步中…" else "立即同步（近 7 天）", fontSize = 15.sp)
        }
    }
}

// ---------------- AI 模型 ----------------
@Composable
private fun AiPage(prefs: Prefs, onChange: () -> Unit) {
    val providers = listOf(
        Triple("openai", "OpenAI", "GPT 系列 · OpenAI 兼容接口"),
        Triple("anthropic", "Claude", "Anthropic Claude"),
        Triple("gemini", "Gemini", "Google Gemini")
    )
    var sel by remember { mutableStateOf(prefs.provider) }
    var base by remember(sel) { mutableStateOf(prefs.baseOf(sel)) }
    var mdl by remember(sel) { mutableStateOf(prefs.modelOf(sel)) }
    var keyv by remember(sel) { mutableStateOf(prefs.keyOf(sel)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        GroupLabel("服务商")
        providers.forEach { (k, label, desc) ->
            val active = sel == k
            Surface(onClick = { sel = k; prefs.provider = k; onChange() }, shape = RoundedCornerShape(14.dp),
                color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
                border = if (active) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
                shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = active, onClick = { sel = k; prefs.provider = k; onChange() })
                    Column(Modifier.weight(1f)) {
                        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val m = if (k == sel) mdl else prefs.modelOf(k)
                    Text(if (m.isBlank()) "未配置" else m, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(14.dp))
        GroupLabel("配置 · " + (providerLabel[sel] ?: "OpenAI"))
        OutlinedTextField(base, { base = it; prefs.provider = sel; prefs.baseUrl = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Base URL") }, placeholder = { Text(prefs.defaultBase(sel)) }, shape = RoundedCornerShape(12.dp))
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(mdl, { mdl = it; prefs.provider = sel; prefs.model = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("模型名") }, placeholder = { Text(prefs.defaultModel(sel)) }, shape = RoundedCornerShape(12.dp))
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(keyv, { keyv = it; prefs.provider = sel; prefs.apiKey = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("API Key（仅存本机）") }, shape = RoundedCornerShape(12.dp))
        Spacer(Modifier.height(8.dp))
        Text("三家分别保存，切换不清空。Base URL / 模型名留空用默认。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        val scope = rememberCoroutineScope()
        var testing by remember { mutableStateOf(false) }
        var testMsg by remember { mutableStateOf("") }
        Button(onClick = {
            prefs.provider = sel
            if (prefs.keyOf(sel).isBlank()) { testMsg = "先填 API Key"; return@Button }
            testing = true; testMsg = "检测中…"
            scope.launch {
                val t0 = System.currentTimeMillis()
                val ok = try { withContext(Dispatchers.IO) { ChatApi.quick(prefs, "你是连通性测试，只回复OK", "回复OK", 8) }; true } catch (e: Exception) { false }
                val dt = System.currentTimeMillis() - t0
                testMsg = if (ok) "连通正常 · ${dt}ms" else "连接失败：密钥/网络/BaseURL 有问题"
                testing = false
            }
        }, enabled = !testing, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
            Text(if (testing) "检测中…" else "检查连通性", fontSize = 15.sp)
        }
        if (testMsg.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(testMsg, fontSize = 12.sp, color = if (testMsg.contains("失败")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun AboutPage() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    val cur = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(24.dp))
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(Color(0xFF1C1C1E), Color(0xFF6B6B70)))),
            contentAlignment = Alignment.Center) { Text("L", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(14.dp))
        Text("Life", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("健康 · 专注 · 成长", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Text("版本 $cur · 原生 Android", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(22.dp))
        Button(onClick = {
            checking = true; msg = "检查中…"
            scope.launch {
                val r = try { withContext(Dispatchers.IO) { Net.get("https://api.github.com/repos/hulibuld/Life/releases/latest") } } catch (e: Exception) { "" }
                if (r.isBlank()) msg = "检查失败：网络或仓库访问不到"
                else {
                    val tag = try { JSONObject(r).optString("tag_name") } catch (e: Exception) { "" }
                    val curNum = cur.substringBefore("-").removePrefix("v").trim()
                    val tagNum = tag.removePrefix("v").trim()
                    msg = when {
                        tag.isBlank() -> "没有可用的版本信息"
                        tagNum == curNum -> "已是最新版本（$tag）"
                        tagNum > curNum -> "发现新版本 $tag，去 Releases 下载"
                        else -> "已是最新版本（当前 $cur）"
                    }
                }
                checking = false
            }
        }, enabled = !checking, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
            Text(if (checking) "检查中…" else "检查更新", fontSize = 15.sp)
        }
        if (msg.isNotBlank()) { Spacer(Modifier.height(10.dp)); Text(msg, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Spacer(Modifier.height(22.dp))
        Text("所有健康与成长数据默认只保存在本机；填了模型 Key 才会把对话与摘要发给你选择的服务商。",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
