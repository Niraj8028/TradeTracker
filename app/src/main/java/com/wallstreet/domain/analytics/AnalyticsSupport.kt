package com.wallstreet.domain.analytics

import com.wallstreet.core.util.TradeMath
import com.wallstreet.domain.model.Trade
import kotlin.math.sqrt

/** Realised net result. Only call on closed trades. */
internal val Trade.net: Double get() = profitLoss ?: 0.0

/**
 * Closed trades, oldest first. Trades logged against the same moment (a bare date) fall back to
 * the order they were logged in, then to id, so the same data always gives the same answer.
 */
internal fun List<Trade>.closedInOrder(): List<Trade> =
    filter { it.profitLoss != null }
        .sortedWith(compareBy({ it.tradeDate }, { it.createAt ?: 0L }, { it.id }))

/** The figures shown for any slice of trades: an hour, a symbol, an emotion… */
data class GroupStat(
    val label: String,
    val count: Int,
    val netPnl: Double,
    val winRate: Double,
    val avgPnl: Double,
    val profitFactor: Double?,
) {
    /** Enough trades to mean something; below this the UI marks the row as a small sample. */
    val isReliable: Boolean get() = count >= MIN_RELIABLE_TRADES

    companion object {
        const val MIN_RELIABLE_TRADES = 5

        fun of(label: String, trades: List<Trade>): GroupStat {
            val closed = trades.filter { it.profitLoss != null }
            val net = closed.sumOf { it.net }
            return GroupStat(
                label = label,
                count = closed.size,
                netPnl = net,
                winRate = TradeMath.winRate(closed),
                avgPnl = if (closed.isEmpty()) 0.0 else net / closed.size,
                profitFactor = TradeMath.profitFactor(closed),
            )
        }
    }
}

internal fun median(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
}

internal fun sampleStdDev(values: List<Double>): Double {
    if (values.size < 2) return 0.0
    val mean = values.average()
    return sqrt(values.sumOf { (it - mean) * (it - mean) } / (values.size - 1))
}

/** Linear-interpolated percentile of an ascending list; [p] is 0..1. */
internal fun percentile(sorted: List<Double>, p: Double): Double {
    if (sorted.isEmpty()) return 0.0
    val pos = p.coerceIn(0.0, 1.0) * (sorted.size - 1)
    val lower = pos.toInt()
    val upper = minOf(lower + 1, sorted.lastIndex)
    return sorted[lower] + (sorted[upper] - sorted[lower]) * (pos - lower)
}

/**
 * Wilson score interval for a proportion, as percentages at 95% confidence. Unlike the textbook
 * formula it stays sensible for small samples and for 0% or 100% win rates.
 */
internal fun wilsonInterval(successes: Int, total: Int): Pair<Double, Double> {
    if (total == 0) return 0.0 to 0.0
    val z = 1.96
    val p = successes.toDouble() / total
    val z2 = z * z
    val centre = p + z2 / (2 * total)
    val spread = z * sqrt(p * (1 - p) / total + z2 / (4.0 * total * total))
    val scale = 1 + z2 / total
    return ((centre - spread) / scale * 100.0).coerceIn(0.0, 100.0) to
        ((centre + spread) / scale * 100.0).coerceIn(0.0, 100.0)
}
