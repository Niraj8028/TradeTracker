package com.wallstreet.domain.model

import com.wallstreet.core.util.TradeCalculator
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.type.DateTime

data class Trade(
    @DocumentId
    val id: String = "",
    val symbol: String = "",
    val entryPrice: Double = 0.0,
    val exitPrice: Double? = null,
    val quantity: Double = 0.0,
    val strategyId: String? = null,
    val tradeType: TradeType = TradeType.LONG,
    // TODO add date
    val tradeDate: Long = System.currentTimeMillis(),
    val profitLoss: Double? = null,
    val profitLossPercentage: Double? = null,
    val strategy: String = "",
    val notes: String = "",
    val imageUrl: String? = null,
    val userId: String = "",
    val comments: String? = null,
    // TODO work on mistakes model
    val mistakes: List<String> = emptyList(),
    val createAt: Long? = null,
    val trendDirection: TrendDirection? = null,
    /** Planned stop-loss price at entry. Drives risk and R-multiple analysis. */
    val stopLoss: Double? = null,
    /** Planned take-profit price at entry. */
    val target: Double? = null,
    /** Brokerage, taxes, swap… as a positive cost. [profitLoss] is already net of this. */
    val fees: Double = 0.0,
    /** Contract / lot size: money made per 1.0 of quantity per 1.0 of price move. */
    val multiplier: Double = 1.0,
    /** Set only when the trader gave a real clock time; [tradeDate] alone is just a day. */
    val entryTime: Long? = null,
    val exitTime: Long? = null,
    val emotion: TradeEmotion? = null,
    val followedPlan: Boolean? = null,
    /** Setup quality graded by the trader, 1 (poor) to 5 (textbook). */
    val rating: Int? = null,
    val updatedAt: Long? = null,
) {
    val isClosed: Boolean get() = profitLoss != null

    /** Net P&L recomputed from prices, contract size and fees; `null` while the trade is open. */
    fun calculateProfitLoss(): Double? =
        exitPrice?.let { TradeCalculator.netPnl(tradeType, entryPrice, it, quantity, multiplier, fees) }
}

enum class TradeType {
    LONG, SHORT
}



