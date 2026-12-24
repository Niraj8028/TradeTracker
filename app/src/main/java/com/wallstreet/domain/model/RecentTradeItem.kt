package com.wallstreet.domain.model

data class RecentTradeItem(
    val id: String,
    val entryPrice: Double,
    val exitPrice: Double?,
    val quanity: Double,
    val tradeType: TradeType,
    val profitLoss: Double,
    val symbol: String,
    val tradeDate: Long,
    /** No exit yet, so [profitLoss] is not a result. */
    val isOpen: Boolean = false,
    val rMultiple: Double? = null,
    val strategy: String = "",
    val mistakeCount: Int = 0,
)
