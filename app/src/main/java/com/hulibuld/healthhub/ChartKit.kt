package com.hulibuld.healthhub

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* 折线 / 柱状 / 甜甜圈统一走 第三方图表库；这里保留同名入口，调用方不用改。 */

@Composable
fun LineAreaChart(values: List<Int>, modifier: Modifier = Modifier, line: Color, fill: Color) {
    MpLine(values, line, modifier)
}

@Composable
fun ColumnBars(
    values: List<Int>,
    labels: List<String>,
    height: Dp,
    bar: Color,
    modifier: Modifier = Modifier,
    goal: Int? = null
) {
    MpBar(values, labels, bar, goal, modifier.fillMaxWidth().height(height))
}

@Composable
fun DonutChart(values: List<Float>, colors: List<Color>, size: Dp, thickness: Dp = 16.dp, centerTop: String = "", centerBottom: String = "") {
    MpDonut(values, colors, size, thickness, centerTop, centerBottom)
}

/** 横向区间标尺：显示今天在参考区间里的位置。 */
@Composable
fun RangeGauge(value: Int, lo: Int, hi: Int, modifier: Modifier = Modifier, accent: Color) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(16.dp)) {
            val h = 10.dp.toPx()
            val y = (size.height - h) / 2
            drawRoundRect(track, Offset(0f, y), Size(size.width, h), CornerRadius(h / 2, h / 2))
            val left = (lo - (hi - lo) * 0.4f).coerceAtLeast(0f)
            val right = hi + (hi - lo) * 0.4f
            val totalSpan = (right - left).coerceAtLeast(1f)
            val okStart = (lo - left) / totalSpan * size.width
            val okEnd = (hi - left) / totalSpan * size.width
            drawRoundRect(accent.copy(alpha = 0.18f), Offset(okStart, y), Size((okEnd - okStart).coerceAtLeast(1f), h), CornerRadius(h / 2, h / 2))
            val px = ((value - left) / totalSpan).coerceIn(0f, 1f) * size.width
            drawCircle(accent, radius = 7.dp.toPx(), center = Offset(px, size.height / 2))
            drawCircle(Color.White, radius = 3.dp.toPx(), center = Offset(px, size.height / 2))
        }
        Row(Modifier.fillMaxWidth()) {
            Text("偏低", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("参考 $lo–$hi", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            Text("偏高", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
    }
}

/** 进度环（自绘，用于目标完成度）。 */
@Composable
fun ProgressRing(progress: Float, size: Dp, thickness: Dp = 12.dp, color: Color, centerTop: String, centerBottom: String) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = thickness.toPx()
            val inset = sw / 2
            val arcSize = Size(this.size.width - sw, this.size.height - sw)
            drawArc(track, 0f, 360f, false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(sw, cap = StrokeCap.Round))
            drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(sw, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(centerTop, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(centerBottom, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
