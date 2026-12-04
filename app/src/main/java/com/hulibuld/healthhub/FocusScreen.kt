package com.hulibuld.healthhub

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Vibrator
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val WarmText = Color(0xFFF4EEE6)
private val WarmDim = Color(0xFF9B9288)
private val Quartz = Color(0xFFE7C9A0)
private val BreakGrey = Color(0xFF9AA0A6)

@Composable
fun FocusScreen(activity: Activity, onExit: () -> Unit) {
    val ctx = LocalContext.current
    var face by remember { mutableStateOf("desk") }
    var phase by remember { mutableStateOf("focus") }
    var total by remember { mutableStateOf(25 * 60) }
    var left by remember { mutableStateOf(25 * 60) }
    var running by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    // 本轮已累积的专注秒数（只统计 focus 阶段），退出/完成时写进账本
    var runSec by remember { mutableStateOf(0) }
    val latestSec by rememberUpdatedState(runSec)

    // landscape + immersive + keep awake
    DisposableEffect(Unit) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        val w = activity.window
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val c = WindowCompat.getInsetsController(w, w.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            FocusStore.addSeconds(ctx, latestSec)
            w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            c.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    val clockFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFmt = remember { SimpleDateFormat("EEEE  M月d日", Locale.CHINA) }

    // ticker
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            Engagement.addFocus(ctx, 1)
            if (running && left > 0) {
                left -= 1
                if (phase == "focus") runSec += 1
                if (left == 0) {
                    running = false
                    try {
                        val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                        if (Build.VERSION.SDK_INT >= 26) v.vibrate(android.os.VibrationEffect.createOneShot(400, android.os.VibrationEffect.DEFAULT_AMPLITUDE)) else @Suppress("DEPRECATION") v.vibrate(400)
                    } catch (_: Exception) {}
                    Toast.makeText(ctx, if (phase == "focus") "专注完成" else "休息结束", Toast.LENGTH_SHORT).show()
                    if (phase == "focus") { FocusStore.addSeconds(ctx, runSec); runSec = 0; phase = "short"; total = 5 * 60; left = total; running = true; started = true }
                    else { phase = "focus"; total = 25 * 60; left = total; running = false; started = false }
                }
            }
        }
    }

    // 每秒重绘时钟
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(1000) }
    }
    val hour = remember(now) { Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY) }
    val bg = when {
        hour in 6..17 -> listOf(Color(0xFF1A1712), Color(0xFF060504))
        hour in 18..20 -> listOf(Color(0xFF161226), Color(0xFF050507))
        else -> listOf(Color(0xFF0A0C14), Color(0xFF030304))
    }
    val phaseColor = if (phase == "focus") Quartz else BreakGrey
    val phaseLabel = if (phase == "focus") "专注" else if (phase == "long") "长休息" else "短休息"
    val hhmm = clockFmt.format(now)
    val mmss = String.format(Locale.US, "%02d:%02d", left / 60, left % 60)

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(bg))) {
        if (face == "desk") {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(hhmm, fontSize = 150.sp, fontWeight = FontWeight.Light, color = WarmText, letterSpacing = (-4).sp)
                Text(dateFmt.format(now), fontSize = 15.sp, color = WarmDim, letterSpacing = 1.5.sp)
            }
            Column(Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = 44.dp), horizontalAlignment = Alignment.End) {
                Text(phaseLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = phaseColor, letterSpacing = 2.5.sp)
                Text(mmss, fontSize = 46.sp, fontWeight = FontWeight.Light, color = WarmText, letterSpacing = (-1).sp)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.width(180.dp).height(2.dp).background(Color(0x22F2ECE3), RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(if (total > 0) left.toFloat() / total else 0f).background(phaseColor, RoundedCornerShape(2.dp)))
                }
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(340.dp)) {
                    val sw = 6.dp.toPx()
                    drawArc(Color(0x22F2ECE3), 0f, 360f, false, style = Stroke(sw))
                    drawArc(phaseColor, -90f, 360f * (if (total > 0) left.toFloat() / total else 0f), false, style = Stroke(sw, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(phaseLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = phaseColor, letterSpacing = 2.5.sp)
                    Text(mmss, fontSize = 66.sp, fontWeight = FontWeight.Light, color = WarmText)
                }
            }
        }

        // controls
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            FocusBtn(if (running) "暂停" else if (started) "继续" else "开始") {
                if (!started) { started = true; running = true; if (left <= 0) left = total }
                else running = !running
            }
            FocusBtn("跳过") { FocusStore.addSeconds(ctx, runSec); runSec = 0; if (phase == "focus") { phase = "short"; total = 5 * 60; left = total; running = false; started = false } else { phase = "focus"; total = 25 * 60; left = total; running = false; started = false } }
            FocusBtn("重置") { FocusStore.addSeconds(ctx, runSec); runSec = 0; phase = "focus"; total = 25 * 60; left = total; running = false; started = false }
            FocusBtn("表盘") { face = if (face == "desk") "ring" else "desk" }
            FocusBtn("退出") { FocusStore.addSeconds(ctx, runSec); runSec = 0; onExit() }
        }
    }
}

@Composable
private fun FocusBtn(label: String, onClick: () -> Unit) {
    Text(label, color = Color(0xFFCDC6BC), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clickable { onClick() }.padding(8.dp))
}
