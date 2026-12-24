package com.wallstreet.domain.usecase.home

import com.wallstreet.core.util.rMultiple
import com.wallstreet.domain.model.RecentTradeItem
import com.wallstreet.domain.model.Trade

class RecentTradesDataUsecase {
    operator fun invoke(trades: List<Trade>): List<RecentTradeItem> {
        return getRecentTradeData(trades)
    }
}

fun getRecentTradeData(trades: List<Trade>): List<RecentTradeItem> =
    trades.sortedByDescending { it.tradeDate }
        .take(10)
        .map { it.toListItem() }

fun Trade.toListItem(): RecentTradeItem = RecentTradeItem(
    id = id,
    entryPrice = entryPrice,
    exitPrice = exitPrice,
    quanity = quantity,
    tradeType = tradeType,
    profitLoss = profitLoss ?: calculateProfitLoss() ?: 0.0,
    symbol = symbol,
    tradeDate = tradeDate,
    isOpen = exitPrice == null && profitLoss == null,
    rMultiple = rMultiple,
    strategy = strategy,
    mistakeCount = mistakes.size,
)
