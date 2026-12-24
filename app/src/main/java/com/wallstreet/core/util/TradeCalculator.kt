package com.wallstreet.core.util

import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeType
import kotlin.math.abs

/**
 * The single place a trade's money numbers are worked out. The log form, the importer and the
 * analytics all go through here, so a trade can never show two different results.
 */
object TradeCalculator {

    fun grossPnl(
        type: TradeType,
        entry: Double,
        exit: Double,
        quantity: Double,
        multiplier: Double = 1.0,
    ): Double {
        val move = if (type == TradeType.LONG) exit - entry else entry - exit
        return move * quantity * multiplier
    }

    fun netPnl(
        type: TradeType,
        entry: Double,
        exit: Double,
        quantity: Double,
        multiplier: Double = 1.0,
        fees: Double = 0.0,
    ): Double = grossPnl(type, entry, exit, quantity, multiplier) - fees

    /** Price move in the trade's favour, as a percentage of the entry price. Ignores fees. */
    fun returnPercent(type: TradeType, entry: Double, exit: Double): Double? {
        if (entry <= 0.0) return null
        val move = if (type == TradeType.LONG) exit - entry else entry - exit
        return move / entry * 100.0
    }

    /** A stop only limits risk when it sits on the losing side of the entry. */
    fun isStopValid(type: TradeType, entry: Double, stop: Double): Boolean =
        if (type == TradeType.LONG) stop < entry else stop > entry

    fun isTargetValid(type: TradeType, entry: Double, target: Double): Boolean =
        if (type == TradeType.LONG) target > entry else target < entry

    /** Money lost if the stop is hit exactly (1R). `null` without a usable stop. */
    fun riskAmount(
        type: TradeType,
        entry: Double,
        stop: Double?,
        quantity: Double,
        multiplier: Double = 1.0,
    ): Double? {
        if (stop == null || !isStopValid(type, entry, stop)) return null
        return (abs(entry - stop) * quantity * multiplier).takeIf { it > 0.0 }
    }

    /** Planned reward divided by planned risk, e.g. 2.0 means the target is twice the stop. */
    fun plannedRewardRisk(type: TradeType, entry: Double, stop: Double?, target: Double?): Double? {
        if (stop == null || target == null) return null
        if (!isStopValid(type, entry, stop) || !isTargetValid(type, entry, target)) return null
        return abs(target - entry) / abs(entry - stop)
    }

    /**
     * Quantity that loses [riskMoney] if the stop is hit. `null` when the inputs can't produce
     * a size (no distance between entry and stop, or nothing to risk).
     */
    fun positionSize(
        riskMoney: Double,
        entry: Double,
        stop: Double,
        multiplier: Double = 1.0,
    ): Double? {
        val perUnit = abs(entry - stop) * multiplier
        if (perUnit <= 0.0 || riskMoney <= 0.0) return null
        return riskMoney / perUnit
    }
}

/** Money at risk between entry and the planned stop (1R), or `null` without a usable stop. */
val Trade.riskAmount: Double?
    get() = TradeCalculator.riskAmount(tradeType, entryPrice, stopLoss, quantity, multiplier)

/** Net result in units of the risk taken: +2.0 made twice the risk, −1.0 is a clean stop-out. */
val Trade.rMultiple: Double?
    get() {
        val pnl = profitLoss ?: return null
        val risk = riskAmount ?: return null
        return pnl / risk
    }

val Trade.plannedRewardRisk: Double?
    get() = TradeCalculator.plannedRewardRisk(tradeType, entryPrice, stopLoss, target)

/** Exposure at entry. Used to compare one position's size with another's. */
val Trade.positionValue: Double
    get() = abs(entryPrice * quantity * multiplier)

/** Time in the market, only when both clock times are known and in order. */
val Trade.holdingMillis: Long?
    get() {
        val start = entryTime ?: return null
        val end = exitTime ?: return null
        return (end - start).takeIf { it >= 0 }
    }
