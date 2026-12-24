package com.wallstreet.presentation.log_trade

import com.wallstreet.core.util.TradeCalculator
import com.wallstreet.domain.model.Strategy
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeType
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** What the typed-in numbers work out to, shown live while the form is being filled. */
data class LiveNumbers(
    val netPnl: Double?,
    val returnPercent: Double?,
    /** Money lost if the stop is hit. */
    val risk: Double?,
    val plannedRewardRisk: Double?,
    val resultR: Double?,
    /** Quantity that risks exactly what the trading plan allows. */
    val suggestedQuantity: Double?,
    /** True when the stop risks more than the plan allows. */
    val overPlanRisk: Boolean,
)

/** Turns the log form into a [Trade] and back. Plain functions, so every rule can be tested. */
object TradeForm {

    private val DECIMAL = Regex("^\\d*\\.?\\d{0,8}$")

    /** Accepts a half-typed number. A decimal comma is read as a point. `null` rejects the key press. */
    fun cleanDecimal(input: String): String? = input.replace(',', '.').takeIf { it.matches(DECIMAL) }

    fun live(state: LogTradeUiState): LiveNumbers {
        val entry = state.entryPrice.toDoubleOrNull()?.takeIf { it > 0 }
        val exit = state.exitPrice.toDoubleOrNull()?.takeIf { it > 0 }
        val quantity = state.quantity.toDoubleOrNull()?.takeIf { it > 0 }
        val stop = state.stopLoss.toDoubleOrNull()?.takeIf { it > 0 }
        val target = state.target.toDoubleOrNull()?.takeIf { it > 0 }
        val multiplier = multiplierOf(state)
        val type = state.tradeType

        val net = if (entry != null && exit != null && quantity != null) {
            TradeCalculator.netPnl(type, entry, exit, quantity, multiplier, feesOf(state))
        } else null
        val risk = if (entry != null && quantity != null) {
            TradeCalculator.riskAmount(type, entry, stop, quantity, multiplier)
        } else null
        val allowed = state.plan.riskPerTrade?.takeIf { it > 0 }

        return LiveNumbers(
            netPnl = net,
            returnPercent = if (entry != null && exit != null) TradeCalculator.returnPercent(type, entry, exit) else null,
            risk = risk,
            plannedRewardRisk = entry?.let { TradeCalculator.plannedRewardRisk(type, it, stop, target) },
            resultR = if (net != null && risk != null) net / risk else null,
            suggestedQuantity = if (allowed != null && entry != null && stop != null &&
                TradeCalculator.isStopValid(type, entry, stop)
            ) TradeCalculator.positionSize(allowed, entry, stop, multiplier)?.let(::roundSize) else null,
            overPlanRisk = allowed != null && risk != null && risk > allowed * 1.005,
        )
    }

    /** Returns [state] with every problem marked on the field it belongs to. */
    fun validate(state: LogTradeUiState, zone: ZoneId = ZoneId.systemDefault()): LogTradeUiState {
        val entry = state.entryPrice.toDoubleOrNull()
        val entryOk = entry != null && entry > 0
        val stop = state.stopLoss.toDoubleOrNull()
        val target = state.target.toDoubleOrNull()
        val long = state.tradeType == TradeType.LONG
        val times = clockTimes(state, zone)

        return state.copy(
            symbolError = if (state.symbol.isBlank()) "Symbol is required" else null,
            quantityError = if ((state.quantity.toDoubleOrNull() ?: 0.0) <= 0) "Enter a quantity above 0" else null,
            entryPriceError = if (!entryOk) "Entry price must be greater than 0" else null,
            exitPriceError = if (state.exitPrice.isNotEmpty() && (state.exitPrice.toDoubleOrNull() ?: 0.0) <= 0)
                "Exit price must be greater than 0" else null,
            stopLossError = when {
                state.stopLoss.isEmpty() -> null
                stop == null || stop <= 0 -> "Stop must be greater than 0"
                entryOk && !TradeCalculator.isStopValid(state.tradeType, entry!!, stop) ->
                    if (long) "For a long, the stop goes below the entry" else "For a short, the stop goes above the entry"
                else -> null
            },
            targetError = when {
                state.target.isEmpty() -> null
                target == null || target <= 0 -> "Target must be greater than 0"
                entryOk && !TradeCalculator.isTargetValid(state.tradeType, entry!!, target) ->
                    if (long) "For a long, the target goes above the entry" else "For a short, the target goes below the entry"
                else -> null
            },
            multiplierError = if (state.multiplier.isNotEmpty() && (state.multiplier.toDoubleOrNull() ?: 0.0) <= 0)
                "Contract size must be greater than 0" else null,
            timeError = if (times.entry != null && times.exit != null && times.exit < times.entry)
                "The exit can't be before the entry" else null,
        )
    }

    /** Call only on a state that [validate] found no errors in. */
    fun toTrade(
        state: LogTradeUiState,
        userId: String,
        imagePath: String?,
        original: Trade? = null,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Trade {
        val entry = state.entryPrice.toDouble()
        val exit = state.exitPrice.toDoubleOrNull()
        val quantity = state.quantity.toDouble()
        val multiplier = multiplierOf(state)
        val fees = feesOf(state)
        val times = clockTimes(state, zone)

        val base = original ?: Trade(userId = userId, createAt = now.toEpochMilli())
        return base.copy(
            symbol = state.symbol.trim().uppercase(),
            entryPrice = entry,
            exitPrice = exit,
            quantity = quantity,
            tradeType = state.tradeType,
            tradeDate = times.entry ?: dateOnly(state.day, original, now, zone),
            profitLoss = exit?.let { TradeCalculator.netPnl(state.tradeType, entry, it, quantity, multiplier, fees) },
            profitLossPercentage = exit?.let { TradeCalculator.returnPercent(state.tradeType, entry, it) },
            strategyId = state.selectedStrategy?.id,
            strategy = state.selectedStrategy?.name.orEmpty(),
            notes = state.comments,
            comments = state.comments,
            imageUrl = imagePath,
            mistakes = state.selectedMistakes.toList(),
            trendDirection = state.trendDirection,
            stopLoss = state.stopLoss.toDoubleOrNull(),
            target = state.target.toDoubleOrNull(),
            fees = fees,
            multiplier = multiplier,
            entryTime = times.entry,
            exitTime = times.exit,
            emotion = state.emotion,
            followedPlan = state.followedPlan,
            rating = state.rating,
        )
    }

    /** Fills the form from a saved trade. */
    fun fromTrade(
        trade: Trade,
        strategies: List<Strategy>,
        base: LogTradeUiState = LogTradeUiState(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): LogTradeUiState {
        val day = Instant.ofEpochMilli(trade.entryTime ?: trade.tradeDate).atZone(zone).toLocalDate()
        val exit = trade.exitTime?.let { Instant.ofEpochMilli(it).atZone(zone) }
        return base.copy(
            editingId = trade.id,
            tradeType = trade.tradeType,
            symbol = trade.symbol,
            quantity = plain(trade.quantity),
            entryPrice = plain(trade.entryPrice),
            exitPrice = trade.exitPrice?.let(::plain).orEmpty(),
            stopLoss = trade.stopLoss?.let(::plain).orEmpty(),
            target = trade.target?.let(::plain).orEmpty(),
            fees = trade.fees.takeIf { it != 0.0 }?.let(::plain).orEmpty(),
            multiplier = trade.multiplier.takeIf { it != 1.0 }?.let(::plain).orEmpty(),
            day = day,
            entryTime = trade.entryTime?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() },
            exitTime = exit?.toLocalTime(),
            exitDay = exit?.toLocalDate()?.takeIf { it != day },
            selectedStrategy = strategies.firstOrNull { it.id == trade.strategyId }
                // The strategy may be deleted or not loaded yet: keep what the trade says.
                ?: trade.strategyId?.takeIf { it.isNotBlank() }?.let { Strategy(id = it, name = trade.strategy) },
            trendDirection = trade.trendDirection,
            emotion = trade.emotion,
            followedPlan = trade.followedPlan,
            rating = trade.rating,
            selectedMistakes = trade.mistakes.toSet(),
            comments = trade.comments ?: trade.notes,
            imageUri = trade.imageUrl?.takeIf { it.isNotBlank() },
        )
    }

    /** "0.00000012" and "1500000", never "1.2E-7" or "1500000.0". */
    fun plain(value: Double): String =
        BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

    /** Rounded down, because rounding up would risk more than the plan allows. */
    internal fun roundSize(size: Double): Double? {
        val places = when {
            size >= 100 -> 0
            size >= 0.1 -> 2
            else -> 5
        }
        return BigDecimal.valueOf(size).setScale(places, RoundingMode.DOWN).toDouble().takeIf { it > 0 }
    }

    private fun multiplierOf(state: LogTradeUiState) =
        state.multiplier.toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0

    private fun feesOf(state: LogTradeUiState) = state.fees.toDoubleOrNull() ?: 0.0

    private class ClockTimes(val entry: Long?, val exit: Long?)

    private fun clockTimes(state: LogTradeUiState, zone: ZoneId): ClockTimes {
        fun millis(day: LocalDate, time: LocalTime) = day.atTime(time).atZone(zone).toInstant().toEpochMilli()
        return ClockTimes(
            entry = state.entryTime?.let { millis(state.day, it) },
            exit = state.exitTime?.takeIf { state.exitPrice.isNotEmpty() }
                ?.let { millis(state.exitDay ?: state.day, it) },
        )
    }

    /**
     * A timestamp for a trade with a day but no clock time. Midday keeps it on the right day even
     * if the phone later moves a few time zones. An edit that leaves the day alone keeps the
     * original moment, so the trade doesn't change places within its day.
     */
    private fun dateOnly(day: LocalDate, original: Trade?, now: Instant, zone: ZoneId): Long {
        if (original != null &&
            Instant.ofEpochMilli(original.tradeDate).atZone(zone).toLocalDate() == day
        ) return original.tradeDate
        return if (day == now.atZone(zone).toLocalDate()) now.toEpochMilli()
        else day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    }
}
