package com.wallstreet.presentation.analytics.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wallstreet.core.util.formatAxisMoney
import com.wallstreet.core.util.formatPnl
import com.wallstreet.domain.analytics.DrawdownPoint
import com.wallstreet.domain.analytics.ProjectionPoint
import com.wallstreet.ui.theme.DangerRed
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.ui.theme.PrimaryBlue
import com.wallstreet.ui.theme.SuccessGreen
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One histogram column. [name] is what a tap shows above the chart. */
internal data class HistogramColumn(val name: String, val axisLabel: String, val count: Int, val isLoss: Boolean)

/** Counts per bucket, losses left and profits right. Tap a column for its exact numbers. */
@Composable
internal fun HistogramChart(columns: List<HistogramColumn>, description: String, modifier: Modifier = Modifier) {
    val total = columns.sumOf { it.count }
    if (total == 0) return
    var selected by remember(columns) { mutableStateOf<Int?>(null) }
    val measurer = rememberTextMeasurer()
    val axisStyle = axisTextStyle()
    val baseline = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
    val picked = selected?.let { columns.getOrNull(it) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChartReadout(
            text = if (picked == null) "Tap a bar for details"
            else "${picked.name}: ${picked.count} of $total trades",
            strong = picked != null,
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .semantics { contentDescription = description }
                .pointerInput(columns) {
                    detectTapGestures { at ->
                        val index = (at.x / (size.width / columns.size.toFloat())).toInt()
                            .coerceIn(0, columns.lastIndex)
                        selected = if (selected == index) null else index
                    }
                }
        ) {
            val axisHeight = 18.dp.toPx()
            val topRoom = 16.dp.toPx()
            val plotHeight = size.height - axisHeight - topRoom
            val slot = size.width / columns.size
            val barWidth = minOf(slot - 2.dp.toPx(), 24.dp.toPx()).coerceAtLeast(1f)
            val highest = columns.maxOf { it.count }.toFloat()

            columns.forEachIndexed { i, column ->
                val centre = slot * (i + 0.5f)
                val dim = selected != null && selected != i
                if (column.count > 0) {
                    val barHeight = (column.count / highest * plotHeight).coerceAtLeast(2.dp.toPx())
                    drawColumn(
                        left = centre - barWidth / 2,
                        top = topRoom + plotHeight - barHeight,
                        width = barWidth,
                        height = barHeight,
                        color = (if (column.isLoss) DangerRed else SuccessGreen).copy(alpha = if (dim) 0.35f else 1f),
                    )
                }
                // The tallest column carries its count; a tap gives the rest.
                if (column.count.toFloat() == highest && columns.indexOfFirst { it.count.toFloat() == highest } == i) {
                    drawCentredText(measurer, "${column.count}", axisStyle, centre, 0f)
                }
            }
            drawLine(
                color = baseline,
                start = Offset(0f, topRoom + plotHeight),
                end = Offset(size.width, topRoom + plotHeight),
                strokeWidth = 1.dp.toPx(),
            )
            drawSpacedLabels(measurer, columns.map { it.axisLabel }, axisStyle, slot, size.height - axisHeight + 3.dp.toPx())
        }
    }
}

/**
 * Cumulative result above, distance below the best point underneath. Two plots on one time line
 * rather than two scales on one plot. Tap anywhere to read a trade.
 */
@Composable
internal fun EquityDrawdownChart(points: List<DrawdownPoint>, modifier: Modifier = Modifier) {
    if (points.size < 2) return
    val currency = LocalCurrencySymbol.current
    var selected by remember(points) { mutableStateOf<Int?>(null) }
    val measurer = rememberTextMeasurer()
    val axisStyle = axisTextStyle()
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val zero = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
    val surface = MaterialTheme.colorScheme.surfaceVariant
    val dates = remember { DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH) }

    val shown = points.getOrNull(selected ?: points.lastIndex) ?: points.last()
    val high = maxOf(points.maxOf { it.equity }, 0.0)
    val low = minOf(points.minOf { it.equity }, 0.0)
    val span = (high - low).takeIf { it > 0.0 } ?: 1.0
    val deepest = points.minOf { it.drawdown }.takeIf { it < 0.0 } ?: -1.0

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChartReadout(
            text = "${shown.date.format(dates)} · total ${shown.equity.formatPnl(currency)}" +
                if (shown.drawdown < 0) " · ${shown.drawdown.formatPnl(currency)} from peak" else " · at its peak",
            strong = selected != null,
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .semantics {
                    contentDescription = "Running total ends at ${points.last().equity.formatPnl(currency)}, " +
                        "deepest fall ${points.minOf { it.drawdown }.formatPnl(currency)}"
                }
                .pointerInput(points) {
                    detectTapGestures { at ->
                        val left = AXIS_WIDTH.toPx()
                        val step = (size.width - left) / (points.size - 1)
                        selected = ((at.x - left) / step + 0.5f).toInt().coerceIn(0, points.lastIndex)
                    }
                }
        ) {
            val left = AXIS_WIDTH.toPx()
            val dateRoom = 18.dp.toPx()
            val gap = 16.dp.toPx()
            val upper = (size.height - dateRoom - gap) * 0.66f
            val lower = size.height - dateRoom - gap - upper
            val lowerTop = upper + gap
            val step = (size.width - left) / (points.size - 1)
            fun x(i: Int) = left + i * step
            fun yEquity(v: Double) = ((high - v) / span * (upper - 8.dp.toPx())).toFloat() + 4.dp.toPx()
            fun yDrawdown(v: Double) = lowerTop + (v / deepest * (lower - 2.dp.toPx())).toFloat()

            // Recessive guides: best, zero and worst of the running total.
            listOf(high, 0.0, low).distinct().forEach { v ->
                drawLine(if (v == 0.0) zero else grid, Offset(left, yEquity(v)), Offset(size.width, yEquity(v)), 1.dp.toPx())
                drawAxisText(measurer, v.formatAxisMoney(currency), axisStyle, left, yEquity(v))
            }

            val line = Path()
            points.forEachIndexed { i, p -> if (i == 0) line.moveTo(x(i), yEquity(p.equity)) else line.lineTo(x(i), yEquity(p.equity)) }
            val wash = Path().apply {
                addPath(line)
                lineTo(x(points.lastIndex), yEquity(0.0)); lineTo(x(0), yEquity(0.0)); close()
            }
            drawPath(wash, PrimaryBlue.copy(alpha = 0.10f))
            drawPath(line, PrimaryBlue, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            val dip = Path()
            points.forEachIndexed { i, p -> if (i == 0) dip.moveTo(x(i), yDrawdown(p.drawdown)) else dip.lineTo(x(i), yDrawdown(p.drawdown)) }
            val dipFill = Path().apply {
                addPath(dip)
                lineTo(x(points.lastIndex), lowerTop); lineTo(x(0), lowerTop); close()
            }
            drawPath(dipFill, DangerRed.copy(alpha = 0.14f))
            drawPath(dip, DangerRed, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawLine(zero, Offset(left, lowerTop), Offset(size.width, lowerTop), 1.dp.toPx())
            if (points.any { it.drawdown < 0 }) {
                drawAxisText(measurer, deepest.formatAxisMoney(currency), axisStyle, left, yDrawdown(deepest))
            }

            val textTop = size.height - dateRoom + 4.dp.toPx()
            val first = measurer.measure(points.first().date.format(dates), axisStyle)
            val last = measurer.measure(points.last().date.format(dates), axisStyle)
            drawText(first, topLeft = Offset(left, textTop))
            drawText(last, topLeft = Offset(size.width - last.size.width, textTop))

            selected?.let { i ->
                val p = points[i]
                drawLine(zero, Offset(x(i), 0f), Offset(x(i), lowerTop + lower), 1.dp.toPx())
                drawMarker(Offset(x(i), yEquity(p.equity)), PrimaryBlue, surface)
                drawMarker(Offset(x(i), yDrawdown(p.drawdown)), DangerRed, surface)
            }
        }
    }
}

/** Middle outcome as a line inside the band that holds 8 of 10 simulated futures. */
@Composable
internal fun ProjectionChart(points: List<ProjectionPoint>, modifier: Modifier = Modifier) {
    if (points.size < 2) return
    val currency = LocalCurrencySymbol.current
    val measurer = rememberTextMeasurer()
    val axisStyle = axisTextStyle()
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val zero = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
    val high = maxOf(points.maxOf { it.high }, 0.0)
    val low = minOf(points.minOf { it.low }, 0.0)
    val span = (high - low).takeIf { it > 0.0 } ?: return
    val end = points.last()

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(190.dp)
            .semantics {
                contentDescription = "After ${end.trade} trades the middle outcome is ${end.mid.formatPnl(currency)}, " +
                    "with most outcomes between ${end.low.formatPnl(currency)} and ${end.high.formatPnl(currency)}"
            }
    ) {
        val left = AXIS_WIDTH.toPx()
        val bottomRoom = 18.dp.toPx()
        val top = 8.dp.toPx()
        val height = size.height - bottomRoom - top
        fun x(trade: Int) = left + (size.width - left) * trade / end.trade
        fun y(v: Double) = top + ((high - v) / span * height).toFloat()

        listOf(high, 0.0, low).distinct().forEach { v ->
            drawLine(if (v == 0.0) zero else grid, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
            drawAxisText(measurer, v.formatAxisMoney(currency), axisStyle, left, y(v))
        }
        val band = Path().apply {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(x(p.trade), y(p.high)) else lineTo(x(p.trade), y(p.high)) }
            points.asReversed().forEach { p -> lineTo(x(p.trade), y(p.low)) }
            close()
        }
        drawPath(band, PrimaryBlue.copy(alpha = 0.14f))
        val middle = Path().apply {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(x(p.trade), y(p.mid)) else lineTo(x(p.trade), y(p.mid)) }
        }
        drawPath(middle, PrimaryBlue, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        val textTop = size.height - bottomRoom + 4.dp.toPx()
        drawText(measurer.measure("Now", axisStyle), topLeft = Offset(left, textTop))
        val label = measurer.measure("+${end.trade} trades", axisStyle)
        drawText(label, topLeft = Offset(size.width - label.size.width, textTop))
    }
}

@Composable
private fun ChartReadout(text: String, strong: Boolean) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
            color = if (strong) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
        )
    }
}

@Composable
private fun axisTextStyle(): TextStyle =
    TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

private val AXIS_WIDTH = 46.dp

/** Rounded at the data end, square on the baseline. */
private fun DrawScope.drawColumn(left: Float, top: Float, width: Float, height: Float, color: Color) {
    val r = minOf(4.dp.toPx(), width / 2, height)
    val path = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(Offset(left, top), Size(width, height)),
                topLeft = CornerRadius(r),
                topRight = CornerRadius(r),
            )
        )
    }
    drawPath(path, color)
}

private fun DrawScope.drawMarker(at: Offset, color: Color, ring: Color) {
    drawCircle(ring, radius = 6.dp.toPx(), center = at)
    drawCircle(color, radius = 4.dp.toPx(), center = at)
}

private fun DrawScope.drawCentredText(m: TextMeasurer, text: String, style: TextStyle, centre: Float, top: Float) {
    val layout = m.measure(text, style)
    val x = (centre - layout.size.width / 2f).coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
    drawText(layout, topLeft = Offset(x, top))
}

/** Right-aligned against the plot's left edge and vertically centred on its line. */
private fun DrawScope.drawAxisText(m: TextMeasurer, text: String, style: TextStyle, right: Float, centre: Float) {
    val layout = m.measure(text, style)
    val y = (centre - layout.size.height / 2f).coerceIn(0f, (size.height - layout.size.height).coerceAtLeast(0f))
    drawText(layout, topLeft = Offset((right - layout.size.width - 6.dp.toPx()).coerceAtLeast(0f), y))
}

/** Draws only as many labels as fit without touching, always at even steps. */
private fun DrawScope.drawSpacedLabels(m: TextMeasurer, labels: List<String>, style: TextStyle, slot: Float, top: Float) {
    val layouts = labels.map { m.measure(it, style) }
    val widest = layouts.maxOf { it.size.width } + 8.dp.toPx()
    val every = kotlin.math.ceil(widest / slot).toInt().coerceAtLeast(1)
    layouts.forEachIndexed { i, layout ->
        if (i % every == 0) {
            val x = (slot * (i + 0.5f) - layout.size.width / 2f)
                .coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
            drawText(layout, topLeft = Offset(x, top))
        }
    }
}
