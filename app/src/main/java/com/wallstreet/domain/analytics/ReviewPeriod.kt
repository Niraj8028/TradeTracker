package com.wallstreet.domain.analytics

import com.wallstreet.core.util.toLocalDate
import com.wallstreet.domain.model.ReviewNotes
import com.wallstreet.domain.model.Trade
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class ReviewSpan(val word: String) { WEEK("week"), MONTH("month") }

/** A calendar week (Monday to Sunday) or month. */
data class ReviewPeriod(val span: ReviewSpan, val start: LocalDate) {

    val end: LocalDate
        get() = when (span) {
            ReviewSpan.WEEK -> start.plusDays(6)
            ReviewSpan.MONTH -> start.with(TemporalAdjusters.lastDayOfMonth())
        }

    /** Identifies the saved notes: "W2026-12-21" or "M2026-12". */
    val key: String
        get() = when (span) {
            ReviewSpan.WEEK -> "W$start"
            ReviewSpan.MONTH -> "M" + start.toString().substringBeforeLast('-')
        }

    fun previous(): ReviewPeriod = of(span, start.minusDays(1))
    fun next(): ReviewPeriod = of(span, end.plusDays(1))

    operator fun contains(date: LocalDate): Boolean = date >= start && date <= end

    fun tradesFrom(trades: List<Trade>): List<Trade> = trades.filter { it.toLocalDate() in this }

    companion object {
        fun of(span: ReviewSpan, date: LocalDate): ReviewPeriod = when (span) {
            ReviewSpan.WEEK -> ReviewPeriod(span, date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
            ReviewSpan.MONTH -> ReviewPeriod(span, date.withDayOfMonth(1))
        }
    }
}

/** What the Journal screen says about weekly reviews. */
sealed interface ReviewPrompt {
    /** A week is ready to be looked back on. */
    data class Due(val period: ReviewPeriod, val trades: Int, val netPnl: Double, val isCurrentWeek: Boolean) : ReviewPrompt

    /** Nothing is due: remind the trader of what they set out to do this week. */
    data class Focus(val text: String) : ReviewPrompt

    companion object {
        /**
         * This week from Friday on, otherwise last week until it has been reviewed. Older weeks are
         * let go: a pile of overdue homework helps nobody.
         */
        fun of(trades: List<Trade>, notes: Map<String, ReviewNotes>, today: LocalDate): ReviewPrompt? {
            val current = ReviewPeriod.of(ReviewSpan.WEEK, today)
            val last = current.previous()

            fun due(period: ReviewPeriod): Due? {
                if (notes[period.key]?.isEmpty == false) return null
                val closed = period.tradesFrom(trades).filter { it.profitLoss != null }
                if (closed.isEmpty()) return null
                return Due(period, closed.size, closed.sumOf { it.net }, isCurrentWeek = period == current)
            }

            if (today.dayOfWeek >= DayOfWeek.FRIDAY) due(current)?.let { return it }
            due(last)?.let { return it }
            val focus = (notes[current.key]?.focus?.takeIf { it.isNotBlank() } ?: notes[last.key]?.focus).orEmpty().trim()
            return if (focus.isEmpty()) null else Focus(focus)
        }
    }
}
