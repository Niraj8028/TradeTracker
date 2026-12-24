package com.wallstreet.presentation.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wallstreet.core.util.HapticStyle
import com.wallstreet.core.util.formatMoney
import com.wallstreet.core.util.formatPnl
import com.wallstreet.core.util.hapticClickable
import com.wallstreet.domain.analytics.DayState
import com.wallstreet.domain.analytics.TodayStatus
import com.wallstreet.domain.model.TradingPlan
import com.wallstreet.presentation.analytics.components.Meter
import com.wallstreet.presentation.analytics.components.resultColor
import com.wallstreet.ui.theme.DangerRed
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.ui.theme.PrimaryBlue
import com.wallstreet.ui.theme.WarningOrange

/** Today against the trader's own limits: how much room is left before it's time to stop. */
@Composable
fun TodayCard(today: TodayStatus, plan: TradingPlan, onEditPlan: () -> Unit) {
    val currency = LocalCurrencySymbol.current
    val shape = RoundedCornerShape(16.dp)
    val accent: Color? = when (today.state) {
        DayState.STOP -> DangerRed
        DayState.NEAR_LIMIT -> WarningOrange
        DayState.CLEAR -> null
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, accent ?: MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), shape)
            .hapticClickable(HapticStyle.Light) { onEditPlan() }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = when (today.state) {
                        DayState.STOP -> "Time to stop for today"
                        DayState.NEAR_LIMIT -> "Close to today's limit"
                        DayState.CLEAR -> "Today"
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = when {
                        plan.isEmpty -> "Set a daily limit and we'll tell you when to stop"
                        today.totalTrades == 0 -> "No trades logged yet"
                        today.totalTrades == 1 -> "1 trade logged"
                        else -> "${today.totalTrades} trades logged"
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (plan.isEmpty) {
                Text("Set limits", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = PrimaryBlue)
            } else if (today.closedTrades > 0) {
                Text(
                    text = today.netPnl.formatPnl(currency),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = resultColor(today.netPnl),
                )
            }
        }

        val lossLimit = plan.maxDailyLoss
        val lossRoom = today.lossRoomLeft
        if (lossLimit != null && lossRoom != null) {
            LimitMeter(
                label = if (lossRoom > 0) "${lossRoom.formatMoney(currency)} left before your loss limit" else "Loss limit reached",
                used = ((lossLimit - lossRoom) / lossLimit).toFloat(),
            )
        }
        val tradeLimit = plan.maxTradesPerDay
        val tradesLeft = today.tradesLeft
        if (tradeLimit != null && tradesLeft != null) {
            LimitMeter(
                label = if (tradesLeft > 0) "$tradesLeft of $tradeLimit trades left" else "Trade limit reached",
                used = today.totalTrades.toFloat() / tradeLimit,
            )
        }
    }
}

@Composable
private fun LimitMeter(label: String, used: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
        Meter(
            fraction = used,
            color = when {
                used >= 1f -> DangerRed
                used >= 0.75f -> WarningOrange
                else -> PrimaryBlue
            },
        )
    }
}
