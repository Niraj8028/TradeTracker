package com.wallstreet.domain.analytics

import com.wallstreet.domain.model.ReviewNotes
import com.wallstreet.domain.model.TradingPlan
import com.wallstreet.testutil.SessionFixtures.MONDAY
import com.wallstreet.testutil.SessionFixtures.session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PeriodReviewTest {

    private val week = ReviewPeriod.of(ReviewSpan.WEEK, MONDAY)

    private fun review(vararg trades: com.wallstreet.domain.model.Trade, plan: TradingPlan = TradingPlan()) =
        PeriodReview.of(trades.toList(), week, plan, "₹")

    // ---- Periods ----

    @Test
    fun `weeks run Monday to Sunday and months follow the calendar`() {
        val sunday = MONDAY.plusDays(6)
        assertEquals(week, ReviewPeriod.of(ReviewSpan.WEEK, sunday))
        assertEquals(sunday, week.end)
        assertEquals(MONDAY.minusDays(7), week.previous().start)
        assertEquals(MONDAY.plusDays(7), week.next().start)

        val february = ReviewPeriod.of(ReviewSpan.MONTH, LocalDate.of(2028, 2, 10))
        assertEquals(LocalDate.of(2028, 2, 29), february.end)
        assertEquals("M2028-01", february.previous().key)
        assertEquals("M2028-03", february.next().key)
    }

    @Test
    fun `titles stay clear across months and years`() {
        assertEquals("2 – 8 Mar 2026", ReviewShareText.title(week))
        assertEquals("30 Mar – 5 Apr 2026", ReviewShareText.title(ReviewPeriod.of(ReviewSpan.WEEK, LocalDate.of(2026, 4, 1))))
        assertEquals("28 Dec 2026 – 3 Jan 2027", ReviewShareText.title(ReviewPeriod.of(ReviewSpan.WEEK, LocalDate.of(2027, 1, 1))))
        assertEquals("March 2026", ReviewShareText.title(ReviewPeriod.of(ReviewSpan.MONTH, MONDAY)))
    }

    // ---- Review ----

    @Test
    fun `counts only this week and compares with the one before`() {
        val result = review(
            session(100.0), session(-40.0, day = MONDAY.plusDays(6)),
            session(500.0, day = MONDAY.plusDays(7)), session(30.0, day = MONDAY.minusDays(1)),
        )
        assertEquals(60.0, result.metrics.netPnl, 1e-9)
        assertEquals(30.0, result.previous!!.netPnl, 1e-9)
        assertEquals(listOf("Monday", "Sunday"), result.breakdown.map { it.label })
    }

    @Test
    fun `a month is broken down by the weeks inside it`() {
        val month = ReviewPeriod.of(ReviewSpan.MONTH, MONDAY)
        val trades = listOf(
            session(10.0, day = LocalDate.of(2026, 3, 1)), // a Sunday: its week began in February
            session(20.0, day = LocalDate.of(2026, 3, 3)),
            session(30.0, day = LocalDate.of(2026, 3, 31)),
        )
        val result = PeriodReview.of(trades, month, TradingPlan(), "₹")
        assertEquals(listOf("1 Mar", "2 – 8 Mar", "30 – 31 Mar"), result.breakdown.map { it.label })
        assertNull(result.previous)
    }

    @Test
    fun `an empty or all-open week has nothing to point out`() {
        assertTrue(review().points.isEmpty())
        val open = review(session(null))
        assertTrue(open.points.isEmpty())
        assertFalse(open.metrics.hasTrades)
        assertEquals(1, open.metrics.openCount)
    }

    @Test
    fun `trading past the limit is called out with its cost and a commitment`() {
        val result = review(
            session(-100.0, hour = 10), session(-60.0, hour = 11), session(-30.0, hour = 12),
            plan = TradingPlan(maxDailyLoss = 100.0),
        )
        val point = result.points.first { !it.isGood }
        assertEquals("You kept trading past your limit", point.title)
        assertEquals("2 trades after the limit cost ₹90.", point.detail)
        assertEquals("Stop for the day once I'm down ₹100", point.suggestedFocus)
    }

    @Test
    fun `a trade with two mistakes counts for both, and the costliest comes first`() {
        val result = review(
            session(-300.0, mistakes = listOf("FOMO", "No Stop Loss")),
            session(-50.0, hour = 12, day = MONDAY.plusDays(1), mistakes = listOf("FOMO")),
            session(80.0, day = MONDAY.plusDays(2)),
        )
        val point = result.points.first { it.title.startsWith("FOMO") }
        assertEquals("2 trades tagged with it lost ₹350 in total.", point.detail)
        assertEquals("No FOMO trades", point.suggestedFocus)
    }

    @Test
    fun `a mistake that happened to make money is not called costly`() {
        val result = review(session(100.0, mistakes = listOf("FOMO")), session(-10.0, hour = 12))
        assertTrue(result.points.none { "FOMO" in it.title })
    }

    @Test
    fun `keeping every limit is praised even in a losing week`() {
        val result = review(
            session(-20.0), session(-30.0, day = MONDAY.plusDays(1)),
            plan = TradingPlan(maxDailyLoss = 100.0),
        )
        assertEquals("You kept every limit", result.points.first().title)
    }

    @Test
    fun `at most two good and three bad points`() {
        val trades = (0..4).flatMap { d ->
            val day = MONDAY.plusDays(d.toLong())
            listOf(
                session(-100.0, day, 9, mistakes = listOf("FOMO"), followedPlan = false, fees = 30.0),
                session(-80.0, day, 10, mistakes = listOf("FOMO"), followedPlan = false, fees = 30.0),
                session(60.0, day, 11, symbol = "TCS", followedPlan = true, fees = 30.0),
            )
        }
        val points = PeriodReview.of(trades, week, TradingPlan(maxTradesPerDay = 1), "₹").points
        assertTrue(points.count { it.isGood } in 1..2)
        assertEquals(3, points.count { !it.isGood })
    }

    // ---- Prompt on the Journal ----

    private val lastWeekTrade = session(50.0, day = MONDAY.minusDays(3))
    private val lastWeek = week.previous()

    @Test
    fun `last week is offered until it is reviewed, then its focus is shown`() {
        val due = ReviewPrompt.of(listOf(lastWeekTrade), emptyMap(), MONDAY) as ReviewPrompt.Due
        assertEquals(lastWeek, due.period)
        assertFalse(due.isCurrentWeek)
        assertEquals(1, due.trades)

        val notes = mapOf(lastWeek.key to ReviewNotes(focus = " Fewer trades "))
        assertEquals(ReviewPrompt.Focus("Fewer trades"), ReviewPrompt.of(listOf(lastWeekTrade), notes, MONDAY))
    }

    @Test
    fun `from Friday this week comes first`() {
        val trades = listOf(lastWeekTrade, session(-10.0))
        assertEquals(lastWeek, (ReviewPrompt.of(trades, emptyMap(), MONDAY.plusDays(3)) as ReviewPrompt.Due).period)
        val friday = ReviewPrompt.of(trades, emptyMap(), MONDAY.plusDays(4)) as ReviewPrompt.Due
        assertTrue(friday.isCurrentWeek)
        assertEquals(-10.0, friday.netPnl, 1e-9)
    }

    @Test
    fun `nothing to review and no focus means no card`() {
        assertNull(ReviewPrompt.of(emptyList(), emptyMap(), MONDAY))
        assertNull(ReviewPrompt.of(listOf(session(null, day = MONDAY.minusDays(3))), emptyMap(), MONDAY))
        val reviewedWithoutFocus = mapOf(lastWeek.key to ReviewNotes(wentWell = "Patience"))
        assertNull(ReviewPrompt.of(listOf(lastWeekTrade), reviewedWithoutFocus, MONDAY))
    }

    // ---- Sharing ----

    @Test
    fun `sharing without amounts leaks no money`() {
        val result = review(
            session(20.0, stop = 90.0), session(-10.0, hour = 12, stop = 90.0),
            session(35.0, day = MONDAY.plusDays(1), stop = 90.0),
        )
        val private = ReviewShareText.of(result, "Wait for my setup", "₹", showMoney = false)
        assertFalse("₹" in private)
        assertTrue("Average trade: +1.50R" in private)
        assertTrue("Win rate: 67%" in private)
        assertTrue(private.endsWith("Next week I'll work on: Wait for my setup"))

        val full = ReviewShareText.of(result, "", "₹", showMoney = true)
        assertTrue("Result: +₹45" in full)
        assertTrue("Best day: Tue 3 Mar +₹35" in full)
        assertFalse("Worst day" in full) // Monday was green overall
    }
}
