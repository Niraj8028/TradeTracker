package com.wallstreet.domain.analytics

import com.wallstreet.domain.usecase.home.GetHomeStateUsecase
import com.wallstreet.testutil.SessionFixtures.MONDAY
import com.wallstreet.testutil.SessionFixtures.session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class PerformanceMetricsTest {

    /** +100, -50, +200, -50, 0 and one open trade, over two days. */
    private val sample = listOf(
        session(100.0, hour = 9),
        session(-50.0, hour = 10),
        session(200.0, hour = 11),
        session(-50.0, day = MONDAY.plusDays(1), hour = 9),
        session(0.0, day = MONDAY.plusDays(1), hour = 10),
        session(null, day = MONDAY.plusDays(1), hour = 11),
    )

    @Test
    fun `core figures match a hand calculation`() {
        val m = PerformanceMetrics.of(sample)
        assertEquals(5, m.closedCount)
        assertEquals(1, m.openCount)
        assertEquals(listOf(2, 2, 1), listOf(m.wins, m.losses, m.breakevens))
        assertEquals(200.0, m.netPnl, 1e-9)
        assertEquals(40.0, m.winRate, 1e-9)
        assertEquals(150.0, m.avgWin, 1e-9)
        assertEquals(50.0, m.avgLoss, 1e-9)
        assertEquals(3.0, m.payoffRatio!!, 1e-9)
        assertEquals(3.0, m.profitFactor!!, 1e-9)
        assertEquals(40.0, m.expectancy, 1e-9)
        assertEquals(0.0, m.medianPnl, 1e-9)
        assertEquals(25.0, m.breakEvenWinRate!!, 1e-9)
        assertEquals(15.0, m.winRateMargin!!, 1e-9)
        assertEquals(200.0 / 300.0 * 100, m.bestTradeShare!!, 1e-9)
    }

    @Test
    fun `day figures count days, not trades`() {
        val m = PerformanceMetrics.of(sample)
        assertEquals(2, m.tradingDays)
        assertEquals(1, m.greenDays)
        assertEquals(1, m.redDays)
        assertEquals(250.0, m.bestDayPnl, 1e-9)
        assertEquals(-50.0, m.worstDayPnl, 1e-9)
        assertEquals(2.5, m.avgTradesPerDay, 1e-9)
    }

    @Test
    fun `nothing divides by zero on an empty or one-sided history`() {
        val empty = PerformanceMetrics.of(emptyList())
        assertFalse(empty.hasTrades)
        assertNull(empty.profitFactor)
        assertNull(empty.breakEvenWinRate)
        assertNull(empty.recoveryFactor)

        val onlyWins = PerformanceMetrics.of(List(3) { session(10.0, minute = it) })
        assertNull(onlyWins.profitFactor)
        assertNull(onlyWins.payoffRatio)
        assertEquals(100.0, onlyWins.winRate, 1e-9)
        assertNull(onlyWins.worstTrade)
    }

    @Test
    fun `win rate range is wide on few trades and narrow on many`() {
        val few = wilsonInterval(6, 10)
        val many = wilsonInterval(600, 1000)
        // Reference values for Wilson at 95%.
        assertEquals(31.3, few.first, 0.1)
        assertEquals(83.2, few.second, 0.1)
        assertEquals(56.9, many.first, 0.1)
        assertEquals(63.0, many.second, 0.1)
        assertEquals(0.0 to 0.0, wilsonInterval(0, 0))
    }

    @Test
    fun `sqn needs thirty trades`() {
        val pattern = List(29) { session(if (it % 2 == 0) 20.0 else -10.0, minute = it) }
        assertNull(PerformanceMetrics.of(pattern).sqn)
        val m = PerformanceMetrics.of(pattern + session(-10.0, minute = 40))
        assertNotNull(m.sqn)
        assertEquals(m.expectancy / m.stdDev * sqrt(30.0), m.sqn!!, 1e-9)
    }

    @Test
    fun `the journal screen and analytics agree on the win rate`() {
        val home = GetHomeStateUsecase()(sample)
        val deep = PerformanceMetrics.of(sample)
        assertEquals(deep.winRate, home.winRate, 1e-9)
        assertEquals(deep.netPnl, home.totalPnl, 1e-9)
        assertEquals(1, home.openTrades)
        assertEquals(6, home.totalTrades)
    }

    @Test
    fun `fees are reported and already taken off the result`() {
        val m = PerformanceMetrics.of(listOf(session(90.0, fees = 10.0), session(-60.0, fees = 10.0, minute = 1)))
        assertEquals(20.0, m.fees, 1e-9)
        assertEquals(30.0, m.netPnl, 1e-9)
    }

    @Test
    fun `current streak is signed`() {
        val trades = listOf(100.0, -1.0, -1.0, -1.0).mapIndexed { i, p -> session(p, minute = i) }
        assertEquals(-3, PerformanceMetrics.of(trades).currentStreak)
        assertTrue(PerformanceMetrics.of(trades.take(1)).currentStreak == 1)
    }
}
