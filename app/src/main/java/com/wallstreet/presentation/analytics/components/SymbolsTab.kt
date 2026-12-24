package com.wallstreet.presentation.analytics.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wallstreet.core.util.formatPnl
import com.wallstreet.domain.analytics.GroupStat
import com.wallstreet.ui.theme.LocalCurrencySymbol

@Composable
fun SymbolsTab(symbols: List<GroupStat>) {
    if (symbols.isEmpty()) {
        EmptyAnalysis(
            icon = Icons.Outlined.Leaderboard,
            title = "No closed trades yet",
            message = "Close a trade in this period to compare the symbols you trade.",
        )
        return
    }
    val currency = LocalCurrencySymbol.current
    val winners = symbols.filter { it.netPnl > 0 }
    val losers = symbols.filter { it.netPnl < 0 }
    AnalysisPage {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val best = symbols.first()
            val worst = symbols.last()
            AnalysisCard(title = "Best", modifier = Modifier.weight(1f)) {
                MiniStat(best.label, best.netPnl.formatPnl(currency), Modifier.fillMaxWidth(), resultColor(best.netPnl))
            }
            AnalysisCard(title = "Worst", modifier = Modifier.weight(1f)) {
                MiniStat(worst.label, worst.netPnl.formatPnl(currency), Modifier.fillMaxWidth(), resultColor(worst.netPnl))
            }
        }
        if (losers.isNotEmpty() && winners.isNotEmpty()) {
            AnalysisCard(title = "Winners against losers") {
                MetricRow(
                    label = "${winners.size} profitable",
                    value = winners.sumOf { it.netPnl }.formatPnl(currency),
                    valueColor = resultColor(1.0),
                )
                MetricRow(
                    label = "${losers.size} losing",
                    value = losers.sumOf { it.netPnl }.formatPnl(currency),
                    valueColor = resultColor(-1.0),
                    meaning = "What you would have kept by not trading these",
                )
            }
        }
        AnalysisCard(title = "Every symbol", subtitle = "Most profitable first") {
            GroupBars(groups = symbols, initialRows = 15)
        }
    }
}
