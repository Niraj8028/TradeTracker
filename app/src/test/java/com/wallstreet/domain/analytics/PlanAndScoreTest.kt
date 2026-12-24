package com.wallstreet.domain.analytics

import com.wallstreet.domain.model.TimePeriod
import com.wallstreet.domain.model.TradingPlan
import com.wallstreet.testutil.SessionFixtures.MONDAY
import com.wallstreet.testutil.SessionFixtures.session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanAndScoreTest {

    private val plan = TradingPlan(accountSize = 1000.0, riskPerTradePercent = 1.0, maxDailyLoss = 30.0, maxTradesPerDay = 3)

    @Test
    fun `hitting the limit is not a breach, trading on is`() {
        val stopped = listOf(session(-30.0, hour = 9, stop = 90.0))
        assertEquals(100.0, PlanAdherence.of(stopped, plan)!!.adherence, 1e-9)

        val carriedOn = stopped + session(-15.0, hour = 10) + session(5.0, hour = 11)
        val a = PlanAdherence.of(carriedOn, plan)!!
        assertEquals(1, a.daysOverLossLimit)
        assertEquals(0, a.daysOverTradeLimit)
        assertEquals(2, a.tradesAfterLimit)
        assertEquals(-10.0, a.pnlAfterLimit, 1e-9)
        assertEquals(0.0, a.adherence, 1e-9)
    }

    @Test
    fun `too many trades and too much risk are counted separately`() {
        val many = (0 until 5).map { session(1.0, hour = 9 + it) }
        val oversized = session(1.0, day = MONDAY.plusDays(1), stop = 90.0, qty = 2.0)
        val exact = session(1.0, day = MONDAY.plusDays(2), stop = 90.0, qty = 1.0)
        val a = PlanAdherence.of(many + oversized + exact, plan)!!
        assertEquals(3, a.tradingDays)
        assertEquals(1, a.daysOverTradeLimit)
        assertEquals(2, a.tradesAfterLimit)
        assertEquals(1, a.oversizedTrades)
        assertEquals(1, a.cleanDays)
    }

    @Test
    fun `an empty plan checks nothing`() {
        assertNull(PlanAdherence.of(listOf(session(1.0)), TradingPlan()))
        assertNull("account size alone is not a limit", PlanAdherence.of(listOf(session(1.0)), TradingPlan(accountSize = 500.0)))
        assertTrue(TradingPlan().isEmpty)
    }

    @Test
    fun `today status moves from clear to near to stop`() {
        fun state(vararg pnls: Double) =
            TodayStatus.of(pnls.mapIndexed { i, p -> session(p, hour = 9 + i) }, plan, MONDAY)

        assertEquals(DayState.CLEAR, state().state)
        assertEquals(DayState.CLEAR, state(10.0).state)
        assertEquals(DayState.NEAR_LIMIT, state(-24.0).state)
        assertEquals(DayState.NEAR_LIMIT, state(5.0, 5.0).state)
        assertEquals(DayState.STOP, state(-31.0).state)
        assertEquals(DayState.STOP, state(1.0, 1.0, 1.0).state)
        assertEquals(6.0, state(-24.0).lossRoomLeft!!, 1e-9)
        assertEquals(0.0, state(-50.0).lossRoomLeft!!, 1e-9)
        assertEquals(30.0, state(100.0).lossRoomLeft!!, 1e-9)
        assertEquals(1, state(5.0, 5.0).tradesLeft)
        assertNull(TodayStatus.of(emptyList(), TradingPlan(), MONDAY).tradesLeft)
        assertEquals("other days don't count", 0, TodayStatus.of(listOf(session(1.0)), plan, MONDAY.plusDays(1)).totalTrades)
    }

    @Test
    fun `score needs ten trades and stays within bounds`() {
        fun score(pnls: List<Double>, stop: Double? = null, mistakes: List<String> = emptyList()): CoachScore? {
            val t = pnls.mapIndexed { i, p -> session(p, minute = i, stop = stop, mistakes = mistakes) }
            return CoachScore.of(t, PerformanceMetrics.of(t), RMultipleAnalysis.of(t))
        }
        assertNull(score(List(9) { 5.0 }))

        val good = score(List(20) { if (it % 2 == 0) 20.0 else -10.0 }, stop = 90.0)!!
        val bad = score(List(20) { if (it % 4 == 0) 5.0 else -20.0 }, mistakes = listOf("FOMO"))!!
        assertTrue("good=${good.total}", good.total >= 80)
        assertTrue("bad=${bad.total}", bad.total < 40)
        assertEquals(ScorePart.entries.size, good.lines.size)
        assertTrue((good.lines + bad.lines).all { it.score in 0..100 })
        assertEquals(1.0, ScorePart.entries.sumOf { it.weight }, 1e-9)
        assertEquals(0, bad.lines.single { it.part == ScorePart.DISCIPLINE }.score)
    }

    @Test
    fun `score interpolation is linear and flat at the ends`() {
        assertEquals(0, CoachScore.scale(-5.0, 0.0 to 0, 10.0 to 100))
        assertEquals(25, CoachScore.scale(2.5, 0.0 to 0, 10.0 to 100))
        assertEquals(100, CoachScore.scale(99.0, 0.0 to 0, 10.0 to 100))
    }

    @Test
    fun `deep analysis splits the periods and compares them`() {
        val today = MONDAY.plusDays(40)
        val now = List(12) { session(10.0, day = today.minusDays(it.toLong())) }
        val before = List(4) { session(-5.0, day = today.minusMonths(1).minusDays(1L + it)) }
        val old = List(5) { session(999.0, day = today.minusMonths(5).minusDays(it.toLong())) }
        val deep = BuildDeepAnalysisUseCase()(now + before + old, TimePeriod.ONE_MONTH, today = today)
        assertEquals(120.0, deep.metrics.netPnl, 1e-9)
        assertEquals(-20.0, deep.previous!!.netPnl, 1e-9)
        assertNotNull(deep.score)
        assertNull("four trades are too few to score", deep.previousScore)

        val all = BuildDeepAnalysisUseCase()(now + before + old, TimePeriod.ALL, today = today)
        assertEquals(21, all.metrics.closedCount)
        assertNull(all.previous)
        assertEquals(0, DeepAnalysis.EMPTY.metrics.closedCount)
    }
}
