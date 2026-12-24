package com.wallstreet.domain.analytics

import com.wallstreet.core.util.riskAmount
import com.wallstreet.core.util.toLocalDate
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradingPlan
import java.time.LocalDate

enum class DayState { CLEAR, NEAR_LIMIT, STOP }

/** Where today stands against the plan. */
data class TodayStatus(
    val netPnl: Double,
    val closedTrades: Int,
    val totalTrades: Int,
    /** Money left before the daily loss limit, never below zero. `null` without a limit. */
    val lossRoomLeft: Double?,
    /** Trades left today, never below zero. `null` without a limit. */
    val tradesLeft: Int?,
    val state: DayState,
) {
    companion object {
        private const val NEAR_FRACTION = 0.75

        fun of(trades: List<Trade>, plan: TradingPlan, today: LocalDate): TodayStatus {
            val todays = trades.filter { it.toLocalDate() == today }
            val pnl = todays.sumOf { it.profitLoss ?: 0.0 }
            val lossLimit = plan.maxDailyLoss?.takeIf { it > 0.0 }
            val tradeLimit = plan.maxTradesPerDay?.takeIf { it > 0 }
            val lost = maxOf(-pnl, 0.0)

            val lossHit = lossLimit != null && lost >= lossLimit
            val tradesHit = tradeLimit != null && todays.size >= tradeLimit
            val lossNear = lossLimit != null && lost >= lossLimit * NEAR_FRACTION
            val tradesNear = tradeLimit != null && tradeLimit > 1 && todays.size == tradeLimit - 1

            return TodayStatus(
                netPnl = pnl,
                closedTrades = todays.count { it.profitLoss != null },
                totalTrades = todays.size,
                lossRoomLeft = lossLimit?.let { maxOf(it - lost, 0.0) },
                tradesLeft = tradeLimit?.let { maxOf(it - todays.size, 0) },
                state = when {
                    lossHit || tradesHit -> DayState.STOP
                    lossNear || tradesNear -> DayState.NEAR_LIMIT
                    else -> DayState.CLEAR
                },
            )
        }
    }
}

/** How well the plan was kept over a period, and what breaking it cost. */
data class PlanAdherence(
    val tradingDays: Int,
    /** Days with no limit broken. */
    val cleanDays: Int,
    val daysOverLossLimit: Int,
    val daysOverTradeLimit: Int,
    /** Trades whose planned stop risked more than the plan allows. */
    val oversizedTrades: Int,
    /** Trades taken after a daily limit had already been reached. */
    val tradesAfterLimit: Int,
    /** Combined result of those trades: negative is money the plan would have saved. */
    val pnlAfterLimit: Double,
) {
    val adherence: Double get() = if (tradingDays == 0) 0.0 else cleanDays * 100.0 / tradingDays

    companion object {
        /** `null` when the plan sets nothing that can be checked. */
        fun of(trades: List<Trade>, plan: TradingPlan): PlanAdherence? {
            val lossLimit = plan.maxDailyLoss?.takeIf { it > 0.0 }
            val tradeLimit = plan.maxTradesPerDay?.takeIf { it > 0 }
            val riskLimit = plan.riskPerTrade?.takeIf { it > 0.0 }
            if (lossLimit == null && tradeLimit == null && riskLimit == null) return null

            var clean = 0
            var overLoss = 0
            var overCount = 0
            var oversized = 0
            var after = 0
            var pnlAfter = 0.0

            val days = trades.closedInOrder().groupBy { it.toLocalDate() }
            days.values.forEach { day ->
                var pnl = 0.0
                var brokeLoss = false
                var brokeCount = false
                var dayOversized = 0
                day.forEachIndexed { index, trade ->
                    val overCountNow = tradeLimit != null && index >= tradeLimit
                    // Hitting the limit isn't a breach; carrying on trading afterwards is.
                    val overLossNow = lossLimit != null && pnl <= -lossLimit
                    if (overCountNow || overLossNow) {
                        after++
                        pnlAfter += trade.net
                    }
                    brokeCount = brokeCount || overCountNow
                    brokeLoss = brokeLoss || overLossNow
                    // Half a percent of slack so rounding a position size isn't called a breach.
                    val risk = trade.riskAmount
                    if (riskLimit != null && risk != null && risk > riskLimit * 1.005) dayOversized++
                    pnl += trade.net
                }
                if (brokeLoss) overLoss++
                if (brokeCount) overCount++
                oversized += dayOversized
                if (!brokeLoss && !brokeCount && dayOversized == 0) clean++
            }

            return PlanAdherence(
                tradingDays = days.size,
                cleanDays = clean,
                daysOverLossLimit = overLoss,
                daysOverTradeLimit = overCount,
                oversizedTrades = oversized,
                tradesAfterLimit = after,
                pnlAfterLimit = pnlAfter,
            )
        }
    }
}
