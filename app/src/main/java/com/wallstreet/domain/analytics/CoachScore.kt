package com.wallstreet.domain.analytics

import com.wallstreet.domain.model.Trade
import kotlin.math.roundToInt

enum class ScorePart(val label: String, val weight: Double) {
    EDGE("Edge", 0.30),
    DRAWDOWN("Drawdown control", 0.20),
    DISCIPLINE("Discipline", 0.20),
    RISK_PLANNING("Risk planning", 0.15),
    CONSISTENCY("Consistency", 0.15),
}

data class ScoreLine(val part: ScorePart, val score: Int, val reason: String)

/**
 * One 0..100 number for the quality of the trading, not just the profit. Each part is explained
 * in words so the trader can see exactly what would move it.
 */
data class CoachScore(val total: Int, val lines: List<ScoreLine>) {

    val verdict: String
        get() = when {
            total >= 80 -> "Strong"
            total >= 60 -> "Solid"
            total >= 40 -> "Developing"
            else -> "Needs work"
        }

    val weakest: ScoreLine get() = lines.minBy { it.score }

    companion object {
        /** Below this the parts swing wildly from one trade to the next. */
        const val MIN_TRADES = 10

        fun of(trades: List<Trade>, metrics: PerformanceMetrics, risk: RMultipleAnalysis?): CoachScore? {
            if (metrics.closedCount < MIN_TRADES) return null
            val closed = trades.closedInOrder()
            val lines = listOf(
                edge(metrics),
                drawdown(metrics),
                discipline(closed),
                riskPlanning(metrics, risk),
                consistency(metrics),
            )
            return CoachScore(lines.sumOf { it.score * it.part.weight }.roundToInt(), lines)
        }

        private fun edge(m: PerformanceMetrics): ScoreLine {
            val pf = m.profitFactor
            val score = when {
                pf != null -> scale(pf, 0.5 to 0, 1.0 to 40, 1.5 to 70, 2.0 to 85, 3.0 to 100)
                m.wins > 0 -> 100
                else -> 0
            }
            val reason = when {
                pf == null && m.wins > 0 -> "No losing trades in this period"
                pf == null -> "No winning trades in this period"
                else -> "You make ${fixed(pf, 2)} for every 1.00 you lose"
            }
            return ScoreLine(ScorePart.EDGE, score, reason)
        }

        private fun drawdown(m: PerformanceMetrics): ScoreLine {
            val ratio = if (m.grossProfit > 0.0) m.maxDrawdown / m.grossProfit else null
            return ScoreLine(
                ScorePart.DRAWDOWN,
                if (ratio == null) 0 else scale(ratio, 0.0 to 100, 0.25 to 75, 0.5 to 50, 1.0 to 10, 1.5 to 0),
                if (ratio == null) "No profits to cushion the losses"
                else "Your worst dip equals ${(ratio * 100).roundToInt()}% of everything you won",
            )
        }

        private fun discipline(closed: List<Trade>): ScoreLine {
            val clean = closed.count { it.mistakes.isEmpty() } * 100.0 / closed.size
            val planned = closed.mapNotNull { it.followedPlan }
            val kept = planned.takeIf { it.isNotEmpty() }?.let { p -> p.count { it } * 100.0 / p.size }
            val score = if (kept == null) clean else (clean + kept) / 2.0
            val reason = "${clean.roundToInt()}% of trades had no mistake" +
                if (kept == null) "" else ", ${kept.roundToInt()}% followed the plan"
            return ScoreLine(ScorePart.DISCIPLINE, score.roundToInt(), reason)
        }

        private fun riskPlanning(m: PerformanceMetrics, risk: RMultipleAnalysis?): ScoreLine {
            if (risk == null) {
                return ScoreLine(ScorePart.RISK_PLANNING, 0, "No stop loss logged on any trade")
            }
            val respected = 1.0 - risk.overrunCount.toDouble() / risk.measuredTrades
            val reason = "Stop loss logged on ${risk.stopCoverage.roundToInt()}% of trades" +
                if (risk.overrunCount == 0) "" else ", overrun ${risk.overrunCount}×"
            return ScoreLine(ScorePart.RISK_PLANNING, (risk.stopCoverage * respected).roundToInt(), reason)
        }

        private fun consistency(m: PerformanceMetrics): ScoreLine {
            val share = m.bestTradeShare
            return ScoreLine(
                ScorePart.CONSISTENCY,
                if (share == null) 0 else scale(share, 10.0 to 100, 20.0 to 80, 40.0 to 45, 60.0 to 20, 100.0 to 0),
                if (share == null) "No winning trades in this period"
                else "Your best trade made ${share.roundToInt()}% of all winnings",
            )
        }

        /** Straight-line interpolation between known points, flat beyond both ends. */
        internal fun scale(value: Double, vararg points: Pair<Double, Int>): Int {
            if (value <= points.first().first) return points.first().second
            for (i in 1 until points.size) {
                val (x1, y1) = points[i]
                if (value <= x1) {
                    val (x0, y0) = points[i - 1]
                    return (y0 + (y1 - y0) * (value - x0) / (x1 - x0)).roundToInt()
                }
            }
            return points.last().second
        }

        private fun fixed(value: Double, decimals: Int) = "%.${decimals}f".format(java.util.Locale.US, value)
    }
}
