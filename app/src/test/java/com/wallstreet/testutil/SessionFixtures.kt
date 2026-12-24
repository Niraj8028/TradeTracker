package com.wallstreet.testutil

import com.wallstreet.core.util.TradeCalculator
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeEmotion
import com.wallstreet.domain.model.TradeType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Trades with real clock times, stops and prices, for the analyses that depend on them. */
object SessionFixtures {

    val MONDAY: LocalDate = LocalDate.of(2026, 3, 2)

    fun at(day: LocalDate, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(day, java.time.LocalTime.of(hour, minute))
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /**
     * A long at 100 with the exit chosen to give [pnl]. With [stop] = 90 and [qty] = 1 the risk
     * is 10, so a pnl of 20 is +2R.
     */
    fun session(
        pnl: Double?,
        day: LocalDate = MONDAY,
        hour: Int = 10,
        minute: Int = 0,
        holdMinutes: Long? = null,
        stop: Double? = null,
        target: Double? = null,
        qty: Double = 1.0,
        fees: Double = 0.0,
        symbol: String = "NIFTY",
        mistakes: List<String> = emptyList(),
        emotion: TradeEmotion? = null,
        followedPlan: Boolean? = null,
        rating: Int? = null,
        type: TradeType = TradeType.LONG,
        id: String = "$day-$hour-$minute-$symbol-$pnl",
    ): Trade {
        val direction = if (type == TradeType.LONG) 1 else -1
        val exit = pnl?.let { 100.0 + direction * (it + fees) / qty }
        val entryTime = at(day, hour, minute)
        return Trade(
            id = id,
            symbol = symbol,
            entryPrice = 100.0,
            exitPrice = exit,
            quantity = qty,
            tradeType = type,
            tradeDate = entryTime,
            profitLoss = exit?.let { TradeCalculator.netPnl(type, 100.0, it, qty, 1.0, fees) },
            userId = "u1",
            mistakes = mistakes,
            createAt = entryTime,
            stopLoss = stop,
            target = target,
            fees = fees,
            entryTime = entryTime,
            exitTime = holdMinutes?.let { entryTime + it * 60_000 },
            emotion = emotion,
            followedPlan = followedPlan,
            rating = rating,
        )
    }
}
