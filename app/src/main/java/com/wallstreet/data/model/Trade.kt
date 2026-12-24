package com.wallstreet.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.type.Date
import com.wallstreet.domain.model.TradeType

data class TradeDto(
    @DocumentId
    val id: String = "",
    val symbol: String = "",
    val entryPrice: Double = 0.0,
    val exitPrice: Double? = null,
    val quantity: Double = 0.0,
    val tradeType: TradeType = TradeType.LONG,
    val strategyId: String? = null,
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
    val createdAt: Long? = null,
    val trendDirection: String? = null,
    // Added in 1.1. All nullable so documents written by 1.0 still load.
    val stopLoss: Double? = null,
    val target: Double? = null,
    val fees: Double? = null,
    val multiplier: Double? = null,
    val entryTime: Long? = null,
    val exitTime: Long? = null,
    val emotion: String? = null,
    val followedPlan: Boolean? = null,
    val rating: Int? = null,
    val updatedAt: Long? = null,
)
