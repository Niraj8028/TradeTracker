package com.wallstreet.testutil

import com.wallstreet.core.result.Result
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.repository.TradeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** An in-memory journal that behaves like the Room-backed one: every write re-emits. */
class FakeTradeRepository(initial: List<Trade> = emptyList()) : TradeRepository {

    val trades = MutableStateFlow(initial)
    var failWith: String? = null

    private inline fun <T> write(value: T, change: (List<Trade>) -> List<Trade>): Result<T> {
        failWith?.let { return Result.Error(it) }
        trades.update(change)
        return Result.Success(value)
    }

    override fun getAllTrades(userId: String): Flow<List<Trade>> =
        trades.map { all -> all.filter { it.userId == userId }.sortedByDescending { it.tradeDate } }

    override suspend fun addTrade(trade: Trade): Result<String> = write(trade.id) { it + trade }

    override suspend fun addTrades(trades: List<Trade>): Result<Int> = write(trades.size) { old ->
        old.filter { o -> trades.none { it.id == o.id } } + trades
    }

    override suspend fun updateTrade(trade: Trade): Result<Unit> =
        write(Unit) { old -> old.map { if (it.id == trade.id) trade else it } }

    override fun observeTrade(tradeId: String): Flow<Trade?> =
        trades.map { all -> all.find { it.id == tradeId } }

    override suspend fun getTrade(tradeId: String): Trade? = trades.value.find { it.id == tradeId }

    override fun getRecentTrades(userId: String, fromMilis: Long, limit: Int): Flow<List<Trade>> =
        getAllTrades(userId).map { all -> all.filter { it.tradeDate >= fromMilis }.take(limit) }

    override suspend fun deleteTrade(tradeId: String): Result<Unit> =
        write(Unit) { old -> old.filter { it.id != tradeId } }

    override suspend fun syncPendingTrades(userId: String): Boolean = true
    override suspend fun clearLocalData(userId: String) { trades.value = emptyList() }
    override suspend fun hasPendingTrades(userId: String): Boolean = false
    override suspend fun seedFromFirestore(userId: String) = Unit
}
