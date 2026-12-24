package com.wallstreet.domain.analytics

import com.wallstreet.domain.model.TradeEmotion
import com.wallstreet.testutil.SessionFixtures.MONDAY
import com.wallstreet.testutil.SessionFixtures.session
import com.wallstreet.testutil.TradeFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class BehaviourAndTimingTest {

    @Test
    fun `after a loss only looks at the same day`() {
        val trades = listOf(
            session(-10.0, hour = 9),
            session(-20.0, hour = 10),
            session(-30.0, hour = 11),
            // First trade next day: yesterday's losses don't carry over.
            session(50.0, day = MONDAY.plusDays(1), hour = 9),
            session(5.0, day = MONDAY.plusDays(1), hour = 10),
        )
        val b = BehaviourAnalysis.of(trades)
        assertEquals(2, b.afterLoss!!.count)
        assertEquals(-50.0, b.afterLoss!!.netPnl, 1e-9)
        assertEquals(1, b.afterWin!!.count)
        assertEquals(1, b.afterLossStreak!!.count)
        assertEquals(-30.0, b.afterLossStreak!!.netPnl, 1e-9)
    }

    @Test
    fun `growing the position after losses shows up as a ratio`() {
        val trades = (0 until 6).flatMap { d ->
            val day = MONDAY.plusDays(d.toLong())
            listOf(session(-10.0, day = day, hour = 9, qty = 1.0), session(5.0, day = day, hour = 10, qty = 2.0))
        }
        assertEquals(2.0, BehaviourAnalysis.of(trades).sizeAfterLossRatio!!, 1e-9)
        assertNull("too few to call it a habit", BehaviourAnalysis.of(trades.take(4)).sizeAfterLossRatio)
    }

    @Test
    fun `trade order and busy days`() {
        val busy = (0 until 7).map { session(if (it < 3) 10.0 else -5.0, hour = 9 + it) }
        val quiet = listOf(session(20.0, day = MONDAY.plusDays(1)))
        val b = BehaviourAnalysis.of(busy + quiet)
        assertEquals(listOf(2, 1, 1, 1, 3), b.byTradeOfDay.map { it.count })
        assertEquals("5th or later", b.byTradeOfDay.last().label)
        assertEquals(listOf("1–2 trades", "6–10 trades"), b.byDailyCount.map { it.label })
        assertEquals("counts days", 1, b.byDailyCount.last().count)
        assertEquals(10.0, b.byDailyCount.last().netPnl, 1e-9)
    }

    @Test
    fun `emotion, plan and rating groups only cover trades that have them`() {
        val b = BehaviourAnalysis.of(
            listOf(
                session(10.0, minute = 1, emotion = TradeEmotion.CALM, followedPlan = true, rating = 5),
                session(-10.0, minute = 2, emotion = TradeEmotion.GREEDY, followedPlan = false, rating = 1),
                session(3.0, minute = 3),
            )
        )
        assertEquals(listOf("Calm", "Greedy"), b.byEmotion.map { it.label })
        assertEquals(10.0, b.followedPlan!!.netPnl, 1e-9)
        assertEquals(-10.0, b.brokePlan!!.netPnl, 1e-9)
        assertEquals(listOf("★★★★★", "★"), b.byRating.map { it.label })
        val empty = BehaviourAnalysis.of(emptyList())
        assertNull(empty.afterLoss)
        assertTrue(empty.byTradeOfDay.isEmpty())
    }

    @Test
    fun `hours come from real clock times only`() {
        val timed = listOf(session(10.0, hour = 9), session(-4.0, hour = 9, minute = 30), session(7.0, hour = 14))
        val dateOnly = TradeFixtures.trade(pnl = 99.0)
        val t = TimingAnalysis.of(timed + dateOnly)
        assertEquals(listOf("9 AM", "2 PM"), t.byHour.map { it.label })
        assertEquals(6.0, t.byHour.first().netPnl, 1e-9)
        assertEquals(3, t.timedTrades)
        assertEquals(4, t.closedTrades)
        assertEquals("12 AM", TimingAnalysis.hourLabel(0))
        assertEquals("12 PM", TimingAnalysis.hourLabel(12))
    }

    @Test
    fun `holding time buckets and the loser ratio`() {
        val t = TimingAnalysis.of(
            listOf(
                session(10.0, hour = 9, holdMinutes = 4),
                session(10.0, hour = 10, holdMinutes = 5),
                session(-10.0, hour = 11, holdMinutes = 60),
                session(-10.0, hour = 13, holdMinutes = 30 * 60),
            )
        )
        assertEquals(listOf("Under 5 min", "5–15 min", "1–4 hours", "1–5 days"), t.byHoldingTime.map { it.label })
        assertEquals(4, t.byHoldingTime.sumOf { it.count })
        assertEquals((60.0 + 1800.0) / 2 / 4.5, t.loserHoldRatio!!, 1e-6)
    }

    @Test
    fun `months are newest first`() {
        val t = TimingAnalysis.of(
            listOf(session(10.0), session(-3.0, day = MONDAY.plusMonths(1)), session(4.0, day = MONDAY.plusDays(1)))
        )
        assertEquals(listOf(YearMonth.of(2026, 4), YearMonth.of(2026, 3)), t.byMonth.map { it.month })
        assertEquals(14.0, t.byMonth.last().stat.netPnl, 1e-9)
        assertEquals("Mar 2026", t.byMonth.last().stat.label)
    }
}
