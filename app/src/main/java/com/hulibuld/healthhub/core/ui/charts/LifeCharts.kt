package com.hulibuld.healthhub.core.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun SmoothAreaChart(
    values: List<Float>,
    modifier: Modifier = Modifier,
    height: Dp = 110.dp,
    lineColor: Color = MaterialTheme.colorScheme.primary
) {
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        if (values.size < 2) return@Canvas
        val minV = values.minOrNull() ?: 0f
        val maxV = values.maxOrNull() ?: 1f
        val span = (maxV - minV).takeIf { it > 0.001f } ?: 1f
        val padY = 12f
        val w = size.width
        val h = size.height - padY * 2

        for (i in 0..2) {
            val y = padY + h * (i / 2f)
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }

        val pts = values.mapIndexed { idx, v ->
            val x = w * idx / (values.size - 1).coerceAtLeast(1)
            val y = padY + h * (1f - ((v - minV) / span))
            Offset(x, y)
        }

        val linePath = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 0 until pts.size - 1) {
                val p0 = pts[i]
                val p1 = pts[i + 1]
                val cx = (p0.x + p1.x) / 2f
                cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
            }
        }
        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(pts.last().x, size.height)
            lineTo(pts.first().x, size.height)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(lineColor.copy(alpha = 0.22f), lineColor.copy(alpha = 0.01f))
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 5f, cap = StrokeCap.Round)
        )
        drawCircle(lineColor, radius = 7f, center = pts.last())
    }
}

@Composable
fun MiniBarChart(
    values: List<Float>,
    modifier: Modifier = Modifier,
    height: Dp = 88.dp,
    barColor: Color = MaterialTheme.colorScheme.primary
) {
    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        if (values.isEmpty()) return@Canvas
        val maxV = (values.maxOrNull() ?: 1f).coerceAtLeast(1f)
        val count = values.size
        val slotW = size.width / count
        val barW = (slotW * 0.56f).coerceIn(6f, 28f)
        values.forEachIndexed { i, v ->
            val frac = (v / maxV).coerceIn(0f, 1f)
            val bh = (size.height - 8f) * frac
            val left = i * slotW + (slotW - barW) / 2f
            drawRoundRect(
                color = if (i == count - 1) barColor else barColor.copy(alpha = 0.42f),
                topLeft = Offset(left, size.height - bh),
                size = Size(barW, bh.coerceAtLeast(4f)),
                cornerRadius = CornerRadius(6f, 6f)
            )
        }
    }
}

@Composable
fun ProgressRing(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Float = 14f
) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    Canvas(modifier = modifier) {
        val pad = strokeWidth / 2f
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        drawArc(
            color = track,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(pad, pad),
            size = arcSize,
            style = Stroke(strokeWidth, cap = StrokeCap.Round)
        )
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 360f * progress.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = Offset(pad, pad),
            size = arcSize,
            style = Stroke(strokeWidth, cap = StrokeCap.Round)
        )
    }
}
