package com.wallstreet.presentation.analytics.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wallstreet.core.util.formatPnl
import com.wallstreet.domain.analytics.WhatIfOutcome
import com.wallstreet.domain.analytics.WhatIfRule
import com.wallstreet.domain.analytics.WhatIfSimulator
import com.wallstreet.domain.model.Trade
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.ui.theme.PrimaryBlue
import java.util.Locale
import kotlin.math.roundToInt

/** Replays the period's real trades with one or more rules switched on. */
@Composable
fun WhatIfTab(trades: List<Trade>, levers: List<WhatIfOutcome>) {
    if (levers.isEmpty()) {
        EmptyAnalysis(
            icon = Icons.Outlined.Tune,
            title = "Nothing to replay yet",
            message = "Once you have more closed trades, this finds the changes that would have helped you most: " +
                "a mistake to drop, a symbol to skip, or when to stop for the day.",
        )
        return
    }
    val currency = LocalCurrencySymbol.current
    var active by remember(levers) { mutableStateOf<Set<WhatIfRule>>(emptySet()) }
    val result = remember(trades, active) { WhatIfSimulator.simulate(trades, active) }

    AnalysisPage {
        AnalysisCard(
            title = "Replay your trades",
            subtitle = if (active.isEmpty()) "Switch on a rule below to see the difference"
            else "With ${active.size} ${if (active.size == 1) "rule" else "rules"} switched on",
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStat(
                    label = "What happened",
                    value = result.before.netPnl.formatPnl(currency),
                    modifier = Modifier.weight(1f),
                    valueColor = resultColor(result.before.netPnl),
                )
                MiniStat(
                    label = "With these rules",
                    value = result.after.netPnl.formatPnl(currency),
                    modifier = Modifier.weight(1f),
                    valueColor = resultColor(result.after.netPnl),
                )
            }
            if (active.isNotEmpty()) {
                MetricRow(
                    label = "Difference",
                    value = result.pnlChange.formatPnl(currency),
                    valueColor = resultColor(result.pnlChange),
                    meaning = when (result.skippedTrades) {
                        0 -> "Same trades, smaller losses"
                        1 -> "1 trade not taken"
                        else -> "${result.skippedTrades} trades not taken"
                    },
                )
                CardDivider()
                MetricRow(
                    label = "Win rate",
                    value = "${result.after.winRate.roundToInt()}%",
                    previous = "${result.before.winRate.roundToInt()}%",
                )
                MetricRow(
                    label = "Profit factor",
                    value = factor(result.after.profitFactor),
                    previous = factor(result.before.profitFactor),
                )
                MetricRow(
                    label = "Worst drawdown",
                    value = (-result.after.maxDrawdown).formatPnl(currency),
                    previous = (-result.before.maxDrawdown).formatPnl(currency),
                )
            }
        }

        AnalysisCard(
            title = "Changes that would have helped",
            subtitle = "Biggest improvement first",
            help = "Each line replays this period's trades with one rule. Rules overlap, so two together rarely add up to " +
                "the sum of both. Hindsight always finds something: pick one that makes sense to you, follow it for a " +
                "month and see if it holds.",
        ) {
            levers.forEach { lever ->
                LeverRow(
                    lever = lever,
                    active = lever.rule in active,
                    value = lever.pnlChange.formatPnl(currency),
                    onToggle = { on -> active = if (on) active + lever.rule else active - lever.rule },
                )
            }
            UnlockHint("This looks back at trades already made. It is not a promise about future results.")
        }
    }
}

private fun factor(value: Double?): String = value?.let { String.format(Locale.US, "%.2f", it) } ?: "—"

@Composable
private fun LeverRow(lever: WhatIfOutcome, active: Boolean, value: String, onToggle: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val outline = if (active) PrimaryBlue else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) PrimaryBlue.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, outline, shape)
            .toggleable(value = active, role = Role.Checkbox, onValueChange = onToggle)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (active) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (active) PrimaryBlue else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = lever.rule.label,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Affects ${lever.affectedTrades} trades",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(text = value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = resultColor(lever.pnlChange))
    }
}
