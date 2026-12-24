package com.wallstreet.domain.usecase.reminder

import com.wallstreet.domain.model.Trade
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class JournalingStreakResult(val loggedToday: Boolean, val currentStreak: Int)

/**
 * Pure over a list of [Trade]s: whether [today] already has a logged trade, and the current
 * "journaling streak" — consecutive weekdays (Mon–Fri) with >=1 trade, walking backward from
 * today (or yesterday, if today isn't logged yet). Weekends are skipped, never counted and
 * never a gap; the first weekday with no trade ends the walk.
 */
class JournalingStreakUseCase {
    operator fun invoke(trades: List<Trade>, today: LocalDate): JournalingStreakResult {
        val loggedDates = trades.map { it.tradeDate.toLocalDate() }.toSet()
        val loggedToday = today in loggedDates

        var cursor = if (loggedToday) today else today.minusDays(1)
        var streak = 0
        while (true) {
            if (cursor.dayOfWeek == DayOfWeek.SATURDAY || cursor.dayOfWeek == DayOfWeek.SUNDAY) {
                cursor = cursor.minusDays(1)
                continue
            }
            if (cursor !in loggedDates) break
            streak++
            cursor = cursor.minusDays(1)
        }
        return JournalingStreakResult(loggedToday, streak)
    }

    private fun Long.toLocalDate(): LocalDate =
        Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
}
