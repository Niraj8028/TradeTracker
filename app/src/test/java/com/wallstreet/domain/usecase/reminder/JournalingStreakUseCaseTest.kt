package com.wallstreet.domain.usecase.reminder

import com.wallstreet.domain.model.Trade
import com.wallstreet.testutil.TradeFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

class JournalingStreakUseCaseTest {

    private val useCase = JournalingStreakUseCase()

    // Anchor every case on the *next* Wednesday from whenever the suite runs, so fixture dates
    // are deterministic relative to each other without hardcoding a real calendar date.
    private val wednesday: LocalDate =
        LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.WEDNESDAY))

    /** A trade logged `daysAgoFromWednesday` calendar days before the fixed [wednesday] anchor. */
    private fun tradeAt(daysAgoFromWednesday: Long): Trade =
        Trade(tradeDate = TradeFixtures.epochFor(daysAgoFromWednesday, base = wednesday), profitLoss = 10.0)

    @Test
    fun `no trades at all is not logged today with zero streak`() {
        val result = useCase(emptyList(), today = wednesday)
        assertFalse(result.loggedToday)
        assertEquals(0, result.currentStreak)
    }

    @Test
    fun `a trade today is logged today and counts as day one of the streak`() {
        val trades = listOf(tradeAt(0))
        val result = useCase(trades, today = wednesday)
        assertTrue(result.loggedToday)
        assertEquals(1, result.currentStreak)
    }

    @Test
    fun `no trade today but three prior consecutive weekdays gives an at-risk streak of three`() {
        // Wed = today (not logged). Tue, Mon, and the Friday before all logged.
        val trades = listOf(
            tradeAt(1), // Tue
            tradeAt(2), // Mon
            tradeAt(5), // Fri
        )
        val result = useCase(trades, today = wednesday)
        assertFalse(result.loggedToday)
        assertEquals(3, result.currentStreak)
    }

    @Test
    fun `a weekend gap does not break the streak`() {
        // Today Wed logged; Tue, Mon logged; the Friday before (across the weekend) also logged.
        val trades = listOf(
            tradeAt(0), // Wed (today)
            tradeAt(1), // Tue
            tradeAt(2), // Mon
            tradeAt(5), // Fri (weekend in between has no trades and doesn't break it)
        )
        val result = useCase(trades, today = wednesday)
        assertTrue(result.loggedToday)
        assertEquals(4, result.currentStreak)
    }

    @Test
    fun `a real weekday gap stops the streak`() {
        // Today Wed logged, Tue logged, but Monday is missing -> streak is just Wed+Tue = 2,
        // even though there's an older trade further back that would otherwise extend it.
        val trades = listOf(
            tradeAt(0), // Wed (today)
            tradeAt(1), // Tue
            tradeAt(5), // Fri (unreachable: Monday gap stops the walk before we get here)
        )
        val result = useCase(trades, today = wednesday)
        assertTrue(result.loggedToday)
        assertEquals(2, result.currentStreak)
    }
}
