package com.wallstreet.domain.analytics

import com.wallstreet.core.util.riskAmount
import com.wallstreet.core.util.toDayOfWeek
import com.wallstreet.core.util.toLocalDate
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeType
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** One change to past behaviour that can be replayed over real trades. */
sealed interface WhatIfRule {
    val label: String

    data class SkipMistake(val name: String) : WhatIfRule {
        override val label get() = "No “$name” trades"
    }

    data object SkipAllMistakes : WhatIfRule {
        override val label get() = "Only trades with no mistakes tagged"
    }

    data class SkipSymbol(val symbol: String) : WhatIfRule {
        override val label get() = "Don't trade $symbol"
    }

    data class SkipWeekday(val day: DayOfWeek) : WhatIfRule {
        override val label get() = "Don't trade on ${day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}s"
    }

    data class SkipDirection(val type: TradeType) : WhatIfRule {
        override val label get() = if (type == TradeType.LONG) "No long trades" else "No short trades"
    }

    data class StopAfterLosses(val losses: Int) : WhatIfRule {
        override val label get() = "Stop for the day after $losses losses in a row"
    }

    data class MaxTradesPerDay(val max: Int) : WhatIfRule {
        override val label get() = "At most $max trades a day"
    }

    data object RespectStops : WhatIfRule {
        override val label get() = "Never lose more than the planned stop"
    }
}

data class WhatIfOutcome(
    val rule: WhatIfRule,
    /** Change in net P&L: positive means the rule would have helped. */
    val pnlChange: Double,
    /** Trades that would not have been taken, or would have closed at the stop. */
    val affectedTrades: Int,
)

data class WhatIfResult(
    val before: PerformanceMetrics,
    val after: PerformanceMetrics,
) {
    val pnlChange: Double get() = after.netPnl - before.netPnl
    val skippedTrades: Int get() = before.closedCount - after.closedCount
}

/**
 * Replays real trades under different rules. This is hindsight, and the UI says so: it shows where
 * past money went, not what the future holds.
 */
object WhatIfSimulator {

    /** A lever needs this many affected trades before it's offered, so flukes aren't ranked. */
    const val MIN_AFFECTED = 3

    fun simulate(trades: List<Trade>, rules: Collection<WhatIfRule>): WhatIfResult = WhatIfResult(
        before = PerformanceMetrics.of(trades),
        after = PerformanceMetrics.of(apply(trades, rules)),
    )

    /** Every single change that would have helped, biggest improvement first. */
    fun bestLevers(trades: List<Trade>, limit: Int = 6): List<WhatIfOutcome> {
        val closed = trades.closedInOrder()
        val baseline = closed.sumOf { it.net }
        return candidates(closed).mapNotNull { rule ->
            val kept = apply(closed, listOf(rule))
            val change = kept.sumOf { it.net } - baseline
            val affected = if (rule == WhatIfRule.RespectStops) {
                closed.count { overranStop(it) }
            } else {
                closed.size - kept.size
            }
            if (change > 0.0 && affected >= MIN_AFFECTED && kept.isNotEmpty()) {
                WhatIfOutcome(rule, change, affected)
            } else null
        }.sortedByDescending { it.pnlChange }.take(limit)
    }

    private fun candidates(closed: List<Trade>): List<WhatIfRule> = buildList {
        val tags = closed.flatMap { it.mistakes }.distinct()
        tags.forEach { add(WhatIfRule.SkipMistake(it)) }
        // With one tag in use "no mistakes at all" is the same rule twice.
        if (tags.size > 1) add(WhatIfRule.SkipAllMistakes)
        closed.map { it.symbol }.filter { it.isNotBlank() }.distinct().takeIf { it.size > 1 }
            ?.forEach { add(WhatIfRule.SkipSymbol(it)) }
        closed.map { it.toDayOfWeek() }.distinct().takeIf { it.size > 1 }
            ?.forEach { add(WhatIfRule.SkipWeekday(it)) }
        if (closed.map { it.tradeType }.distinct().size > 1) {
            TradeType.entries.forEach { add(WhatIfRule.SkipDirection(it)) }
        }
        (1..3).forEach { add(WhatIfRule.StopAfterLosses(it)) }
        listOf(2, 3, 5, 10).forEach { add(WhatIfRule.MaxTradesPerDay(it)) }
        add(WhatIfRule.RespectStops)
    }

    /**
     * Filters first, then day-level limits on what's left, then stops: the order in which the
     * rules would really have bitten.
     */
    internal fun apply(trades: List<Trade>, rules: Collection<WhatIfRule>): List<Trade> {
        var result = trades.closedInOrder().filter { trade -> rules.none { skips(it, trade) } }

        val maxPerDay = rules.filterIsInstance<WhatIfRule.MaxTradesPerDay>().minOfOrNull { it.max }
        val stopAfter = rules.filterIsInstance<WhatIfRule.StopAfterLosses>().minOfOrNull { it.losses }
        if (maxPerDay != null || stopAfter != null) {
            result = result.groupBy { it.toLocalDate() }.values.flatMap { day ->
                limitDay(day, maxPerDay ?: Int.MAX_VALUE, stopAfter ?: Int.MAX_VALUE)
            }
        }
        if (WhatIfRule.RespectStops in rules) {
            result = result.map { trade ->
                if (overranStop(trade)) trade.copy(profitLoss = -(trade.riskAmount ?: 0.0)) else trade
            }
        }
        return result
    }

    private fun skips(rule: WhatIfRule, trade: Trade): Boolean = when (rule) {
        is WhatIfRule.SkipMistake -> rule.name in trade.mistakes
        WhatIfRule.SkipAllMistakes -> trade.mistakes.isNotEmpty()
        is WhatIfRule.SkipSymbol -> trade.symbol == rule.symbol
        is WhatIfRule.SkipWeekday -> trade.toDayOfWeek() == rule.day
        is WhatIfRule.SkipDirection -> trade.tradeType == rule.type
        is WhatIfRule.StopAfterLosses, is WhatIfRule.MaxTradesPerDay, WhatIfRule.RespectStops -> false
    }

    private fun limitDay(day: List<Trade>, maxTrades: Int, stopAfterLosses: Int): List<Trade> {
        val kept = ArrayList<Trade>()
        var lossRun = 0
        for (trade in day) {
            if (kept.size >= maxTrades || lossRun >= stopAfterLosses) break
            kept += trade
            lossRun = when {
                trade.net < 0.0 -> lossRun + 1
                trade.net > 0.0 -> 0
                else -> lossRun
            }
        }
        return kept
    }

    private fun overranStop(trade: Trade): Boolean {
        val risk = trade.riskAmount ?: return false
        return trade.net < -risk
    }
}
