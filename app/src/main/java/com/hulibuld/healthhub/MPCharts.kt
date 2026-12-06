package com.hulibuld.healthhub

import android.graphics.Color as AColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable as C

/** 面积折线（第三方图表库 LineChart）。 */
@Composable
fun MpLine(values: List<Int>, accent: Color, modifier: Modifier = Modifier) {
    val line = accent.toArgb()
    val fill = line
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            LineChart(ctx).apply {
                description.isEnabled = false
                legend.isEnabled = false
                setTouchEnabled(false)
                setDrawGridBackground(false)
                setNoDataText("")
                axisRight.isEnabled = false
                xAxis.isEnabled = false
                axisLeft.setDrawAxisLine(false)
                axisLeft.setDrawGridLines(true)
                axisLeft.gridColor = 0x12000000
                axisLeft.setDrawLabels(false)
                setViewPortOffsets(0f, 6f, 0f, 6f)
            }
        },
        update = { chart ->
            val sig = values.hashCode()
            if (chart.tag != sig) {
                if (values.size < 2) { chart.clear(); chart.tag = sig; chart.invalidate(); return@AndroidView }
                val entries = values.mapIndexed { i, v -> Entry(i.toFloat(), v.toFloat()) }
                val ds = LineDataSet(entries, "").apply {
                    color = line
                    setDrawCircles(false)
                    lineWidth = 2.2f
                    mode = LineDataSet.Mode.CUBIC_BEZIER
                    setDrawFilled(true)
                    fillColor = fill
                    fillAlpha = 55
                    setDrawValues(false)
                    setDrawHorizontalHighlightIndicator(false)
                    setDrawVerticalHighlightIndicator(false)
                }
                val maxV = values.maxOrNull() ?: 1
                val minV = values.minOrNull() ?: 0
                val pad = ((maxV - minV).coerceAtLeast(1)) * 0.15f
                chart.axisLeft.axisMinimum = minV - pad
                chart.axisLeft.axisMaximum = maxV + pad
                chart.data = LineData(ds)
                chart.tag = sig
                chart.animateY(450)
                chart.invalidate()
            }
        }
    )
}

/** 柱状图（第三方图表库 BarChart），带底部标签与可选目标虚线。 */
@Composable
fun MpBar(values: List<Int>, labels: List<String>, accent: Color, goal: Int?, modifier: Modifier = Modifier) {
    val bar = accent.toArgb()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            BarChart(ctx).apply {
                description.isEnabled = false
                legend.isEnabled = false
                setTouchEnabled(false)
                setDrawGridBackground(false)
                setDrawBarShadow(false)
                setDrawValueAboveBar(false)
                setNoDataText("")
                setScaleEnabled(false)
                axisRight.isEnabled = false
                axisLeft.setDrawAxisLine(false)
                axisLeft.setDrawGridLines(false)
                axisLeft.setDrawLabels(false)
                xAxis.position = XAxis.XAxisPosition.BOTTOM
                xAxis.setDrawAxisLine(false)
                xAxis.setDrawGridLines(false)
                xAxis.granularity = 1f
            }
        },
        update = { chart ->
            val sig = values.hashCode() * 31 + (goal ?: 0)
            if (chart.tag != sig) {
                if (values.isEmpty()) { chart.clear(); chart.tag = sig; chart.invalidate(); return@AndroidView }
                val entries = values.mapIndexed { i, v -> BarEntry(i.toFloat(), v.toFloat()) }
                val ds = BarDataSet(entries, "").apply {
                    color = bar
                    setDrawValues(false)
                    barBorderWidth = 0f
                }
                chart.xAxis.valueFormatter = IndexAxisValueFormatter(labels)
                chart.xAxis.textColor = labelColor
                chart.xAxis.textSize = 9f
                chart.xAxis.labelCount = labels.size
                val maxV = maxOf(values.maxOrNull() ?: 1, goal ?: 0).coerceAtLeast(1)
                chart.axisLeft.axisMinimum = 0f
                chart.axisLeft.axisMaximum = maxV * 1.12f
                chart.axisLeft.removeAllLimitLines()
                if (goal != null && goal > 0) {
                    chart.axisLeft.addLimitLine(
                        com.github.mikephil.charting.components.LimitLine(goal.toFloat(), "").apply {
                            lineColor = AColor.argb(120, AColor.red(bar), AColor.green(bar), AColor.blue(bar))
                            lineWidth = 1f
                            enableDashedLine(10f, 6f, 0f)
                            label = ""
                        }
                    )
                }
                chart.data = BarData(ds).apply { barWidth = 0.5f }
                chart.tag = sig
                chart.animateY(450)
                chart.invalidate()
            }
        }
    )
}

/** 甜甜圈（第三方图表库 PieChart），中心叠加文字。 */
@Composable
fun MpDonut(values: List<Float>, colors: List<Color>, size: Dp, thickness: Dp = 16.dp, centerTop: String = "", centerBottom: String = "") {
    val intColors = colors.map { it.toArgb() }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PieChart(ctx).apply {
                    description.isEnabled = false
                    legend.isEnabled = false
                    setDrawEntryLabels(false)
                    setUsePercentValues(false)
                    isDrawHoleEnabled = true
                    setHoleColor(AColor.TRANSPARENT)
                    setDrawCenterText(false)
                    setTouchEnabled(false)
                    setNoDataText("")
                }
            },
            update = { chart ->
                val sig = values.hashCode()
                if (chart.tag != sig) {
                    if (values.isEmpty() || values.sum() <= 0f) { chart.clear(); chart.tag = sig; chart.invalidate(); return@AndroidView }
                    val entries = values.mapIndexed { i, v -> PieEntry(v, "") }
                    val ds = PieDataSet(entries, "").apply {
                        this.colors = intColors
                        setDrawValues(false)
                        sliceSpace = 2.5f
                        selectionShift = 0f
                    }
                    ds.setDrawValues(false)
                    chart.setHoleRadius(66f)
                    chart.transparentCircleRadius = 70f
                    chart.data = PieData(ds)
                    chart.tag = sig
                    chart.animateY(450)
                    chart.invalidate()
                }
            }
        )
        androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (centerTop.isNotBlank()) Text(centerTop, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            if (centerBottom.isNotBlank()) Text(centerBottom, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
