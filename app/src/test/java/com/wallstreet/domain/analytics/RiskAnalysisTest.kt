package com.wallstreet.domain.analytics

import com.wallstreet.testutil.SessionFixtures.MONDAY
import com.wallstreet.testutil.SessionFixtures.session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskAnalysisTest {

    @Test
    fun `R multiples need a stop`() {
        assertNull(RMultipleAnalysis.of(listOf(session(10.0))))
        assertNull(RMultipleAnalysis.of(emptyList()))
    }

    @Test
    fun `R figures match a hand calculation`() {
        // Risk is 10 on every stopped trade: +2R, -1R, -3R, +0.5R, and one without a stop.
        val r = RMultipleAnalysis.of(
            listOf(
                session(20.0, stop = 90.0, target = 130.0, minute = 0),
                session(-10.0, stop = 90.0, target = 110.0, minute = 1),
                session(-30.0, stop = 90.0, minute = 2),
                session(5.0, stop = 90.0, minute = 3),
                session(7.0, minute = 4),
            )
        )!!
        assertEquals(4, r.measuredTrades)
        assertEquals(80.0, r.stopCoverage, 1e-9)
        assertEquals(-1.5, r.totalR, 1e-9)
        assertEquals(-0.375, r.avgR, 1e-9)
        assertEquals(1.25, r.avgWinR!!, 1e-9)
        assertEquals(-2.0, r.avgLossR!!, 1e-9)
        assertEquals(2.0, r.plannedRewardRisk!!, 1e-9)
        assertEquals(1, r.overrunCount)
        assertEquals(20.0, r.overrunCost, 1e-9)
    }

    @Test
    fun `every measured trade lands in exactly one R bucket`() {
        val pnls = listOf(-45.0, -20.0, -15.0, -10.0, -5.0, 0.0, 5.0, 10.0, 15.0, 20.0, 25.0, 30.0, 31.0)
        val r = RMultipleAnalysis.of(pnls.mapIndexed { i, p -> session(p, stop = 90.0, minute = i) })!!
        assertEquals(pnls.size, r.bins.sumOf { it.count })
        assertEquals(listOf(2, 2, 1, 3, 2, 2, 1), r.bins.map { it.count })
        assertEquals(listOf(true, true, true, false, false, false, false), r.bins.map { it.isLoss })
    }

    @Test
    fun `drawdown episodes have the right depth, dates and recovery`() {
        val pnls = listOf(100.0, -30.0, -40.0, 20.0, 60.0, -10.0)
        val dd = DrawdownAnalysis.of(pnls.mapIndexed { i, p -> session(p, day = MONDAY.plusDays(i.toLong())) })
        val worst = dd.max!!
        assertEquals(70.0, worst.depth, 1e-9)
        assertEquals(MONDAY.plusDays(1), worst.start)
        assertEquals(MONDAY.plusDays(2), worst.trough)
        assertEquals(MONDAY.plusDays(4), worst.recovered)
        assertEquals(2, worst.tradesToTrough)
        assertEquals(3L, worst.totalDays(MONDAY.plusDays(30)))

        assertEquals(10.0, dd.current, 1e-9)
        assertEquals(2, dd.worstEpisodes.size)
        assertNull(dd.worstEpisodes[1].recovered)
        assertEquals(listOf(0.0, -30.0, -70.0, -50.0, 0.0, -10.0), dd.points.map { it.drawdown })
    }

    @Test
    fun `drawdown agrees with the figure used elsewhere in the app`() {
        val pnls = listOf(-20.0, 50.0, -80.0, 10.0, 200.0, -90.0, 5.0)
        val trades = pnls.mapIndexed { i, p -> session(p, minute = i) }
        assertEquals(PerformanceMetrics.of(trades).maxDrawdown, DrawdownAnalysis.of(trades).max!!.depth, 1e-9)
    }

    @Test
    fun `an unbroken climb has no drawdown`() {
        val dd = DrawdownAnalysis.of(List(4) { session(10.0, minute = it) })
        assertNull(dd.max)
        assertEquals(0.0, dd.current, 1e-9)
        assertNull(DrawdownAnalysis.of(emptyList()).max)
    }

    @Test
    fun `profit distribution splits at zero and keeps outliers`() {
        val pnls = List(30) { (it - 15) * 10.0 } + 100_000.0
        val bins = PnlDistribution.of(pnls.mapIndexed { i, p -> session(p, minute = i % 60, hour = 9 + i / 60) })
        assertEquals(pnls.size, bins.sumOf { it.count })
        assertTrue(bins.any { it.to == 0.0 })
        assertTrue(bins.any { it.from == 0.0 })
        assertEquals(pnls.count { it < 0 }, bins.filter { it.isLoss }.sumOf { it.count })
        assertTrue("one outlier must not stretch the scale", bins.size in 5..15)
    }

    @Test
    fun `distribution survives degenerate data`() {
        assertTrue(PnlDistribution.of(emptyList()).isEmpty())
        assertTrue(PnlDistribution.of(listOf(session(5.0))).isEmpty())
        assertTrue(PnlDistribution.of(List(3) { session(0.0, minute = it) }).isEmpty())
        assertEquals(4, PnlDistribution.of(List(4) { session(10.0, minute = it) }).sumOf { it.count })
        assertEquals(4, PnlDistribution.of(List(4) { session(-10.0, minute = it) }).sumOf { it.count })
    }

    @Test
    fun `bucket widths are round numbers`() {
        assertEquals(2.0, PnlDistribution.niceStep(1.3), 1e-9)
        assertEquals(250.0, PnlDistribution.niceStep(230.0), 1e-9)
        assertEquals(0.5, PnlDistribution.niceStep(0.31), 1e-9)
        assertEquals(10_000.0, PnlDistribution.niceStep(7_200.0), 1e-9)
    }

    @Test
    fun `one loss among many wins still gets its own loss bar`() {
        val trades = List(100) { com.wallstreet.testutil.TradeFixtures.trade(pnl = 50.0 + it) } +
            com.wallstreet.testutil.TradeFixtures.trade(pnl = -30.0)
        val bins = PnlDistribution.of(trades)
        assertEquals(1, bins.filter { it.isLoss }.sumOf { it.count })
        assertEquals(100, bins.filterNot { it.isLoss }.sumOf { it.count })
    }
}
