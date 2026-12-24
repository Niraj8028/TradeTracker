package com.wallstreet.domain.analytics

import com.wallstreet.domain.model.TradeType
import com.wallstreet.testutil.SessionFixtures.MONDAY
import com.wallstreet.testutil.SessionFixtures.session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatIfAndProjectionTest {

    private val day = listOf(
        session(50.0, hour = 9),
        session(-10.0, hour = 10, mistakes = listOf("FOMO")),
        session(-20.0, hour = 11, mistakes = listOf("FOMO")),
        session(-40.0, hour = 12, mistakes = listOf("Revenge Trade")),
        session(15.0, hour = 13),
    )

    private fun pnl(vararg rules: WhatIfRule) = WhatIfSimulator.simulate(day, rules.toList()).after.netPnl

    @Test
    fun `each rule replays the day correctly`() {
        assertEquals(-5.0, pnl(), 1e-9)
        assertEquals(25.0, pnl(WhatIfRule.SkipMistake("FOMO")), 1e-9)
        assertEquals(65.0, pnl(WhatIfRule.SkipAllMistakes), 1e-9)
        assertEquals(20.0, pnl(WhatIfRule.StopAfterLosses(2)), 1e-9)
        assertEquals(40.0, pnl(WhatIfRule.MaxTradesPerDay(2)), 1e-9)
        assertEquals(0.0, pnl(WhatIfRule.SkipDirection(TradeType.LONG)), 1e-9)
    }

    @Test
    fun `combined rules apply filters before daily limits`() {
        // Without FOMO the day is +50, -40, +15; two trades allowed leaves +10.
        assertEquals(10.0, pnl(WhatIfRule.SkipMistake("FOMO"), WhatIfRule.MaxTradesPerDay(2)), 1e-9)
    }

    @Test
    fun `respecting stops caps losses at the planned risk`() {
        val trades = listOf(session(-35.0, stop = 90.0), session(-8.0, stop = 90.0, minute = 1), session(-50.0, minute = 2))
        val result = WhatIfSimulator.simulate(trades, listOf(WhatIfRule.RespectStops))
        assertEquals(-68.0, result.after.netPnl, 1e-9)
        assertEquals(25.0, result.pnlChange, 1e-9)
        assertEquals(0, result.skippedTrades)
    }

    @Test
    fun `levers are ranked, helpful and backed by enough trades`() {
        val trades = (0 until 4).flatMap { d ->
            day.map { it.copy(id = "$d${it.id}", tradeDate = it.tradeDate + d * 86_400_000L) }
        }
        val levers = WhatIfSimulator.bestLevers(trades)
        assertTrue(levers.isNotEmpty())
        assertEquals(WhatIfRule.SkipAllMistakes, levers.first().rule)
        assertEquals(280.0, levers.first().pnlChange, 1e-9)
        assertEquals(levers.sortedByDescending { it.pnlChange }, levers)
        assertTrue(levers.all { it.pnlChange > 0 && it.affectedTrades >= WhatIfSimulator.MIN_AFFECTED })
        assertTrue(WhatIfSimulator.bestLevers(emptyList()).isEmpty())
        assertTrue("skipping everything is not advice",
            WhatIfSimulator.bestLevers(List(5) { session(-1.0, minute = it, mistakes = listOf("FOMO")) })
                .none { it.rule == WhatIfRule.SkipMistake("FOMO") })
    }

    @Test
    fun `projection is stable, ordered and needs a fair sample`() {
        val results = List(40) { session(if (it % 5 < 2) 30.0 else -12.0, minute = it) }
        assertNull(FutureProjection.of(results.take(FutureProjection.MIN_TRADES - 1)))
        val p = FutureProjection.of(results)!!
        assertEquals(p, FutureProjection.of(results))
        assertEquals(0, p.points.first().trade)
        assertEquals(FutureProjection.HORIZON, p.points.last().trade)
        assertTrue(p.points.all { it.low <= it.mid && it.mid <= it.high })
        // Expected value is 100 * (0.4*30 - 0.6*12) = 480; the median should sit close to it.
        assertEquals(480.0, p.points.last().mid, 60.0)
        assertTrue(p.lossChance in 0.0..15.0)
        assertTrue(p.typicalDrawdown < p.badDrawdown)
        assertTrue(p.typicalLossStreak in 5..12)
    }

    @Test
    fun `a system that always wins has no downside in the projection`() {
        val p = FutureProjection.of(List(25) { session(10.0, minute = it) })
        assertNotNull(p)
        assertEquals(0.0, p!!.lossChance, 1e-9)
        assertEquals(0.0, p.badDrawdown, 1e-9)
        assertEquals(1000.0, p.points.last().mid, 1e-9)
    }
}
