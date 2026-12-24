package com.wallstreet.domain.analytics

import com.wallstreet.core.util.formatMoney
import com.wallstreet.core.util.formatPnl
import com.wallstreet.core.util.toLocalDate
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradingPlan
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class DayResult(val date: LocalDate, val netPnl: Double, val trades: Int)

/** One thing worth noticing about the period. */
data class ReviewPoint(
    val isGood: Boolean,
    val title: String,
    val detail: String,
    /** A ready-made commitment that would fix this, offered as next period's focus. */
    val suggestedFocus: String? = null,
)

/** One week or month, summed up for looking back on. */
data class PeriodReview(
    val period: ReviewPeriod,
    val metrics: PerformanceMetrics,
    /** The week or month before, or `null` when nothing was closed in it. */
    val previous: PerformanceMetrics?,
    /** Every day that had a closed trade, in order. */
    val days: List<DayResult>,
    /** The same trades by day for a week, or by week for a month, in order. */
    val breakdown: List<GroupStat>,
    val plan: PlanAdherence?,
    val points: List<ReviewPoint>,
) {
    companion object {
        fun of(
            allTrades: List<Trade>,
            period: ReviewPeriod,
            plan: TradingPlan,
            currency: String,
        ): PeriodReview {
            val trades = period.tradesFrom(allTrades)
            val metrics = PerformanceMetrics.of(trades)
            val adherence = PlanAdherence.of(trades, plan)
            val days = trades.closedInOrder().groupBy { it.toLocalDate() }
                .map { (date, day) -> DayResult(date, day.sumOf { it.net }, day.size) }
                .sortedBy { it.date }
            return PeriodReview(
                period = period,
                metrics = metrics,
                previous = PerformanceMetrics.of(period.previous().tradesFrom(allTrades)).takeIf { it.hasTrades },
                days = days,
                breakdown = breakdown(trades.closedInOrder(), period),
                plan = adherence,
                points = ReviewPoints(trades, metrics, days, adherence, plan, period.span, currency).build(),
            )
        }

        private fun breakdown(closed: List<Trade>, period: ReviewPeriod): List<GroupStat> = when (period.span) {
            ReviewSpan.WEEK -> closed.groupBy { it.toLocalDate() }.toSortedMap()
                .map { (date, day) -> GroupStat.of(date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH), day) }

            ReviewSpan.MONTH -> closed.groupBy { ReviewPeriod.of(ReviewSpan.WEEK, it.toLocalDate()).start }.toSortedMap()
                .map { (monday, week) ->
                    // Only the part of the week that belongs to this month.
                    val from = maxOf(monday, period.start).dayOfMonth
                    val to = minOf(monday.plusDays(6), period.end).dayOfMonth
                    val month = period.start.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                    GroupStat.of(if (from == to) "$from $month" else "$from – $to $month", week)
                }
        }
    }
}

/**
 * Picks what stood out. A week is a small sample, so these describe what happened ("cost you
 * ₹4,000") and never claim a pattern; patterns are the Analytics screen's job.
 */
private class ReviewPoints(
    trades: List<Trade>,
    private val metrics: PerformanceMetrics,
    private val days: List<DayResult>,
    private val adherence: PlanAdherence?,
    private val plan: TradingPlan,
    span: ReviewSpan,
    private val currency: String,
) {
    private val closed = trades.closedInOrder()
    private val word = span.word

    /** The point with the money it concerns, so the biggest ones come first. */
    private class Ranked(val money: Double, val point: ReviewPoint)

    fun build(): List<ReviewPoint> {
        if (closed.isEmpty()) return emptyList()
        val bad = listOfNotNull(afterLimit(), costliestMistake(), brokePlan(), afterLoss(), biggerLosses(), worstDay(), fees())
            .sortedByDescending { it.money }.map { it.point }
        val good = listOfNotNull(keptLimits(), followedPlan(), bestSymbol(), biggerWins())
            .sortedByDescending { it.money }.map { it.point }
        return good.take(MAX_GOOD) + bad.take(MAX_BAD)
    }

    // ---- To fix ----

    private fun afterLimit(): Ranked? {
        val result = adherence ?: return null
        if (result.tradesAfterLimit == 0 || result.pnlAfterLimit >= 0.0) return null
        val limit = when {
            result.daysOverLossLimit > 0 && plan.maxDailyLoss != null ->
                "Stop for the day once I'm down ${plan.maxDailyLoss.formatMoney(currency)}"
            plan.maxTradesPerDay != null -> "Stop after ${plan.maxTradesPerDay} ${tradeWord(plan.maxTradesPerDay)} a day"
            else -> "Stop when I hit my daily limit"
        }
        return Ranked(
            -result.pnlAfterLimit,
            ReviewPoint(
                isGood = false,
                title = "You kept trading past your limit",
                detail = "${count(result.tradesAfterLimit)} after the limit cost ${money(result.pnlAfterLimit)}.",
                suggestedFocus = limit,
            ),
        )
    }

    private fun costliestMistake(): Ranked? {
        val worst = closed.flatMap { trade -> trade.mistakes.distinct().map { it to trade } }
            .groupBy({ it.first }, { it.second })
            .map { (mistake, group) -> Triple(mistake, group.size, group.sumOf { it.net }) }
            .minByOrNull { it.third }
            ?.takeIf { it.third < 0.0 } ?: return null
        return Ranked(
            -worst.third,
            ReviewPoint(
                isGood = false,
                title = "${worst.first} was the costliest mistake",
                detail = "${count(worst.second)} tagged with it lost ${money(worst.third)} in total.",
                suggestedFocus = "No ${worst.first} trades",
            ),
        )
    }

    private fun brokePlan(): Ranked? {
        val broke = closed.filter { it.followedPlan == false }
        val net = broke.sumOf { it.net }
        if (broke.isEmpty() || net >= 0.0) return null
        return Ranked(
            -net,
            ReviewPoint(
                isGood = false,
                title = "Going off plan cost money",
                detail = "${count(broke.size)} outside your plan lost ${money(net)}.",
                suggestedFocus = "Only take trades that are in my plan",
            ),
        )
    }

    private fun afterLoss(): Ranked? {
        val group = BehaviourAnalysis.of(closed).afterLoss ?: return null
        if (group.count < 3 || group.netPnl >= 0.0) return null
        return Ranked(
            -group.netPnl,
            ReviewPoint(
                isGood = false,
                title = "Trades right after a loss went badly",
                detail = "${count(group.count)} taken after a loss on the same day lost ${money(group.netPnl)}.",
                suggestedFocus = "Take a 15 minute break after every loss",
            ),
        )
    }

    private fun biggerLosses(): Ranked? {
        if (metrics.wins < 2 || metrics.losses < 2 || metrics.avgLoss <= metrics.avgWin * 1.1) return null
        return Ranked(
            (metrics.avgLoss - metrics.avgWin) * metrics.losses,
            ReviewPoint(
                isGood = false,
                title = "Losses were bigger than wins",
                detail = "An average loss was ${metrics.avgLoss.formatMoney(currency)}, an average win ${metrics.avgWin.formatMoney(currency)}.",
                suggestedFocus = "Exit at my stop, every time",
            ),
        )
    }

    private fun worstDay(): Ranked? {
        val worst = days.minByOrNull { it.netPnl } ?: return null
        val lostOnRedDays = -days.filter { it.netPnl < 0.0 }.sumOf { it.netPnl }
        if (days.size < 3 || worst.netPnl >= 0.0 || -worst.netPnl < lostOnRedDays * 0.6) return null
        // Money already explained by one trade is the trade's story, not the day's.
        if (worst.trades < 2) return null
        return Ranked(
            -worst.netPnl,
            ReviewPoint(
                isGood = false,
                title = "One day did most of the damage",
                detail = "${dayName(worst.date)} lost ${money(worst.netPnl)} over ${count(worst.trades)}.",
                suggestedFocus = if (plan.maxDailyLoss == null) "Set a daily loss limit and stop when I reach it" else null,
            ),
        )
    }

    private fun fees(): Ranked? {
        if (metrics.fees <= 0.0 || metrics.grossProfit <= 0.0) return null
        // grossProfit is already net of fees, so compare with what was made before they were taken.
        val share = metrics.fees / (metrics.grossProfit + metrics.fees)
        if (share < 0.2 || metrics.closedCount < 5) return null
        return Ranked(
            metrics.fees,
            ReviewPoint(
                isGood = false,
                title = "Fees took a big share",
                detail = "${metrics.fees.formatMoney(currency)} went on fees, about ${(share * 100).roundToInt()}% of what your winners made.",
                suggestedFocus = "Take fewer, better trades",
            ),
        )
    }

    // ---- To keep ----

    private fun keptLimits(): Ranked? {
        val result = adherence ?: return null
        if (result.tradingDays < 2 || result.cleanDays != result.tradingDays) return null
        // Ranked above money: keeping limits is worth praising in a losing week most of all.
        return Ranked(
            Double.MAX_VALUE,
            ReviewPoint(true, "You kept every limit", "All ${result.tradingDays} trading days stayed inside your plan."),
        )
    }

    private fun followedPlan(): Ranked? {
        val rated = closed.filter { it.followedPlan != null }
        val kept = rated.filter { it.followedPlan == true }
        val net = kept.sumOf { it.net }
        if (kept.size < 3 || net <= 0.0) return null
        return Ranked(
            net,
            ReviewPoint(true, "Your plan paid", "${count(kept.size)} that followed it made ${net.formatPnl(currency)}."),
        )
    }

    private fun bestSymbol(): Ranked? {
        val groups = closed.filter { it.symbol.isNotBlank() }.groupBy { it.symbol }
        if (groups.size < 2) return null
        val best = groups.map { (symbol, group) -> GroupStat.of(symbol, group) }.maxBy { it.netPnl }
        if (best.count < 2 || best.netPnl <= 0.0) return null
        return Ranked(
            best.netPnl,
            ReviewPoint(true, "${best.label} worked best", "${best.netPnl.formatPnl(currency)} over ${count(best.count)}."),
        )
    }

    private fun biggerWins(): Ranked? {
        if (metrics.wins < 2 || metrics.losses < 2 || metrics.avgWin < metrics.avgLoss * 1.5) return null
        return Ranked(
            (metrics.avgWin - metrics.avgLoss) * metrics.wins,
            ReviewPoint(
                true, "You let winners run",
                "An average win was ${metrics.avgWin.formatMoney(currency)}, an average loss ${metrics.avgLoss.formatMoney(currency)}.",
            ),
        )
    }

    private fun money(value: Double) = abs(value).formatMoney(currency)
    private fun tradeWord(n: Int) = if (n == 1) "trade" else "trades"
    private fun count(n: Int) = "$n ${tradeWord(n)}"
    private fun dayName(date: LocalDate): String {
        val name = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        return if (word == ReviewSpan.WEEK.word) name else "$name the ${ordinal(date.dayOfMonth)}"
    }

    private fun ordinal(n: Int): String = "$n" + when {
        n in 11..13 -> "th"
        n % 10 == 1 -> "st"
        n % 10 == 2 -> "nd"
        n % 10 == 3 -> "rd"
        else -> "th"
    }

    private companion object {
        const val MAX_GOOD = 2
        const val MAX_BAD = 3
    }
}
