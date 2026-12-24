package com.wallstreet.domain.insights.detectors

import com.wallstreet.domain.insights.InsightDetector
import com.wallstreet.domain.insights.InsightEngine
import com.wallstreet.domain.insights.copy.InsightThresholds
import com.wallstreet.domain.insights.typicalImpactScale
import com.wallstreet.domain.model.TimePeriod
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeEmotion
import com.wallstreet.testutil.InsightContexts
import com.wallstreet.testutil.SessionFixtures.MONDAY
import com.wallstreet.testutil.SessionFixtures.session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitDetectorsTest {

    private fun ctx(trades: List<Trade>) = InsightContexts.of(trades, period = TimePeriod.ALL)

    private fun InsightDetector.body(trades: List<Trade>): String? = detect(ctx(trades)).singleOrNull()?.body

    private fun days(count: Int, build: (Int) -> List<Trade>): List<Trade> = (0 until count).flatMap(build)
    private fun day(i: Int) = MONDAY.plusDays(i.toLong())

    /** Win, lose, then lose again on tilt with twice the size. */
    private val tilt = days(6) { i ->
        listOf(
            session(40.0, day = day(i), hour = 9),
            session(-10.0, day = day(i), hour = 10),
            session(-30.0, day = day(i), hour = 11, qty = 2.0),
        )
    }

    @Test
    fun `losing on tilt is called out with real numbers`() {
        val body = AfterLossDetector.body(tilt)!!
        assertTrue(body, body.contains("you win 0%"))
        assertTrue(body, body.contains("6 trades"))
        assertTrue(body, body.contains("-$180"))
        assertTrue(SizeAfterLossDetector.body(tilt)!!.contains("2.0x"))
    }

    @Test
    fun `steady traders are left alone`() {
        val steady = days(8) { i ->
            listOf(
                // Start an hour later each day, so no single hour is always the losing one.
                session(20.0, day = day(i), hour = 9 + i, holdMinutes = 30, stop = 90.0),
                session(-10.0, day = day(i), hour = 10 + i, holdMinutes = 30, stop = 90.0),
                session(20.0, day = day(i), hour = 11 + i, holdMinutes = 30, stop = 90.0),
            )
        }
        listOf(
            AfterLossDetector, SizeAfterLossDetector, OvertradingDetector, BrokenPlanDetector, EmotionDetector,
            HoldingLosersDetector, StopOverrunDetector, MissingStopDetector, FeeDragDetector, SymbolLeakDetector,
            WorstHourDetector,
        ).forEach { assertTrue(it.id, it.detect(ctx(steady)).isEmpty()) }
    }

    @Test
    fun `giving it back late in the day is overtrading`() {
        val trades = days(3) { i ->
            (0 until 3).map { session(20.0, day = day(i), hour = 9 + it) } +
                (3 until 6).map { session(-15.0, day = day(i), hour = 9 + it) }
        }
        val body = OvertradingDetector.body(trades)!!
        assertTrue(body, body.contains("+$180") && body.contains("-$135"))
    }

    @Test
    fun `broken plans and bad moods need a fair sample`() {
        val trades = List(5) { session(-10.0, minute = it, followedPlan = false, emotion = TradeEmotion.FRUSTRATED) } +
            List(5) { session(15.0, minute = 10 + it, followedPlan = true, emotion = TradeEmotion.CALM) }
        assertTrue(BrokenPlanDetector.body(trades)!!.contains("average -$10"))
        assertTrue(EmotionDetector.body(trades)!!.contains("Feeling frustrated"))
        assertTrue(EmotionDetector.detect(ctx(trades.take(4))).isEmpty())
    }

    @Test
    fun `holding losers and ignoring stops`() {
        val trades = List(6) { session(10.0, minute = it, holdMinutes = 10, stop = 90.0) } +
            List(6) { session(-25.0, minute = 20 + it, holdMinutes = 40, stop = 90.0) }
        assertTrue(HoldingLosersDetector.body(trades)!!.contains("4.0x"))
        val body = StopOverrunDetector.body(trades)!!
        assertTrue(body, body.startsWith("6 trades") && body.contains("-$90"))
    }

    @Test
    fun `fees, a bad symbol, a bad hour and missing stops`() {
        val trades = List(6) { session(20.0, minute = it, fees = 10.0, symbol = "GOOD") } +
            List(6) { session(-30.0, minute = it, hour = 15, fees = 10.0, symbol = "BAD") }
        assertTrue(FeeDragDetector.body(trades)!!.contains("100%"))
        assertTrue(SymbolLeakDetector.body(trades)!!.startsWith("BAD is costing you: -$180 over 6 trades at a 0%"))
        assertTrue(WorstHourDetector.body(trades)!!.contains("3 PM"))
        assertTrue(MissingStopDetector.body(trades)!!.startsWith("100%"))
    }

    @Test
    fun `money thresholds follow the size of the account`() {
        fun scaled(k: Double) = days(4) { i ->
            listOf(session(1.0 * k, day = day(i * 7), hour = 9), session(-4.0 * k, day = day(i * 7 + 1), hour = 9))
        }
        // The same trading at a hundred times the size must raise the same alerts.
        val small = InsightEngine(analyticsDetectors).run(ctx(scaled(1.0))).all.map { it.id }
        val large = InsightEngine(analyticsDetectors).run(ctx(scaled(100.0))).all.map { it.id }
        assertEquals(small, large)
        assertTrue(small.toString(), "timing.worstDay" in small)
        assertEquals(InsightThresholds.IMPACT_SCALE, typicalImpactScale(emptyList()), 1e-9)
    }

    @Test
    fun `no unfilled placeholders ever reach the screen`() {
        val all = analyticsDetectors.flatMap { it.detect(ctx(tilt)) }
        assertTrue(all.isNotEmpty())
        all.forEach { assertFalse(it.body, it.body.contains('{') || it.body.contains('}')) }
    }
}
