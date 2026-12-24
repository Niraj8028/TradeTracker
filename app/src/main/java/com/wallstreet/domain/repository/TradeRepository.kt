package com.wallstreet.domain.repository

import com.wallstreet.core.result.Result
import com.wallstreet.domain.model.Trade
import kotlinx.coroutines.flow.Flow

interface TradeRepository {
    fun getAllTrades(userId: String): Flow<List<Trade>>
    suspend fun addTrade(trade: Trade): Result<String>

    /** Bulk insert for imports. Rows with an id that already exists are replaced, not doubled. */
    suspend fun addTrades(trades: List<Trade>): Result<Int>

    /** Saves an edited trade over the original and queues it for sync. */
    suspend fun updateTrade(trade: Trade): Result<Unit>

    /** Live view of one trade; emits `null` once it has been deleted. */
    fun observeTrade(tradeId: String): Flow<Trade?>

    suspend fun getTrade(tradeId: String): Trade?
    fun getRecentTrades(userId: String, fromMilis: Long, limit: Int): Flow<List<Trade>>
    suspend fun syncPendingTrades(userId: String): Boolean
    suspend fun clearLocalData(userId: String)
    suspend fun hasPendingTrades(userId: String): Boolean
    suspend fun deleteTrade(tradeId: String): Result<Unit>
    suspend fun seedFromFirestore(userId: String)
}