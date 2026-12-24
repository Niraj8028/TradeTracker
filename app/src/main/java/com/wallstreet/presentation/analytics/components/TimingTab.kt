package com.wallstreet.presentation.analytics.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wallstreet.core.util.formatHoldingTime
import com.wallstreet.domain.analytics.TimingAnalysis
import com.wallstreet.domain.model.insights.Insight
import com.wallstreet.presentation.components.InsightsCard
import java.util.Locale

@Composable
fun TimingTab(timing: TimingAnalysis, insights: List<Insight>) {
    if (timing.closedTrades == 0) {
        EmptyAnalysis(
            icon = Icons.Outlined.Schedule,
            title = "No closed trades yet",
            message = "Close a trade in this period to see which hours and days suit you best.",
        )
        return
    }
    AnalysisPage {
        InsightsCard(title = "Timing coaching", insights = insights, icon = Icons.Outlined.Schedule)

        AnalysisCard(
            title = "Hour of entry",
            subtitle = if (timing.timedTrades in 1 until timing.closedTrades)
                "From ${timing.timedTrades} trades with an entry time" else null,
        ) {
            if (timing.byHour.isEmpty()) {
                UnlockHint("Add the entry time when you log a trade to see which hours make you money.")
            } else {
                GroupBars(groups = timing.byHour)
            }
        }

        AnalysisCard(title = "Day of the week") {
            GroupBars(groups = timing.byWeekday)
        }

        AnalysisCard(
            title = "Time in the trade",
            help = "Compares how long you hold winners and losers. Holding losers much longer than winners usually " +
                "means waiting and hoping instead of taking the planned stop.",
        ) {
            if (timing.byHoldingTime.isEmpty()) {
                UnlockHint("Add both the entry and the exit time to see how long your best trades last.")
            } else {
                val win = timing.avgWinnerHold
                val loss = timing.avgLoserHold
                if (win != null || loss != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MiniStat("Winners held", win?.let { formatHoldingTime(it) } ?: "—", Modifier.weight(1f))
                        MiniStat("Losers held", loss?.let { formatHoldingTime(it) } ?: "—", Modifier.weight(1f))
                    }
                }
                timing.loserHoldRatio?.takeIf { it >= 1.5 }?.let {
                    UnlockHint("You hold losers ${String.format(Locale.US, "%.1f", it)} times as long as winners.")
                }
                GroupBars(groups = timing.byHoldingTime)
            }
        }
    }
}
