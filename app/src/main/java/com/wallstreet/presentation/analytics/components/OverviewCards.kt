package com.wallstreet.presentation.analytics.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wallstreet.core.util.formatAxisMoney
import com.wallstreet.core.util.formatMoney
import com.wallstreet.core.util.formatPnl
import com.wallstreet.domain.analytics.CoachScore
import com.wallstreet.domain.analytics.PerformanceMetrics
import com.wallstreet.domain.analytics.PnlBin
import com.wallstreet.domain.analytics.TimingAnalysis
import com.wallstreet.ui.theme.DangerRed
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.ui.theme.PrimaryBlue
import com.wallstreet.ui.theme.SuccessGreen
import com.wallstreet.ui.theme.WarningOrange
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private fun ratio(value: Double?): String = value?.let { String.format(Locale.US, "%.2f", it) } ?: "—"
private fun wholePercent(value: Double): String = "${value.roundToInt()}%"

private fun scoreColor(score: Int): Color = when {
    score >= 60 -> SuccessGreen
    score >= 40 -> WarningOrange
    else -> DangerRed
}

@Composable
internal fun CoachScoreCard(score: CoachScore?, previous: CoachScore?, closedTrades: Int) {
    val help = "A mark out of 100 for how you trade, not only how much you made. It blends your edge (30%), " +
        "how deep your drawdowns go (20%), discipline (20%), risk planning (15%) and consistency (15%). " +
        "It's a guide for spotting what to work on, not a forecast."
    if (score == null) {
        val missing = CoachScore.MIN_TRADES - closedTrades
        AnalysisCard(title = "TradeCoach score", help = help) {
            UnlockHint("Close $missing more ${if (missing == 1) "trade" else "trades"} in this period to see your score.")
        }
        return
    }
    AnalysisCard(title = "TradeCoach score", help = help) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "${score.total}",
                fontSize = 48.sp,
                lineHeight = 48.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = score.verdict,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = scoreColor(score.total),
                )
                val change = previous?.let { score.total - it.total }
                Text(
                    text = when {
                        change == null -> "out of 100"
                        change == 0 -> "Same as last period"
                        else -> "${if (change > 0) "Up" else "Down"} ${abs(change)} from last period"
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        score.lines.forEach { line ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = line.part.label,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${line.score}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Meter(fraction = line.score / 100f, color = scoreColor(line.score))
                Text(text = line.reason, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        CardDivider()
        Text(
            text = "Work on this first: ${score.weakest.part.label.lowercase()}.",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
internal fun Meter(fraction: Float, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(color.copy(alpha = 0.18f))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
    }
}

/** The numbers professionals quote, each with what it means for this trader. */
@Composable
internal fun KeyNumbersCard(m: PerformanceMetrics, previous: PerformanceMetrics?) {
    val currency = LocalCurrencySymbol.current
    AnalysisCard(
        title = "Key numbers",
        subtitle = if (previous == null) null else "Compared with the period before",
    ) {
        MetricRow(
            label = "Average per trade",
            value = m.expectancy.formatPnl(currency),
            valueColor = resultColor(m.expectancy),
            meaning = "What one trade is worth on average (expectancy)",
            previous = previous?.expectancy?.formatPnl(currency),
        )
        CardDivider()
        MetricRow(
            label = "Win rate needed",
            value = m.breakEvenWinRate?.let { wholePercent(it) } ?: "—",
            meaning = m.winRateMargin?.let { margin ->
                if (margin >= 0) "You win ${wholePercent(m.winRate)}, so you are ${margin.roundToInt()} points clear of break-even"
                else "You win ${wholePercent(m.winRate)}, which is ${(-margin).roundToInt()} points short of break-even"
            } ?: "Needs at least one win and one loss",
            valueColor = m.winRateMargin?.let { resultColor(it) } ?: MaterialTheme.colorScheme.onSurface,
        )
        CardDivider()
        MetricRow(
            label = "Win size vs loss size",
            value = m.payoffRatio?.let { "${ratio(it)}x" } ?: "—",
            meaning = "Average win ${m.avgWin.formatMoney(currency)}, average loss ${m.avgLoss.formatMoney(currency)}",
            previous = previous?.payoffRatio?.let { "${ratio(it)}x" },
        )
        CardDivider()
        MetricRow(
            label = "Worst drawdown",
            value = if (m.maxDrawdown > 0) (-m.maxDrawdown).formatPnl(currency) else "None",
            valueColor = if (m.maxDrawdown > 0) DangerRed else MaterialTheme.colorScheme.onSurface,
            meaning = m.recoveryFactor?.let {
                if (it > 0) "Your profit is ${ratio(it)} times this dip" else "Not yet earned back"
            } ?: "Largest fall from a high point",
            previous = previous?.maxDrawdown?.takeIf { it > 0 }?.let { (-it).formatPnl(currency) },
        )
        CardDivider()
        MetricRow(
            label = "Winning days",
            value = "${m.greenDays} of ${m.tradingDays}",
            meaning = "Average green day ${m.avgGreenDay.formatPnl(currency)}, red day ${(-m.avgRedDay).formatPnl(currency)}",
        )
        CardDivider()
        MetricRow(
            label = "Longest streaks",
            value = "${m.longestWinStreak}W · ${m.longestLossStreak}L",
            meaning = when {
                m.currentStreak > 1 -> "You're on ${m.currentStreak} wins in a row now"
                m.currentStreak < -1 -> "You're on ${-m.currentStreak} losses in a row now"
                else -> "Wins and losses in a row"
            },
        )
        if (m.fees > 0) {
            CardDivider()
            MetricRow(
                label = "Fees paid",
                value = m.fees.formatMoney(currency),
                meaning = "Already taken off every result shown here",
                previous = previous?.fees?.formatMoney(currency),
            )
        }
        m.sqn?.let { sqn ->
            CardDivider()
            MetricRow(
                label = "System quality (SQN)",
                value = ratio(sqn),
                meaning = when {
                    sqn >= 3.0 -> "Excellent: steady results for their size"
                    sqn >= 2.0 -> "Good: results are fairly steady"
                    sqn >= 1.0 -> "Below average: results swing a lot"
                    sqn > 0.0 -> "Weak: hard to tell from luck"
                    else -> "Losing on average"
                },
                previous = previous?.sqn?.let { ratio(it) },
            )
        }
        if (m.closedCount in 1 until 100) {
            CardDivider()
            UnlockHint(
                "With ${m.closedCount} ${if (m.closedCount == 1) "trade" else "trades"}, your true win rate could be anywhere from " +
                    "${wholePercent(m.winRateLow)} to ${wholePercent(m.winRateHigh)}. More trades will narrow that."
            )
        }
    }
}

@Composable
internal fun DistributionCard(bins: List<PnlBin>) {
    if (bins.isEmpty()) return
    val currency = LocalCurrencySymbol.current
    val columns = remember(bins, currency) {
        bins.mapIndexed { i, bin ->
            val from = bin.from.formatAxisMoney(currency)
            val to = bin.to.formatAxisMoney(currency)
            HistogramColumn(
                name = when (i) {
                    0 -> if (bins.size > 1 && bin.isLoss) "$to or worse" else "$from to $to"
                    bins.lastIndex -> if (bin.isLoss) "$from to $to" else "$from or better"
                    else -> "$from to $to"
                },
                axisLabel = from,
                count = bin.count,
                isLoss = bin.isLoss,
            )
        }
    }
    AnalysisCard(
        title = "Spread of results",
        subtitle = "How many trades ended in each range",
        help = "A healthy shape has losses bunched close to zero and winners stretching out to the right. A long tail " +
            "on the left means a few big losses are undoing many small wins.",
    ) {
        HistogramChart(columns = columns, description = "Number of trades by size of profit or loss")
    }
}

@Composable
internal fun MonthlyCard(timing: TimingAnalysis) {
    if (timing.byMonth.size < 2) return
    AnalysisCard(title = "Month by month", subtitle = "Newest first") {
        GroupBars(groups = timing.byMonth.map { it.stat }, initialRows = 6)
    }
}
