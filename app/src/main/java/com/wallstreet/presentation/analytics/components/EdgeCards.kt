package com.wallstreet.presentation.analytics.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wallstreet.core.util.formatPnl
import com.wallstreet.domain.analytics.ConditionFit
import com.wallstreet.domain.analytics.EdgeCheck
import com.wallstreet.domain.analytics.EdgeVerdict
import com.wallstreet.domain.analytics.GroupStat
import com.wallstreet.ui.theme.DangerRed
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.ui.theme.PrimaryBlue
import com.wallstreet.ui.theme.SuccessGreen
import com.wallstreet.ui.theme.WarningOrange
import kotlin.math.roundToInt

/** Answers "is this skill or luck?" with the range the true average trade is likely to be in. */
@Composable
internal fun EdgeCard(edge: EdgeCheck?, title: String = "Skill or luck?") {
    if (edge == null) return
    val currency = LocalCurrencySymbol.current
    val low = edge.low.formatPnl(currency)
    val high = edge.high.formatPnl(currency)
    val color = when (edge.verdict) {
        EdgeVerdict.MAKING_MONEY -> SuccessGreen
        EdgeVerdict.LOSING_MONEY -> DangerRed
        EdgeVerdict.UNCLEAR -> WarningOrange
        EdgeVerdict.TOO_EARLY -> PrimaryBlue
    }
    AnalysisCard(
        title = title,
        help = "Your average result so far is only a sample. The bar shows where your true average trade probably " +
            "is, based on how much your results vary. If the bar crosses zero, luck alone could explain the result. " +
            "It assumes you keep trading the same way, and it can't see a rare, very big loss that hasn't happened yet.",
    ) {
        Text(
            text = when (edge.verdict) {
                EdgeVerdict.MAKING_MONEY -> "This looks like a real edge"
                EdgeVerdict.LOSING_MONEY -> "Losing money, and probably not from bad luck"
                EdgeVerdict.UNCLEAR -> "Could still be luck"
                EdgeVerdict.TOO_EARLY -> "Too early to tell"
            },
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (edge.verdict == EdgeVerdict.TOO_EARLY) {
            val needed = edge.moreTradesNeeded ?: 0
            UnlockHint(
                "You need at least ${EdgeCheck.MIN_TRADES} closed trades for a first answer. " +
                    "$needed more to go."
            )
        } else {
            RangeBar(edge.low, edge.average, edge.high, color, "Likely between $low and $high a trade")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStat("Average so far", edge.average.formatPnl(currency), Modifier.weight(1f))
                MiniStat("Likely at least", low, Modifier.weight(1f))
                MiniStat("At most", high, Modifier.weight(1f))
            }
            Text(
                text = when (edge.verdict) {
                    EdgeVerdict.MAKING_MONEY ->
                        "Over ${edge.trades} trades the whole likely range is above zero. Keep doing what you're doing."
                    EdgeVerdict.LOSING_MONEY ->
                        "Over ${edge.trades} trades the whole likely range is below zero. Trade smaller or stop until something changes."
                    else -> edge.moreTradesNeeded?.let {
                        "${edge.trades} trades aren't enough to be sure. About $it more like these would settle it. Keep your size small until then."
                    } ?: "Wins and losses nearly cancel out over ${edge.trades} trades. More of the same won't change much."
                },
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Low to high as a bar with the average as a dot, on a scale that always shows zero. */
@Composable
private fun RangeBar(low: Double, average: Double, high: Double, color: Color, description: String) {
    val axis = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val ring = MaterialTheme.colorScheme.surfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .semantics { contentDescription = description }
        ) {
            val from = minOf(low, 0.0)
            val to = maxOf(high, 0.0)
            val span = (to - from).takeIf { it > 0.0 } ?: return@Canvas
            val pad = 8.dp.toPx()
            fun x(value: Double) = pad + ((value - from) / span * (size.width - 2 * pad)).toFloat()
            val middle = size.height / 2
            val thick = 8.dp.toPx()
            drawRoundRect(track, Offset(0f, middle - thick / 2), Size(size.width, thick), CornerRadius(thick / 2))
            drawRoundRect(
                color.copy(alpha = 0.45f), Offset(x(low), middle - thick / 2),
                Size((x(high) - x(low)).coerceAtLeast(1f), thick), CornerRadius(thick / 2),
            )
            drawLine(axis, Offset(x(0.0), 2.dp.toPx()), Offset(x(0.0), size.height - 2.dp.toPx()), 1.5.dp.toPx())
            drawCircle(ring, 8.dp.toPx(), Offset(x(average), middle))
            drawCircle(color, 6.dp.toPx(), Offset(x(average), middle))
        }
        Text(
            text = "The upright line is zero, the dot is your average",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** When a strategy did well and when it didn't, by the average result per trade. */
@Composable
internal fun ConditionFitCard(fit: ConditionFit, closedTrades: Int) {
    AnalysisCard(
        title = "When it works",
        subtitle = "Average result per trade",
        help = "Compares days, hours, direction, market trend and symbols, and only counts groups with at least " +
            "${GroupStat.MIN_RELIABLE_TRADES} trades. Treat it as a place to look closer, not as proof.",
    ) {
        if (fit.isEmpty) {
            UnlockHint(
                if (closedTrades < 2 * GroupStat.MIN_RELIABLE_TRADES) {
                    "Log more trades with this strategy to see which days, hours and markets suit it."
                } else {
                    "No day, hour or market stands out yet. Adding the entry time and the market trend to your trades helps."
                }
            )
            return@AnalysisCard
        }
        ConditionList("Best", fit.best)
        if (fit.best.isNotEmpty() && fit.worst.isNotEmpty()) CardDivider()
        ConditionList("Worst", fit.worst)
    }
}

@Composable
private fun ConditionList(title: String, groups: List<GroupStat>) {
    if (groups.isEmpty()) return
    val currency = LocalCurrencySymbol.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        groups.forEach { group ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = group.label,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${group.count} trades · ${group.winRate.roundToInt()}% won",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = group.avgPnl.formatPnl(currency),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = resultColor(group.avgPnl),
                    maxLines = 1,
                )
            }
        }
    }
}
