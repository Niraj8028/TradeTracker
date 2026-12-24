package com.wallstreet.presentation.analytics.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wallstreet.core.util.formatMoney
import com.wallstreet.core.util.formatPnl
import com.wallstreet.domain.analytics.DeepAnalysis
import com.wallstreet.domain.analytics.DrawdownAnalysis
import com.wallstreet.domain.analytics.FutureProjection
import com.wallstreet.domain.analytics.RMultipleAnalysis
import com.wallstreet.domain.model.insights.Insight
import com.wallstreet.presentation.components.InsightsCard
import com.wallstreet.ui.theme.DangerRed
import com.wallstreet.ui.theme.LocalCurrencySymbol
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal fun Double.formatR(): String =
    (if (this >= 0) "+" else "") + String.format(Locale.US, "%.2f", this) + "R"

@Composable
fun RiskTab(deep: DeepAnalysis, insights: List<Insight>) {
    if (!deep.metrics.hasTrades) {
        EmptyAnalysis(
            icon = Icons.Outlined.Shield,
            title = "No closed trades yet",
            message = "Close a trade in this period to see how much you risk and what you get back for it.",
        )
        return
    }
    AnalysisPage {
        InsightsCard(title = "Risk coaching", insights = insights, icon = Icons.Outlined.Shield)
        RMultipleCard(deep.risk, deep.metrics.closedCount)
        DrawdownCard(deep.drawdown)
        ProjectionCard(deep.projection, deep.metrics.closedCount)
    }
}

@Composable
internal fun RMultipleCard(risk: RMultipleAnalysis?, closedTrades: Int) {
    val help = "R is the amount you planned to lose if your stop was hit. Making +2R means you earned twice what you " +
        "risked; -1R is a normal, planned loss. Judging trades in R shows whether you are paid for the risk, whatever " +
        "the position size was."
    if (risk == null) {
        AnalysisCard(title = "Reward for risk", help = help) {
            UnlockHint("Add a stop loss when you log a trade and this will show what you earn for every unit of risk.")
        }
        return
    }
    val currency = LocalCurrencySymbol.current
    AnalysisCard(
        title = "Reward for risk",
        subtitle = "${risk.measuredTrades} of $closedTrades closed trades had a stop",
        help = help,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("Average", risk.avgR.formatR(), Modifier.weight(1f), resultColor(risk.avgR))
            MiniStat("Total", risk.totalR.formatR(), Modifier.weight(1f), resultColor(risk.totalR))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("Average winner", risk.avgWinR?.formatR() ?: "—", Modifier.weight(1f))
            MiniStat("Average loser", risk.avgLossR?.formatR() ?: "—", Modifier.weight(1f))
        }
        val columns = remember(risk) {
            risk.bins.map { HistogramColumn(it.label, it.label, it.count, it.isLoss) }
        }
        HistogramChart(columns = columns, description = "Number of trades by result in units of risk")

        risk.plannedRewardRisk?.let { planned ->
            CardDivider()
            MetricRow(
                label = "Planned vs achieved",
                value = "${String.format(Locale.US, "%.1f", planned)}R",
                meaning = risk.avgWinR?.let {
                    "Your targets aim for this. Your winners actually bring in ${String.format(Locale.US, "%.1f", it)}R"
                } ?: "Average target compared with the stop",
            )
        }
        CardDivider()
        if (risk.overrunCount == 0) {
            MetricRow(
                label = "Stops respected",
                value = "All",
                meaning = "No trade lost much more than you planned",
            )
        } else {
            MetricRow(
                label = "Stops overrun",
                value = "${risk.overrunCount}×",
                valueColor = DangerRed,
                meaning = "Going past the planned stop cost an extra ${risk.overrunCost.formatMoney(currency)}",
            )
        }
    }
}

@Composable
private fun DrawdownCard(drawdown: DrawdownAnalysis) {
    if (drawdown.points.size < 2) return
    val currency = LocalCurrencySymbol.current
    val dates = remember { DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH) }
    AnalysisCard(
        title = "Growth and drawdown",
        subtitle = if (drawdown.current > 0) "You are ${drawdown.current.formatMoney(currency)} below your best point"
        else "You are at your best point",
        help = "The top line adds up your results trade by trade. The red area underneath shows how far you were below " +
            "your highest point at that moment. Shallow, short dips are what a steady system looks like.",
    ) {
        EquityDrawdownChart(points = drawdown.points)
        drawdown.worstEpisodes.forEachIndexed { index, dip ->
            CardDivider()
            val days = dip.totalDays(LocalDate.now())
            MetricRow(
                label = if (index == 0) "Deepest dip" else "Dip ${index + 1}",
                value = (-dip.depth).formatPnl(currency),
                valueColor = DangerRed,
                meaning = "From ${dip.start.format(dates)} over ${dip.tradesToTrough} " +
                    (if (dip.tradesToTrough == 1) "trade" else "trades") +
                    if (dip.recovered == null) ". Not recovered yet" else ". Recovered in ${daysText(days)}",
            )
        }
    }
}

private fun daysText(days: Long): String = when (days) {
    0L -> "the same day"
    1L -> "1 day"
    else -> "$days days"
}

@Composable
private fun ProjectionCard(projection: FutureProjection?, closedTrades: Int) {
    val help = "We take your own past results, shuffle them at random 2,000 times and see where the next 100 trades " +
        "could end up. The line is the middle outcome; the shaded band holds 8 out of 10 of them. It assumes you keep " +
        "trading exactly the same way in the same conditions, so treat it as a feel for luck, not a prediction."
    if (projection == null) {
        AnalysisCard(title = "The next 100 trades", help = help) {
            UnlockHint("Needs ${FutureProjection.MIN_TRADES} closed trades in this period. You have $closedTrades.")
        }
        return
    }
    val currency = LocalCurrencySymbol.current
    AnalysisCard(
        title = "The next ${projection.horizon} trades",
        subtitle = "If you keep trading the way you did in this period",
        help = help,
    ) {
        ProjectionChart(points = projection.points)
        MetricRow(
            label = "Chance of ending with a loss",
            value = when {
                projection.lossChance < 1.0 -> "Under 1%"
                projection.lossChance > 99.0 -> "Over 99%"
                else -> "${projection.lossChance.roundToInt()}%"
            },
            valueColor = if (projection.lossChance >= 50) DangerRed else MaterialTheme.colorScheme.onSurface,
        )
        CardDivider()
        MetricRow(
            label = "Drawdown to expect",
            value = projection.typicalDrawdown.formatMoney(currency),
            meaning = "And 1 time in 20, more than ${projection.badDrawdown.formatMoney(currency)}",
        )
        CardDivider()
        MetricRow(
            label = "Losing streak to expect",
            value = "${projection.typicalLossStreak} in a row",
            meaning = "A run like this is normal for your win rate, not a sign that something broke",
        )
    }
}
