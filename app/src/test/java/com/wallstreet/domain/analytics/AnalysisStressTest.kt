package com.wallstreet.domain.analytics

import com.wallstreet.core.util.TradeCalculator
import com.wallstreet.domain.model.TimePeriod
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeEmotion
import com.wallstreet.domain.model.TradeType
import com.wallstreet.domain.model.TradingPlan
import com.wallstreet.testutil.SessionFixtures.at
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier
import java.time.LocalDate
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.random.Random

/** Throws thousands of odd journals at every analysis: nothing may crash or produce NaN or infinity. */
class AnalysisStressTest {

    private val today = LocalDate.of(2026, 6, 30)
    private val plan = TradingPlan(accountSize = 100_000.0, riskPerTradePercent = 1.0, maxDailyLoss = 500.0, maxTradesPerDay = 3)

    private fun journal(random: Random, size: Int): List<Trade> {
        val style = random.nextInt(6) // some journals only win, only lose, break even, or have one timestamp
        return List(size) { i ->
            val type = if (random.nextBoolean()) TradeType.LONG else TradeType.SHORT
            val entry = listOf(0.00001, 1.08455, 100.0, 24_500.0, 98_000.0)[random.nextInt(5)]
            val move = when (style) {
                0 -> random.nextDouble(0.0, 0.05)
                1 -> -random.nextDouble(0.0, 0.05)
                2 -> 0.0
                else -> random.nextDouble(-0.06, 0.06)
            }
            val exit = if (random.nextInt(8) == 0) null else entry * (1 + if (type == TradeType.LONG) move else -move)
            val quantity = listOf(0.01, 1.0, 75.0, 5_000.0)[random.nextInt(4)]
            val multiplier = if (random.nextInt(5) == 0) 100.0 else 1.0
            val fees = if (random.nextInt(3) == 0) random.nextDouble(0.0, 50.0) else 0.0
            val day = if (style == 3) today else today.minusDays(random.nextLong(0, 420))
            val opened = at(day, if (style == 3) 10 else random.nextInt(0, 24), if (style == 3) 0 else random.nextInt(0, 60))
            val timed = random.nextInt(4) != 0
            Trade(
                id = "$i", symbol = listOf("NIFTY", "XAUUSD", "TCS", "")[random.nextInt(4)],
                entryPrice = entry, exitPrice = exit, quantity = quantity, multiplier = multiplier, fees = fees,
                tradeType = type, tradeDate = opened, createAt = opened, userId = "u1",
                profitLoss = exit?.let { TradeCalculator.netPnl(type, entry, it, quantity, multiplier, fees) },
                // Sometimes a stop at, or on the wrong side of, the entry, as old data may have.
                stopLoss = when (random.nextInt(4)) { 0 -> entry; 1 -> entry * 1.02; 2 -> entry * 0.98; else -> null },
                target = if (random.nextBoolean()) entry * 1.04 else null,
                entryTime = opened.takeIf { timed },
                exitTime = if (timed && exit != null && random.nextBoolean()) opened + random.nextLong(0, 300_000_000) else null,
                mistakes = listOf("FOMO", "Overtrading", "No Stop Loss").filter { random.nextInt(4) == 0 },
                emotion = TradeEmotion.entries.randomOrNull(random)?.takeIf { random.nextBoolean() },
                followedPlan = listOf(true, false, null)[random.nextInt(3)],
                rating = random.nextInt(0, 6).takeIf { it > 0 },
            )
        }
    }

    /** Walks every number reachable from [root]. */
    private fun assertFinite(root: Any?, path: String, seen: IdentityHashMap<Any, Unit> = IdentityHashMap()) {
        when (root) {
            null, is String, is Boolean, is Int, is Long, is Enum<*> -> return
            is Double -> { assertTrue("$path is $root", root.isFinite()); return }
            is Float -> { assertTrue("$path is $root", root.isFinite()); return }
            is Collection<*> -> { root.forEachIndexed { i, v -> assertFinite(v, "$path[$i]", seen) }; return }
            is Map<*, *> -> { root.forEach { (k, v) -> assertFinite(v, "$path[$k]", seen) }; return }
        }
        if (!root.javaClass.name.startsWith("com.wallstreet") || root is Trade || seen.put(root, Unit) != null) return
        root.javaClass.declaredFields.filter { !Modifier.isStatic(it.modifiers) }.forEach { field ->
            field.isAccessible = true
            assertFinite(field.get(root), "$path.${field.name}", seen)
        }
    }

    @Test
    fun `every analysis survives odd journals with finite numbers`() {
        val random = Random(7)
        val sizes = List(300) { random.nextInt(0, 12) } + List(60) { random.nextInt(12, 160) }
        sizes.forEach { size ->
            val trades = journal(random, size)
            TimePeriod.entries.forEach { period ->
                assertFinite(BuildDeepAnalysisUseCase()(trades, period, plan, today), "deep($size, $period)")
            }
            ReviewSpan.entries.forEach { span ->
                val review = PeriodReview.of(trades, ReviewPeriod.of(span, today), plan, "₹")
                assertFinite(review, "review($size, $span)")
                ReviewShareText.of(review, "", "₹", showMoney = true)
            }
            assertFinite(ConditionFit.of(trades), "conditions($size)")
            assertFinite(TodayStatus.of(trades, plan, today), "today($size)")
        }
    }

    @Test
    fun `totals agree however the same trades are sliced`() {
        val random = Random(11)
        repeat(80) {
            val trades = journal(random, random.nextInt(5, 120))
            val deep = BuildDeepAnalysisUseCase()(trades, TimePeriod.ALL, plan, today)
            val closed = trades.filter { it.profitLoss != null }
            val net = closed.sumOf { it.profitLoss!! }
            val tolerance = 1e-6 * maxOf(1.0, closed.sumOf { abs(it.profitLoss!!) })

            assertEquals(net, deep.metrics.netPnl, tolerance)
            assertEquals(net, deep.metrics.grossProfit - deep.metrics.grossLoss, tolerance)
            assertEquals(closed.size, deep.metrics.wins + deep.metrics.losses + deep.metrics.breakevens)
            assertEquals(net, deep.behaviour.byTradeOfDay.sumOf { it.netPnl }, tolerance)
            assertEquals(net, deep.behaviour.byDailyCount.sumOf { it.netPnl }, tolerance)
            assertEquals(net, deep.timing.byMonth.sumOf { it.stat.netPnl }, tolerance)
            if (deep.distribution.isNotEmpty()) {
                assertEquals(deep.metrics.losses, deep.distribution.filter { it.isLoss }.sumOf { it.count })
                assertEquals(closed.size, deep.distribution.sumOf { it.count })
            }

            // The deepest fall from a peak, worked out the slow and obvious way.
            val curve = closed.sortedWith(compareBy({ it.tradeDate }, { it.createAt }, { it.id }))
                .runningFold(0.0) { sum, t -> sum + t.profitLoss!! }
            val worst = curve.indices.maxOf { i -> (i..curve.lastIndex).maxOf { j -> curve[i] - curve[j] } }
            assertEquals(worst, deep.metrics.maxDrawdown, tolerance)
        }
    }

    @Test
    fun `ten thousand trades are analysed in reasonable time`() {
        val trades = journal(Random(3), 10_000).mapIndexed { i, t -> t.copy(id = "$i") }
        BuildDeepAnalysisUseCase()(trades, TimePeriod.ALL, plan, today) // warm up
        val started = System.nanoTime()
        BuildDeepAnalysisUseCase()(trades, TimePeriod.ALL, plan, today)
        val millis = (System.nanoTime() - started) / 1_000_000
        assertTrue("took $millis ms", millis < 3_000)
    }
}
