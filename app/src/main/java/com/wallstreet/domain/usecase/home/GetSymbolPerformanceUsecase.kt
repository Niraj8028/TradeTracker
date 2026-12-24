package com.wallstreet.domain.usecase.home

import com.wallstreet.core.util.TradeMath
import com.wallstreet.domain.model.SymbolStat
import com.wallstreet.domain.model.Trade

private const val TOP_N = 5
private const val WORST_N = 2

class GetSymbolPerformanceUsecase {
    operator fun invoke(trades: List<Trade>): List<SymbolStat> {
        val closed = trades.filter { it.profitLoss != null && it.symbol.isNotBlank() }
        if (closed.isEmpty()) return emptyList()

        val ranked = closed
            .groupBy { it.symbol }
            .map { (symbol, group) ->
                SymbolStat(
                    symbol = symbol,
                    tradeCount = group.size,
                    totalPnl = group.sumOf { it.profitLoss ?: 0.0 },
                    winRate = TradeMath.winRate(group),
                )
            }
            .sortedByDescending { it.totalPnl }

        // With many symbols, showing only the most profitable hides exactly the ones losing money.
        val shown = if (ranked.size <= TOP_N) ranked else ranked.take(TOP_N - WORST_N) + ranked.takeLast(WORST_N)

        return shown.mapIndexed { index, stat ->
            stat.copy(
                isBest = index == 0 && stat.totalPnl > 0,
                isWorst = index == shown.lastIndex && stat.totalPnl < 0
            )
        }
    }
}
