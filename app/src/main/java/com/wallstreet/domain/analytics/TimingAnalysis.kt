package com.wallstreet.domain.analytics

import com.wallstreet.core.util.holdingMillis
import com.wallstreet.core.util.toDayOfWeek
import com.wallstreet.core.util.toLocalDate
import com.wallstreet.domain.model.Trade
import java.time.DayOfWeek
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

data class MonthStat(val month: YearMonth, val stat: GroupStat)

data class TimingAnalysis(
    /** Hours with at least one trade, in clock order. Only trades with a real entry time. */
    val byHour: List<GroupStat>,
    /** Weekdays with at least one trade, Monday first. */
    val byWeekday: List<GroupStat>,
    /** Holding-time buckets with at least one trade, shortest first. */
    val byHoldingTime: List<GroupStat>,
    /** Newest first. */
    val byMonth: List<MonthStat>,
    val avgWinnerHold: Long?,
    val avgLoserHold: Long?,
    /** Closed trades with a clock time, out of [closedTrades]. */
    val timedTrades: Int,
    val closedTrades: Int,
) {
    /** How many times longer losers are held than winners; above 1 means losers are nursed. */
    val loserHoldRatio: Double?
        get() {
            val win = avgWinnerHold ?: return null
            val loss = avgLoserHold ?: return null
            return if (win > 0) loss.toDouble() / win else null
        }

    companion object {
        private const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE
        private const val DAY = 24 * HOUR

        private val HOLD_BUCKETS = listOf(
            "Under 5 min" to 5 * MINUTE,
            "5–15 min" to 15 * MINUTE,
            "15–60 min" to HOUR,
            "1–4 hours" to 4 * HOUR,
            "4–24 hours" to DAY,
            "1–5 days" to 5 * DAY,
            "Over 5 days" to Long.MAX_VALUE,
        )

        fun of(trades: List<Trade>, zone: ZoneId = ZoneId.systemDefault()): TimingAnalysis {
            val closed = trades.closedInOrder()
            val timed = closed.filter { it.entryTime != null }

            val byHour = timed
                .groupBy { Instant.ofEpochMilli(it.entryTime!!).atZone(zone).hour }
                .toSortedMap()
                .map { (hour, group) -> GroupStat.of(hourLabel(hour), group) }

            val weekdays = closed.groupBy { it.toDayOfWeek() }
            val byWeekday = DayOfWeek.entries.mapNotNull { day ->
                weekdays[day]?.let {
                    GroupStat.of(day.getDisplayName(TextStyle.FULL, Locale.ENGLISH), it)
                }
            }

            val held = closed.mapNotNull { t -> t.holdingMillis?.let { t to it } }
            var floor = -1L
            val byHold = HOLD_BUCKETS.mapNotNull { (label, ceiling) ->
                val group = held.filter { (_, ms) -> ms > floor && (ms < ceiling || ceiling == Long.MAX_VALUE) }
                    .map { it.first }
                floor = ceiling - 1
                if (group.isEmpty()) null else GroupStat.of(label, group)
            }

            fun averageHold(select: (Trade) -> Boolean): Long? =
                held.filter { select(it.first) }.map { it.second }
                    .takeIf { it.isNotEmpty() }?.average()?.toLong()

            return TimingAnalysis(
                byHour = byHour,
                byWeekday = byWeekday,
                byHoldingTime = byHold,
                byMonth = closed.groupBy { YearMonth.from(it.toLocalDate()) }
                    .map { (month, group) ->
                        val label = month.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) +
                            " " + month.year
                        MonthStat(month, GroupStat.of(label, group))
                    }
                    .sortedByDescending { it.month },
                avgWinnerHold = averageHold { it.net > 0.0 },
                avgLoserHold = averageHold { it.net < 0.0 },
                timedTrades = timed.size,
                closedTrades = closed.size,
            )
        }

        internal fun hourLabel(hour: Int): String {
            val suffix = if (hour < 12) "AM" else "PM"
            val h = if (hour % 12 == 0) 12 else hour % 12
            return "$h $suffix"
        }
    }
}
