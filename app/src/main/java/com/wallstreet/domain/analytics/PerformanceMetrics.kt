package com.wallstreet.domain.analytics

import com.wallstreet.core.util.TradeMath
import com.wallstreet.core.util.rMultiple
import com.wallstreet.core.util.toLocalDate
import com.wallstreet.domain.model.Trade
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Everything worth knowing about a set of trades as plain numbers. Money values are net of fees.
 * A `null` means "can't be worked out from this data", which the UI shows as a dash: it is never
 * the same thing as zero.
 */
data class PerformanceMetrics(
    val closedCount: Int,
    val openCount: Int,
    val wins: Int,
    val losses: Int,
    val breakevens: Int,

    val netPnl: Double,
    val fees: Double,
    val grossProfit: Double,
    val grossLoss: Double,

    /** 0..100 */
    val winRate: Double,
    /** 95% confidence range for the true win rate, 0..100. Wide when there are few trades. */
    val winRateLow: Double,
    val winRateHigh: Double,
    /** Win rate at which the current average win and loss would exactly cancel out, 0..100. */
    val breakEvenWinRate: Double?,

    val avgWin: Double,
    val avgLoss: Double,
    /** Average win divided by average loss. */
    val payoffRatio: Double?,
    val profitFactor: Double?,
    val expectancy: Double,
    val expectancyR: Double?,
    val medianPnl: Double,
    val stdDev: Double,

    val bestTrade: Trade?,
    val worstTrade: Trade?,
    val longestWinStreak: Int,
    val longestLossStreak: Int,
    /** Positive while winning, negative while losing. */
    val currentStreak: Int,

    val maxDrawdown: Double,
    /** Net profit divided by the deepest drawdown: how well the pain was paid for. */
    val recoveryFactor: Double?,
    /** System Quality Number: average result over its variability, scaled by sample size. */
    val sqn: Double?,

    val tradingDays: Int,
    val greenDays: Int,
    val redDays: Int,
    val avgTradesPerDay: Double,
    val avgGreenDay: Double,
    val avgRedDay: Double,
    val bestDayPnl: Double,
    val worstDayPnl: Double,
    /** Share of gross profit that came from the single best trade, 0..100. */
    val bestTradeShare: Double?,
) {
    val hasTrades: Boolean get() = closedCount > 0

    /** Percentage points between the actual win rate and the one needed to break even. */
    val winRateMargin: Double? get() = breakEvenWinRate?.let { winRate - it }

    companion object {
        /** SQN is meaningless on a handful of trades; 30 is the usual minimum. */
        const val MIN_SQN_TRADES = 30
        /** Van Tharp caps the sample at 100 so a big sample alone can't inflate the score. */
        private const val SQN_SAMPLE_CAP = 100

        fun of(trades: List<Trade>): PerformanceMetrics {
            val closed = trades.closedInOrder()
            val pnls = closed.map { it.net }
            val wins = pnls.count { it > 0.0 }
            val losses = pnls.count { it < 0.0 }
            val n = pnls.size

            val net = pnls.sum()
            val grossProfit = TradeMath.grossProfit(closed)
            val avgWin = TradeMath.avgWin(closed)
            val avgLoss = TradeMath.avgLoss(closed)
            val payoff = if (avgWin > 0.0 && avgLoss > 0.0) avgWin / avgLoss else null
            val expectancy = if (n == 0) 0.0 else net / n
            val stdDev = sampleStdDev(pnls)
            val maxDrawdown = TradeMath.maxDrawdown(closed).amount
            val (low, high) = wilsonInterval(wins, n)

            val days = closed.groupBy { it.toLocalDate() }.mapValues { (_, t) -> t.sumOf { it.net } }
            val green = days.values.filter { it > 0.0 }
            val red = days.values.filter { it < 0.0 }
            val rs = closed.mapNotNull { it.rMultiple }

            return PerformanceMetrics(
                closedCount = n,
                openCount = trades.size - n,
                wins = wins,
                losses = losses,
                breakevens = n - wins - losses,
                netPnl = net,
                fees = closed.sumOf { it.fees },
                grossProfit = grossProfit,
                grossLoss = TradeMath.grossLoss(closed),
                winRate = if (n == 0) 0.0 else wins * 100.0 / n,
                winRateLow = low,
                winRateHigh = high,
                breakEvenWinRate = payoff?.let { 100.0 / (1.0 + it) },
                avgWin = avgWin,
                avgLoss = avgLoss,
                payoffRatio = payoff,
                profitFactor = TradeMath.profitFactor(closed),
                expectancy = expectancy,
                expectancyR = if (rs.isEmpty()) null else rs.average(),
                medianPnl = median(pnls),
                stdDev = stdDev,
                bestTrade = closed.maxByOrNull { it.net }?.takeIf { it.net > 0.0 },
                worstTrade = closed.minByOrNull { it.net }?.takeIf { it.net < 0.0 },
                longestWinStreak = TradeMath.winStreak(closed),
                longestLossStreak = TradeMath.lossStreak(closed),
                currentStreak = TradeMath.currentStreak(closed),
                maxDrawdown = maxDrawdown,
                recoveryFactor = if (maxDrawdown > 0.0) net / maxDrawdown else null,
                sqn = if (n >= MIN_SQN_TRADES && stdDev > 0.0) {
                    expectancy / stdDev * sqrt(minOf(n, SQN_SAMPLE_CAP).toDouble())
                } else null,
                tradingDays = days.size,
                greenDays = green.size,
                redDays = red.size,
                avgTradesPerDay = if (days.isEmpty()) 0.0 else n.toDouble() / days.size,
                avgGreenDay = if (green.isEmpty()) 0.0 else green.average(),
                avgRedDay = if (red.isEmpty()) 0.0 else abs(red.average()),
                bestDayPnl = days.values.maxOrNull() ?: 0.0,
                worstDayPnl = days.values.minOrNull() ?: 0.0,
                bestTradeShare = if (grossProfit > 0.0) pnls.max() / grossProfit * 100.0 else null,
            )
        }
    }
}
