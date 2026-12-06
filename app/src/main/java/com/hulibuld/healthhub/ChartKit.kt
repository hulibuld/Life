package com.hulibuld.healthhub

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 面积折线：下方渐变填充，适合展示一段时间的走势。 */
@Composable
fun LineAreaChart(values: List<Int>, modifier: Modifier = Modifier, line: Color, fill: Color) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val max = values.maxOrNull() ?: return@Canvas
        val min = values.minOrNull() ?: return@Canvas
        val rangeV = (max - min).coerceAtLeast(1).toFloat()
        val n = values.size
        val dx = size.width / (n - 1)
        val top = size.height * 0.10f
        val bottom = size.height * 0.96f
        fun y(v: Int) = bottom - (v - min) / rangeV * (bottom - top)

        // 横向网格线（很淡）
        for (k in 1..3) {
            val gy = top + (bottom - top) * k / 4f
            drawLine(line.copy(alpha = 0.06f), Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
        }

        val pts = values.mapIndexed { i, v -> Offset(i * dx, y(v)) }
        val linePath = Path()
        linePath.moveTo(pts[0].x, pts[0].y)
        for (i in 1 until n) {
            val p = pts[i - 1]; val c = pts[i]; val midX = (p.x + c.x) / 2f
            linePath.cubicTo(midX, p.y, midX, c.y, c.x, c.y)
        }
        val areaPath = Path().apply {
            addPath(linePath)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(areaPath, Brush.verticalGradient(listOf(fill.copy(alpha = 0.28f), fill.copy(alpha = 0.02f))))
        drawPath(linePath, line, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(line, radius = 3.5.dp.toPx(), center = pts.last())
        drawCircle(Color.White, radius = 1.6.dp.toPx(), center = pts.last())
    }
}

/** 7/14 天柱状：可选目标虚线。返回含底部日期标签的整块。 */
@Composable
fun ColumnBars(
    values: List<Int>,
    labels: List<String>,
    height: Dp,
    bar: Color,
    modifier: Modifier = Modifier,
    goal: Int? = null
) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            if (values.isEmpty()) return@Canvas
            val maxV = maxOf(values.maxOrNull() ?: 1, goal ?: 0, 1)
            val n = values.size
            val slot = size.width / n
            val bw = slot * 0.52f
            values.forEachIndexed { i, v ->
                val h = if (maxV == 0) 0f else size.height * v / maxV
                val x = i * slot + (slot - bw) / 2
                val corner = CornerRadius(bw / 2, bw / 2)
                drawRoundRect(track, Offset(x, 0f), Size(bw, size.height), corner)
                drawRoundRect(bar, Offset(x, size.height - h), Size(bw, h), corner)
            }
            if (goal != null && goal > 0) {
                val gy = size.height - size.height * goal / maxV
                var gx = 0f
                while (gx < size.width) {
                    drawLine(bar.copy(alpha = 0.5f), Offset(gx, gy), Offset((gx + 8.dp.toPx()).coerceAtMost(size.width), gy), strokeWidth = 1.5.dp.toPx())
                    gx += 14.dp.toPx()
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        if (labels.isNotEmpty()) {
            Row(Modifier.fillMaxWidth()) {
                labels.forEach { l ->
                    Text(l, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}

/** 环形图（甜甜圈），用于睡眠阶段等占比。 */
@Composable
fun DonutChart(values: List<Float>, colors: List<Color>, size: Dp, thickness: Dp = 16.dp, centerTop: String = "", centerBottom: String = "") {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val total = values.sum().coerceAtLeast(0.0001f)
            val sw = thickness.toPx()
            val inset = sw / 2
            val arcSize = Size(this.size.width - sw, this.size.height - sw)
            var start = -90f
            values.forEachIndexed { i, v ->
                val sweep = 360f * v / total
                drawArc(colors[i % colors.size], start, (sweep - 3f).coerceAtLeast(1f), false,
                    topLeft = Offset(inset, inset), size = arcSize, style = Stroke(sw, cap = StrokeCap.Round))
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (centerTop.isNotBlank()) Text(centerTop, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            if (centerBottom.isNotBlank()) Text(centerBottom, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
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
            val span = (hi - lo).coerceAtLeast(1).toFloat()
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
            Text("参考 $lo–$hi", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text("偏高", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

/** 进度环，用于目标完成度（步数目标等）。 */
@Composable
fun ProgressRing(progress: Float, size: Dp, thickness: Dp = 12.dp, color: Color, centerTop: String, centerBottom: String) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = thickness.toPx()
            val inset = sw / 2
            val arcSize = Size(this.size.width - sw, this.size.height - sw)
            drawArc(track, 0f, 360f, false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(sw))
            drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(sw, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(centerTop, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text(centerBottom, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Span(h: Dp) { Spacer(Modifier.height(h)) }
