package com.wallstreet.core.util

import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TradeCalculatorTest {

    @Test
    fun `long and short profits mirror each other`() {
        assertEquals(1500.0, TradeCalculator.grossPnl(TradeType.LONG, 150.0, 165.0, 100.0), 1e-9)
        assertEquals(-1500.0, TradeCalculator.grossPnl(TradeType.SHORT, 150.0, 165.0, 100.0), 1e-9)
    }

    @Test
    fun `gold lots use the contract size`() {
        // 0.05 lot of XAUUSD (100 oz a lot), 2400.00 -> 2412.50 is 12.5 * 5 oz.
        val pnl = TradeCalculator.netPnl(TradeType.LONG, 2400.0, 2412.5, 0.05, multiplier = 100.0, fees = 0.35)
        assertEquals(62.15, pnl, 1e-9)
    }

    @Test
    fun `a stop on the winning side is not a stop`() {
        assertTrue(TradeCalculator.isStopValid(TradeType.LONG, 100.0, 95.0))
        assertFalse(TradeCalculator.isStopValid(TradeType.LONG, 100.0, 105.0))
        assertTrue(TradeCalculator.isStopValid(TradeType.SHORT, 100.0, 105.0))
        assertNull(TradeCalculator.riskAmount(TradeType.LONG, 100.0, 105.0, 10.0))
        assertNull(TradeCalculator.riskAmount(TradeType.LONG, 100.0, 100.0, 10.0))
        assertNull(TradeCalculator.riskAmount(TradeType.LONG, 100.0, null, 10.0))
    }

    @Test
    fun `planned reward to risk needs both levels on the right side`() {
        assertEquals(3.0, TradeCalculator.plannedRewardRisk(TradeType.LONG, 100.0, 95.0, 115.0)!!, 1e-9)
        assertEquals(2.0, TradeCalculator.plannedRewardRisk(TradeType.SHORT, 100.0, 105.0, 90.0)!!, 1e-9)
        assertNull(TradeCalculator.plannedRewardRisk(TradeType.LONG, 100.0, 95.0, 98.0))
    }

    @Test
    fun `position size loses exactly the chosen amount at the stop`() {
        val size = TradeCalculator.positionSize(riskMoney = 1000.0, entry = 250.0, stop = 245.0)!!
        assertEquals(200.0, size, 1e-9)
        assertEquals(1000.0, TradeCalculator.riskAmount(TradeType.LONG, 250.0, 245.0, size)!!, 1e-9)
        assertNull(TradeCalculator.positionSize(1000.0, 250.0, 250.0))
        assertNull(TradeCalculator.positionSize(0.0, 250.0, 245.0))
    }

    @Test
    fun `R multiple is net of fees`() {
        val trade = Trade(
            entryPrice = 100.0, exitPrice = 120.0, quantity = 10.0, stopLoss = 90.0,
            fees = 10.0, profitLoss = 190.0,
        )
        assertEquals(100.0, trade.riskAmount!!, 1e-9)
        assertEquals(1.9, trade.rMultiple!!, 1e-9)
        assertEquals(190.0, trade.calculateProfitLoss()!!, 1e-9)
    }

    @Test
    fun `open trades have no result and backwards clock times have no holding time`() {
        val open = Trade(entryPrice = 100.0, quantity = 1.0, stopLoss = 90.0)
        assertNull(open.rMultiple)
        assertNull(open.calculateProfitLoss())
        assertNull(Trade(entryTime = 2000L, exitTime = 1000L).holdingMillis)
        assertEquals(500L, Trade(entryTime = 1000L, exitTime = 1500L).holdingMillis)
    }

    @Test
    fun `money formatting keeps cents only when they matter`() {
        assertEquals("+$0.45", 0.45.formatPnl("$"))
        assertEquals("-$12.50", (-12.5).formatPnl("$"))
        assertEquals("+₹12", 12.0.formatPnl("₹"))
        assertEquals("+₹500", 500.0.formatPnl("₹"))
        assertEquals("-₹1,000", (-1000.0).formatPnl("₹"))
        assertEquals("+$100", 99.999.formatPnl("$"))
    }

    @Test
    fun `win rate ignores open trades`() {
        val trades = listOf(
            Trade(profitLoss = 10.0), Trade(profitLoss = -5.0),
            Trade(profitLoss = null), Trade(profitLoss = null),
        )
        assertEquals(50.0, trades.calculateWinRate(), 1e-9)
    }
}
