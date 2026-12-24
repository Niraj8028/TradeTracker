package com.wallstreet.domain.analytics

import com.wallstreet.domain.model.Trade
import kotlin.random.Random

/** The range of outcomes after [trade] more trades: 1 in 10 land below [low], 1 in 10 above [high]. */
data class ProjectionPoint(val trade: Int, val low: Double, val mid: Double, val high: Double)

/**
 * "If I keep trading exactly like this, what could the next [horizon] trades look like?"
 * Reshuffles the trader's own results thousands of times. It assumes trades are independent and
 * that nothing changes, so it's a feel for the range of luck, not a forecast.
 */
data class FutureProjection(
    val horizon: Int,
    val points: List<ProjectionPoint>,
    /** Chance of being below zero at the end, 0..100. */
    val lossChance: Double,
    /** Drawdown to expect as a matter of course. */
    val typicalDrawdown: Double,
    /** Drawdown exceeded in only 1 of 20 runs. */
    val badDrawdown: Double,
    /** Losing streak to expect at some point along the way. */
    val typicalLossStreak: Int,
) {
    companion object {
        const val MIN_TRADES = 20
        const val HORIZON = 100
        private const val RUNS = 2000
        private const val STEP = 5

        /** Fixed [seed]: the same trades must always draw the same picture. */
        fun of(trades: List<Trade>, seed: Int = 42): FutureProjection? {
            val results = trades.closedInOrder().map { it.net }.toDoubleArray()
            if (results.size < MIN_TRADES) return null

            val random = Random(seed)
            val checkpoints = HORIZON / STEP
            val equityAt = Array(checkpoints) { DoubleArray(RUNS) }
            val drawdowns = DoubleArray(RUNS)
            val streaks = IntArray(RUNS)

            repeat(RUNS) { run ->
                var equity = 0.0
                var peak = 0.0
                var worst = 0.0
                var streak = 0
                var longest = 0
                for (i in 1..HORIZON) {
                    val pnl = results[random.nextInt(results.size)]
                    equity += pnl
                    if (equity > peak) peak = equity
                    if (peak - equity > worst) worst = peak - equity
                    if (pnl < 0.0) {
                        streak++
                        if (streak > longest) longest = streak
                    } else if (pnl > 0.0) {
                        streak = 0
                    }
                    if (i % STEP == 0) equityAt[i / STEP - 1][run] = equity
                }
                drawdowns[run] = worst
                streaks[run] = longest
            }

            val finals = equityAt.last()
            val points = listOf(ProjectionPoint(0, 0.0, 0.0, 0.0)) + equityAt.mapIndexed { i, values ->
                val sorted = values.sorted()
                ProjectionPoint(
                    trade = (i + 1) * STEP,
                    low = percentile(sorted, 0.10),
                    mid = percentile(sorted, 0.50),
                    high = percentile(sorted, 0.90),
                )
            }
            val sortedDrawdowns = drawdowns.sorted()
            return FutureProjection(
                horizon = HORIZON,
                points = points,
                lossChance = finals.count { it < 0.0 } * 100.0 / RUNS,
                typicalDrawdown = percentile(sortedDrawdowns, 0.50),
                badDrawdown = percentile(sortedDrawdowns, 0.95),
                typicalLossStreak = streaks.sorted()[RUNS / 2],
            )
        }
    }
}
