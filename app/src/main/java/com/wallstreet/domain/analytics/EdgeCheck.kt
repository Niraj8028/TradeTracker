package com.wallstreet.domain.analytics

import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeType
import com.wallstreet.domain.model.TrendDirection
import com.wallstreet.core.util.toDayOfWeek
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

enum class EdgeVerdict { TOO_EARLY, MAKING_MONEY, UNCLEAR, LOSING_MONEY }

/**
 * Whether the average result could just be luck. [low]..[high] is the 95% range for the true
 * average trade; a range that includes zero means the trades so far don't settle it.
 */
data class EdgeCheck(
    val trades: Int,
    val average: Double,
    val low: Double,
    val high: Double,
    val verdict: EdgeVerdict,
    /** Roughly how many more trades like these would settle it; `null` when settled or out of reach. */
    val moreTradesNeeded: Int?,
) {
    companion object {
        const val MIN_TRADES = 20
        private const val Z = 1.96
        /** Beyond this the honest answer is "no visible edge", not "keep going". */
        private const val MAX_NEEDED = 500

        /** `null` with fewer than two closed trades: there is no spread to measure. */
        fun of(trades: List<Trade>): EdgeCheck? {
            val pnls = trades.mapNotNull { it.profitLoss }
            val n = pnls.size
            if (n < 2) return null
            val average = pnls.average()
            val deviation = sampleStdDev(pnls)
            val margin = Z * deviation / sqrt(n.toDouble())
            val low = average - margin
            val high = average + margin
            val verdict = when {
                n < MIN_TRADES -> EdgeVerdict.TOO_EARLY
                low > 0.0 -> EdgeVerdict.MAKING_MONEY
                high < 0.0 -> EdgeVerdict.LOSING_MONEY
                else -> EdgeVerdict.UNCLEAR
            }
            val needed = when (verdict) {
                EdgeVerdict.TOO_EARLY -> MIN_TRADES - n
                EdgeVerdict.UNCLEAR -> {
                    val total = if (average == 0.0) Double.MAX_VALUE else (Z * deviation / abs(average)).let { it * it }
                    (total - n).takeIf { it <= MAX_NEEDED }?.let { ceil(it).toInt().coerceAtLeast(1) }
                }
                else -> null
            }
            return EdgeCheck(n, average, low, high, verdict, needed)
        }
    }
}

/** The market conditions a set of trades did best and worst in. */
data class ConditionFit(
    /** Best average result first; only conditions that made money. */
    val best: List<GroupStat>,
    /** Worst average result first; only conditions that lost money. */
    val worst: List<GroupStat>,
) {
    val isEmpty: Boolean get() = best.isEmpty() && worst.isEmpty()

    companion object {
        private const val LIMIT = 3

        fun of(trades: List<Trade>): ConditionFit {
            val closed = trades.closedInOrder()
            val timing = TimingAnalysis.of(trades)

            val weekdays = DayOfWeek.entries.map { day ->
                GroupStat.of("${day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}s", closed.filter { it.toDayOfWeek() == day })
            }
            val hours = timing.byHour.map { it.copy(label = "Entered at ${it.label}") }
            val directions = listOf(
                GroupStat.of("Long trades", closed.filter { it.tradeType == TradeType.LONG }),
                GroupStat.of("Short trades", closed.filter { it.tradeType == TradeType.SHORT }),
            )
            val trends = listOf(
                GroupStat.of("Market going up", closed.filter { it.trendDirection == TrendDirection.UP }),
                GroupStat.of("Market going down", closed.filter { it.trendDirection == TrendDirection.DOWN }),
                GroupStat.of("Market going sideways", closed.filter { it.trendDirection == TrendDirection.SIDEWAYS }),
            )
            val symbols = closed.filter { it.symbol.isNotBlank() }.groupBy { it.symbol }.map { (s, g) -> GroupStat.of(s, g) }

            val usable = listOf(weekdays, hours, directions, trends, symbols)
                // One lone group in a category is just the total under another name.
                .filter { groups -> groups.count { it.count > 0 } >= 2 }
                .flatten()
                .filter { it.isReliable }
            return ConditionFit(
                best = usable.filter { it.netPnl > 0.0 }.sortedByDescending { it.avgPnl }.take(LIMIT),
                worst = usable.filter { it.netPnl < 0.0 }.sortedBy { it.avgPnl }.take(LIMIT),
            )
        }
    }
}
