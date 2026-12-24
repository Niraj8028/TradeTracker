package com.wallstreet.domain.analytics

import com.wallstreet.core.util.formatPnl
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Plain text of a review for a mentor, a group or a notes app. */
object ReviewShareText {

    /** [showMoney] off leaves out every amount, so a trader can share results without sharing their size. */
    fun of(review: PeriodReview, focus: String, currency: String, showMoney: Boolean): String {
        val m = review.metrics
        val lines = ArrayList<String>()
        lines += "My trading ${review.period.span.word}: ${title(review.period)}"
        lines += ""
        if (showMoney) lines += "Result: ${m.netPnl.formatPnl(currency)}"
        m.expectancyR?.let { lines += "Average trade: ${r(it)}" }
        lines += "Trades: ${m.closedCount} (${m.wins} won, ${m.losses} lost)"
        lines += "Win rate: ${m.winRate.roundToInt()}%"
        m.profitFactor?.let { lines += "Profit factor: ${number(it)}" }
        if (showMoney) {
            review.days.maxByOrNull { it.netPnl }?.takeIf { it.netPnl > 0.0 }
                ?.let { lines += "Best day: ${day(it)} ${it.netPnl.formatPnl(currency)}" }
            review.days.minByOrNull { it.netPnl }?.takeIf { it.netPnl < 0.0 }
                ?.let { lines += "Worst day: ${day(it)} ${it.netPnl.formatPnl(currency)}" }
        }
        review.plan?.let { lines += "Days inside my limits: ${it.cleanDays} of ${it.tradingDays}" }
        if (focus.isNotBlank()) {
            lines += ""
            lines += "Next ${review.period.span.word} I'll work on: ${focus.trim()}"
        }
        return lines.joinToString("\n")
    }

    /** "21 – 27 Dec 2026", "28 Dec 2026 – 3 Jan 2027" or "December 2026". */
    fun title(period: ReviewPeriod): String {
        val start = period.start
        val end = period.end
        if (period.span == ReviewSpan.MONTH) return start.format(MONTH)
        return when {
            start.year != end.year -> "${start.format(FULL)} – ${end.format(FULL)}"
            start.month != end.month -> "${start.format(SHORT)} – ${end.format(FULL)}"
            else -> "${start.dayOfMonth} – ${end.format(FULL)}"
        }
    }

    private fun day(result: DayResult) =
        result.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + result.date.format(SHORT)

    private fun r(value: Double) = String.format(Locale.US, "%+.2fR", value)
    private fun number(value: Double) = String.format(Locale.US, "%.2f", value)

    private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
    private val FULL = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
}
