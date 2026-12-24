package com.wallstreet.domain.usecase.home

import com.wallstreet.core.util.TradeMath
import com.wallstreet.domain.model.HomeStats
import com.wallstreet.domain.model.Trade

/**
 * Headline numbers for the Journal screen. Uses the same rules as Analytics: a win is a profit
 * above zero, and an open trade has no result yet so it counts as neither a win nor a loss.
 */
class GetHomeStateUsecase {

    operator fun invoke(trades: List<Trade>): HomeStats {
        val closed = trades.filter { it.profitLoss != null }
        val wins = closed.count { (it.profitLoss ?: 0.0) > 0.0 }
        val losses = closed.count { (it.profitLoss ?: 0.0) < 0.0 }
        val winRate = TradeMath.winRate(closed)
        val avgWin = TradeMath.avgWin(closed)
        val avgLoss = TradeMath.avgLoss(closed)

        return HomeStats(
            totalPnl = closed.sumOf { it.profitLoss ?: 0.0 },
            totalTrades = trades.size,
            winRate = winRate,
            totalWinningTrades = wins,
            totalLosingTrades = losses,
            avgProfit = avgWin,
            avgLoss = -avgLoss,
            riskRewardRatio = if (avgLoss > 0.0) avgWin / avgLoss else 0.0,
            profitPercentage = winRate,
            openTrades = trades.size - closed.size,
        )
    }
}
