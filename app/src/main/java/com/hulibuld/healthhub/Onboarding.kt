package com.hulibuld.healthhub

import android.app.Activity
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 应用根：原生启动页 → 首次引导 → 主界面。
 */
@Composable
fun LifeRoot(prefs: Prefs, activity: Activity, sysDark: Boolean) {
    var stage by remember { mutableStateOf("splash") }
    LaunchedEffect(Unit) {
        delay(1500)
        stage = if (prefs.onboarded) "app" else "onboard"
    }
    val dark = when (prefs.theme) { "dark" -> true; "light" -> false; else -> sysDark }
    val scale = listOf(0.9f, 0.95f, 1f, 1.06f, 1.13f)[prefs.fontStep.coerceIn(0, 4)]

    Crossfade(targetState = stage, animationSpec = tween(480)) { s ->
        when (s) {
            "splash" -> LifeTheme(dark, scale) { SplashView() }
            "onboard" -> LifeTheme(dark, scale) {
                OnboardingView(onDone = { prefs.onboarded = true; stage = "app" })
            }
            else -> LifeApp(prefs, activity, sysDark)
        }
    }
}

@Composable
private fun SplashView() {
    val trans = rememberInfiniteTransition(label = "splash")
    val rot by trans.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "rot"
    )
    var appear by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appear = true }
    val sc by animateFloatAsState(
        if (appear) 1f else 0.72f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow), label = "sc"
    )
    val al by animateFloatAsState(if (appear) 1f else 0f, tween(600), label = "al")

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF3E6BFF), Color(0xFF2AD1C9)))),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer { scaleX = sc; scaleY = sc; alpha = al }
        ) {
            Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val sw = 8.dp.toPx()
                    drawArc(Color(0x33FFFFFF), 0f, 360f, false, style = Stroke(sw))
                    drawArc(Color.White, rot - 90f, 120f, false, style = Stroke(sw, cap = StrokeCap.Round))
                }
                Box(Modifier.size(20.dp).clip(CircleShape).background(Color.White))
            }
            Spacer(Modifier.height(24.dp))
            Text("Life", color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(8.dp))
            Text("健康 · 专注 · 日程", color = Color(0xCCFFFFFF), fontSize = 14.sp, letterSpacing = 2.sp)
        }
    }
}

private data class OPage(val icon: ImageVector, val title: String, val body: String)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OnboardingView(onDone: () -> Unit) {
    val pages = listOf(
        OPage(Icons.Filled.Favorite, "欢迎来到 Life", "健康、专注、日程，一个 App 收齐。所有数据默认只留在这台手机上。"),
        OPage(Icons.Filled.MonitorHeart, "接入你的健康数据", "在「设置 → 小米数据同步」填一次，睡眠、步数、心率、压力会自动汇总成每日就绪分。"),
        OPage(Icons.Filled.Timer, "待机时钟专注 + AI 教练", "一键进入常亮待机大挂钟，专注时长自动记进健康统计；AI 教练会读你的真实数据再回答。")
    )
    val pager = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, end = 16.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone) { Text("跳过") }
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { idx ->
            val p = pages[idx]
            Column(
                Modifier.fillMaxSize().padding(horizontal = 32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.size(120.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(p.icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(30.dp))
                Text(p.title, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(14.dp))
                Text(p.body, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, lineHeight = 23.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.Center) {
            repeat(pages.size) { i ->
                Box(
                    Modifier.padding(horizontal = 4.dp)
                        .width(if (i == pager.currentPage) 20.dp else 8.dp).height(8.dp)
                        .clip(CircleShape)
                        .background(if (i == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                )
            }
        }
        Button(
            onClick = {
                if (pager.currentPage < pages.size - 1) scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                else onDone()
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).height(52.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text(if (pager.currentPage < pages.size - 1) "下一步" else "开始使用", fontSize = 16.sp)
        }
        Spacer(Modifier.height(28.dp))
    }
}
