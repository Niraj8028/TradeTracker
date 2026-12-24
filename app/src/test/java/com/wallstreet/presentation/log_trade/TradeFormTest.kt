package com.wallstreet.presentation.log_trade

import com.wallstreet.domain.model.Strategy
import com.wallstreet.domain.model.TradeEmotion
import com.wallstreet.domain.model.TradeType
import com.wallstreet.domain.model.TradingPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class TradeFormTest {

    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 3, 2)
    private val now: Instant = day.atTime(18, 0).atZone(zone).toInstant()

    private val filled = LogTradeUiState(
        symbol = "xauusd ", quantity = "0.05", entryPrice = "2400", exitPrice = "2412.5", stopLoss = "2395",
        target = "2420", fees = "0.35", multiplier = "100", day = day, entryTime = LocalTime.of(10, 15),
        exitTime = LocalTime.of(11, 0), emotion = TradeEmotion.CALM, followedPlan = true, rating = 4,
        selectedMistakes = setOf("FOMO"), comments = "note", selectedStrategy = Strategy(id = "s", name = "Breakout"),
    )

    @Test
    fun `a filled form becomes a complete trade`() {
        val t = TradeForm.toTrade(filled, "u1", "/img", now = now, zone = zone)
        assertEquals("XAUUSD", t.symbol)
        assertEquals(62.15, t.profitLoss!!, 1e-9)
        assertEquals(2395.0, t.stopLoss!!, 1e-9)
        assertEquals(day.atTime(10, 15).atZone(zone).toInstant().toEpochMilli(), t.entryTime)
        assertEquals(t.entryTime, t.tradeDate)
        assertEquals(now.toEpochMilli(), t.createAt)
        assertEquals("s", t.strategyId)
        assertEquals("/img", t.imageUrl)
    }

    @Test
    fun `editing a trade and saving it untouched changes nothing`() {
        val saved = TradeForm.toTrade(filled, "u1", "/img", now = now, zone = zone).copy(id = "id1")
        val form = TradeForm.fromTrade(saved, listOf(Strategy(id = "s", name = "Breakout")), zone = zone)
        assertFalse(TradeForm.validate(form, zone).hasErrors)
        assertEquals(saved, TradeForm.toTrade(form, "someone else", "/img", saved, Instant.now(), zone))
    }

    @Test
    fun `a trade without a clock time keeps its moment when edited and midday when moved`() {
        val saved = TradeForm.toTrade(filled.copy(entryTime = null, exitTime = null), "u1", null, now = now, zone = zone)
        assertEquals("logged today, so it's now", now.toEpochMilli(), saved.tradeDate)
        val form = TradeForm.fromTrade(saved.copy(id = "x"), emptyList(), zone = zone)
        assertEquals(saved.tradeDate, TradeForm.toTrade(form, "u1", null, saved, now, zone).tradeDate)
        val moved = TradeForm.toTrade(form.copy(day = day.minusDays(3)), "u1", null, saved, now, zone)
        assertEquals(day.minusDays(3).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), moved.tradeDate)
    }

    @Test
    fun `a deleted strategy stays on the trade`() {
        val saved = TradeForm.toTrade(filled, "u1", null, now = now, zone = zone)
        assertEquals("Breakout", TradeForm.fromTrade(saved, emptyList(), zone = zone).selectedStrategy!!.name)
    }

    @Test
    fun `stops and targets must be on the right side`() {
        fun check(type: TradeType, stop: String, target: String) =
            TradeForm.validate(filled.copy(tradeType = type, stopLoss = stop, target = target), zone)
        assertFalse(check(TradeType.LONG, "2395", "2420").hasErrors)
        assertNotNull(check(TradeType.LONG, "2405", "2420").stopLossError)
        assertNotNull(check(TradeType.LONG, "2395", "2390").targetError)
        assertFalse(check(TradeType.SHORT, "2405", "2390").hasErrors)
        assertNotNull(check(TradeType.SHORT, "2395", "2390").stopLossError)
        assertFalse("both are optional", check(TradeType.LONG, "", "").hasErrors)
    }

    @Test
    fun `required fields, tiny crypto sizes and impossible times`() {
        val empty = TradeForm.validate(LogTradeUiState(), zone)
        assertNotNull(empty.symbolError)
        assertNotNull(empty.quantityError)
        assertNotNull(empty.entryPriceError)
        assertNull("an open trade is fine", empty.exitPriceError)
        assertNull(TradeForm.validate(filled.copy(quantity = "0.0005"), zone).quantityError)
        assertNotNull(TradeForm.validate(filled.copy(exitTime = LocalTime.of(9, 0)), zone).timeError)
        assertNull(TradeForm.validate(filled.copy(exitTime = LocalTime.of(9, 0), exitDay = day.plusDays(1)), zone).timeError)
    }

    @Test
    fun `an exit time without an exit price is ignored`() {
        val t = TradeForm.toTrade(filled.copy(exitPrice = ""), "u1", null, now = now, zone = zone)
        assertNull(t.exitTime)
        assertNull(t.profitLoss)
    }

    @Test
    fun `typing accepts five decimals and a decimal comma`() {
        assertEquals("1.08455", TradeForm.cleanDecimal("1.08455"))
        assertEquals("1.5", TradeForm.cleanDecimal("1,5"))
        assertEquals("", TradeForm.cleanDecimal(""))
        assertEquals(".", TradeForm.cleanDecimal("."))
        assertNull(TradeForm.cleanDecimal("1.2.3"))
        assertNull(TradeForm.cleanDecimal("-1"))
        assertEquals("0.00000012", TradeForm.plain(0.00000012))
        assertEquals("1500000", TradeForm.plain(1500000.0))
    }

    @Test
    fun `size advice follows the plan and never rounds up`() {
        val plan = TradingPlan(accountSize = 100_000.0, riskPerTradePercent = 1.0)
        val state = LogTradeUiState(entryPrice = "250", stopLoss = "247", plan = plan)
        // 1000 / 3 = 333.33
        assertEquals(333.0, TradeForm.live(state).suggestedQuantity!!, 1e-9)
        assertTrue(TradeForm.live(state.copy(quantity = "400")).overPlanRisk)
        assertFalse(TradeForm.live(state.copy(quantity = "333")).overPlanRisk)
        assertNull("no stop, no advice", TradeForm.live(state.copy(stopLoss = "")).suggestedQuantity)
        assertNull("no plan, no advice", TradeForm.live(state.copy(plan = TradingPlan())).suggestedQuantity)
        assertEquals(1.99, TradeForm.roundSize(1.999)!!, 1e-9)
        assertEquals(0.06999, TradeForm.roundSize(0.069999)!!, 1e-9)
        assertNull(TradeForm.roundSize(0.000001))
    }

    @Test
    fun `live numbers match what gets saved`() {
        val live = TradeForm.live(filled)
        assertEquals(62.15, live.netPnl!!, 1e-9)
        assertEquals(25.0, live.risk!!, 1e-9)
        assertEquals(62.15 / 25.0, live.resultR!!, 1e-9)
        assertEquals(4.0, live.plannedRewardRisk!!, 1e-9)
    }
}
