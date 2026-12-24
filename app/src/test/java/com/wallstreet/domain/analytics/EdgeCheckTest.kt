package com.wallstreet.domain.analytics

import com.wallstreet.domain.model.TradeType
import com.wallstreet.domain.model.TrendDirection
import com.wallstreet.testutil.SessionFixtures.MONDAY
import com.wallstreet.testutil.SessionFixtures.session
import com.wallstreet.testutil.TradeFixtures.trade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeCheckTest {

    private fun of(vararg pnls: Double) = EdgeCheck.of(pnls.map { trade(pnl = it) })

    private fun alternating(n: Int, win: Double, loss: Double) =
        EdgeCheck.of(List(n) { trade(pnl = if (it % 2 == 0) win else loss) })!!

    @Test
    fun `one trade says nothing, a few are too early`() {
        assertNull(of(100.0))
        val early = of(100.0, 120.0, 90.0)!!
        assertEquals(EdgeVerdict.TOO_EARLY, early.verdict)
        assertEquals(17, early.moreTradesNeeded)
    }

    @Test
    fun `open trades are not counted`() {
        assertNull(EdgeCheck.of(listOf(trade(pnl = 50.0), trade(pnl = null))))
    }

    @Test
    fun `steady results settle it in both directions`() {
        assertEquals(EdgeVerdict.MAKING_MONEY, alternating(40, win = 100.0, loss = -20.0).verdict)
        assertEquals(EdgeVerdict.LOSING_MONEY, alternating(40, win = 20.0, loss = -100.0).verdict)
        assertNull(alternating(40, win = 100.0, loss = -20.0).moreTradesNeeded)
    }

    @Test
    fun `the range matches the textbook formula`() {
        // 100 trades of +60 / -40: mean 10, sample deviation 50.2519, margin 1.96 * 5.02519.
        val edge = alternating(100, win = 60.0, loss = -40.0)
        assertEquals(10.0, edge.average, 1e-9)
        assertEquals(10.0 - 9.849369, edge.low, 1e-4)
        assertEquals(10.0 + 9.849369, edge.high, 1e-4)
        assertEquals(EdgeVerdict.MAKING_MONEY, edge.verdict)
    }

    @Test
    fun `an unclear result says how many more trades would settle it, and that number does`() {
        val edge = alternating(30, win = 60.0, loss = -40.0)
        assertEquals(EdgeVerdict.UNCLEAR, edge.verdict)
        val more = edge.moreTradesNeeded!!
        assertTrue("needs $more", more in 60..80)
        val later = 30 + more + 4
        assertEquals(EdgeVerdict.MAKING_MONEY, alternating(later + later % 2, win = 60.0, loss = -40.0).verdict)
    }

    @Test
    fun `break-even results never promise that more trades will help`() {
        val edge = alternating(40, win = 50.0, loss = -50.0)
        assertEquals(EdgeVerdict.UNCLEAR, edge.verdict)
        assertNull(edge.moreTradesNeeded)
        assertNull(alternating(40, win = 51.0, loss = -50.0).moreTradesNeeded)
    }

    // ---- When it works ----

    @Test
    fun `finds the good and the bad conditions, best average first`() {
        val mornings = List(6) { session(50.0, day = MONDAY.plusDays(7L * it), hour = 9) }
        val afternoons = List(6) { session(-30.0, day = MONDAY.plusDays(7L * it + 1), hour = 14, type = TradeType.SHORT) }
        val fit = ConditionFit.of(mornings + afternoons)
        assertEquals(setOf("Mondays", "Entered at 9 AM", "Long trades"), fit.best.map { it.label }.toSet())
        assertEquals(setOf("Tuesdays", "Entered at 2 PM", "Short trades"), fit.worst.map { it.label }.toSet())
    }

    @Test
    fun `a category with a single group or a handful of trades is left out`() {
        // Everything is long, on NIFTY, on a Monday at 10: no condition to compare with another.
        assertTrue(ConditionFit.of(List(8) { session(10.0, day = MONDAY.plusDays(7L * it)) }).isEmpty)
        val few = List(4) { session(10.0, symbol = "TCS") } + List(4) { session(-10.0) }
        assertTrue(ConditionFit.of(few).isEmpty)
    }

    @Test
    fun `market trend only counts trades where it was noted`() {
        val up = List(5) { session(20.0, day = MONDAY.plusDays(7L * it)).copy(trendDirection = TrendDirection.UP) }
        val down = List(5) { session(-20.0, day = MONDAY.plusDays(7L * it)).copy(trendDirection = TrendDirection.DOWN) }
        val unknown = List(5) { session(500.0, day = MONDAY.plusDays(7L * it)) }
        val fit = ConditionFit.of(up + down + unknown)
        assertEquals(listOf("Market going up"), fit.best.map { it.label })
        assertEquals(listOf("Market going down"), fit.worst.map { it.label })
    }
}
