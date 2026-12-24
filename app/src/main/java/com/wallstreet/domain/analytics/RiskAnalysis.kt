package com.wallstreet.domain.analytics

import com.wallstreet.core.util.plannedRewardRisk
import com.wallstreet.core.util.rMultiple
import com.wallstreet.core.util.riskAmount
import com.wallstreet.core.util.toLocalDate
import com.wallstreet.domain.model.Trade
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** One bar of a histogram. [isLoss] decides its colour. */
data class HistogramBin(val label: String, val count: Int, val isLoss: Boolean)

/** How trades did measured in units of the risk taken, using the planned stop. */
data class RMultipleAnalysis(
    /** Closed trades that had a usable stop. */
    val measuredTrades: Int,
    /** Share of closed trades that had a usable stop, 0..100. */
    val stopCoverage: Double,
    val avgR: Double,
    val totalR: Double,
    val avgWinR: Double?,
    val avgLossR: Double?,
    /** Average planned reward:risk over trades with both a stop and a target. */
    val plannedRewardRisk: Double?,
    /** Trades that lost clearly more than the planned risk. */
    val overrunCount: Int,
    /** Extra money lost beyond the planned stop on those trades, as a positive number. */
    val overrunCost: Double,
    val bins: List<HistogramBin>,
) {
    companion object {
        /** A little past the stop is ordinary slippage; beyond this it's a stop not respected. */
        const val OVERRUN_R = -1.2

        private val BIN_LABELS =
            listOf("≤ -2R", "-2 to -1R", "-1 to 0R", "0 to 1R", "1 to 2R", "2 to 3R", "> 3R")

        /** The outer edge belongs to a bucket, so an exact -1R stop-out is "-2 to -1R". */
        private fun binIndex(r: Double): Int = when {
            r <= -2.0 -> 0
            r <= -1.0 -> 1
            r < 0.0 -> 2
            r <= 1.0 -> 3
            r <= 2.0 -> 4
            r <= 3.0 -> 5
            else -> 6
        }

        /** `null` when no closed trade has a stop, because then there is nothing to measure. */
        fun of(trades: List<Trade>): RMultipleAnalysis? {
            val closed = trades.closedInOrder()
            val measured = closed.mapNotNull { t -> t.rMultiple?.let { t to it } }
            if (measured.isEmpty()) return null

            val rs = measured.map { it.second }
            val winners = rs.filter { it > 0.0 }
            val losers = rs.filter { it < 0.0 }
            val overruns = measured.filter { (_, r) -> r < OVERRUN_R }
            val planned = closed.mapNotNull { it.plannedRewardRisk }

            return RMultipleAnalysis(
                measuredTrades = measured.size,
                stopCoverage = measured.size * 100.0 / closed.size,
                avgR = rs.average(),
                totalR = rs.sum(),
                avgWinR = winners.takeIf { it.isNotEmpty() }?.average(),
                avgLossR = losers.takeIf { it.isNotEmpty() }?.average(),
                plannedRewardRisk = planned.takeIf { it.isNotEmpty() }?.average(),
                overrunCount = overruns.size,
                overrunCost = overruns.sumOf { (t, _) -> -t.net - (t.riskAmount ?: 0.0) },
                bins = rs.groupingBy(::binIndex).eachCount().let { counts ->
                    BIN_LABELS.mapIndexed { i, label ->
                        HistogramBin(label, counts[i] ?: 0, isLoss = i < 3)
                    }
                },
            )
        }
    }
}

/** Equity after one trade, and how far below its best point it sat. [drawdown] is ≤ 0. */
data class DrawdownPoint(val date: LocalDate, val equity: Double, val drawdown: Double)

/** One fall from a peak and (if it has happened) the climb back to it. */
data class DrawdownEpisode(
    val start: LocalDate,
    val trough: LocalDate,
    /** `null` while the account is still below the earlier peak. */
    val recovered: LocalDate?,
    /** Peak-to-trough fall as a positive number. */
    val depth: Double,
    val tradesToTrough: Int,
) {
    val daysToTrough: Long get() = ChronoUnit.DAYS.between(start, trough)
    fun totalDays(asOf: LocalDate): Long = ChronoUnit.DAYS.between(start, recovered ?: asOf)
}

data class DrawdownAnalysis(
    val points: List<DrawdownPoint>,
    /** Distance below the best-ever equity right now, as a positive number. */
    val current: Double,
    /** Deepest first, at most [MAX_EPISODES]. */
    val worstEpisodes: List<DrawdownEpisode>,
) {
    val max: DrawdownEpisode? get() = worstEpisodes.firstOrNull()

    companion object {
        const val MAX_EPISODES = 3

        fun of(trades: List<Trade>): DrawdownAnalysis {
            val closed = trades.closedInOrder()
            val points = ArrayList<DrawdownPoint>(closed.size)
            val episodes = ArrayList<DrawdownEpisode>()

            var equity = 0.0
            var peak = 0.0
            var start: LocalDate? = null
            var trough: LocalDate? = null
            var depth = 0.0
            var sinceStart = 0
            var toTrough = 0

            fun close(recovered: LocalDate?) {
                val s = start ?: return
                episodes += DrawdownEpisode(s, trough ?: s, recovered, depth, toTrough)
                start = null; trough = null; depth = 0.0; sinceStart = 0; toTrough = 0
            }

            closed.forEach { trade ->
                val date = trade.toLocalDate()
                equity += trade.net
                if (equity >= peak) {
                    close(recovered = date)
                    peak = equity
                } else {
                    if (start == null) start = date
                    sinceStart++
                    if (peak - equity > depth) {
                        depth = peak - equity
                        trough = date
                        toTrough = sinceStart
                    }
                }
                points += DrawdownPoint(date, equity, equity - peak)
            }
            close(recovered = null)

            return DrawdownAnalysis(
                points = points,
                current = peak - equity,
                worstEpisodes = episodes.sortedByDescending { it.depth }.take(MAX_EPISODES),
            )
        }
    }
}

/** Trades whose result fell between [from] and [to]. The outermost bins also hold the outliers. */
data class PnlBin(val from: Double, val to: Double, val count: Int) {
    val isLoss: Boolean get() = to <= 0.0
}

/** Spread of results in equal-width money buckets, split cleanly at zero. */
object PnlDistribution {
    private const val TARGET_BINS = 10

    fun of(trades: List<Trade>): List<PnlBin> {
        val pnls = trades.mapNotNull { it.profitLoss }
        if (pnls.size < 2) return emptyList()
        // Scale to the middle 96% so one outlier can't squash every other trade into a single bar.
        val sorted = pnls.sorted()
        val low = minOf(percentile(sorted, 0.02), 0.0)
        val high = maxOf(percentile(sorted, 0.98), 0.0)
        if (high - low <= 0.0) return emptyList()

        val width = niceStep((high - low) / TARGET_BINS)
        // A rare loss among many wins still gets a loss bar (and the other way round): it must
        // never be counted on the wrong side of zero.
        val first = minOf(floor(low / width).toInt(), if (sorted.first() < 0.0) -1 else 0)
        val last = maxOf(ceil(high / width).toInt() - 1, if (sorted.last() >= 0.0) 0 else -1)
        val counts = pnls.groupingBy { floor(it / width).toInt().coerceIn(first, last) }.eachCount()
        return (first..last).map { i -> PnlBin(i * width, (i + 1) * width, counts[i] ?: 0) }
    }

    /** Rounds up to 1, 2, 2.5 or 5 times a power of ten, so bucket edges are readable. */
    internal fun niceStep(raw: Double): Double {
        val magnitude = 10.0.pow(floor(log10(raw)))
        val unit = raw / magnitude
        val nice = when {
            unit <= 1.0 -> 1.0
            unit <= 2.0 -> 2.0
            unit <= 2.5 -> 2.5
            unit <= 5.0 -> 5.0
            else -> 10.0
        }
        return nice * magnitude
    }
}
