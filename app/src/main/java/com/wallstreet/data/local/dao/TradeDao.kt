package com.wallstreet.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.wallstreet.data.local.entity.SyncStatus
import com.wallstreet.data.local.entity.TradeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TradeDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrade(trade: TradeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrades(trades: List<TradeEntity>)

    @Update
    suspend fun updateTrade(trade: TradeEntity)

    @Delete
    suspend fun deleteTrade(trade: TradeEntity)

    @Query("SELECT * FROM trades WHERE userId = :userId ORDER BY tradeDate DESC")
    fun getAllTrades(userId: String): Flow<List<TradeEntity>>

    @Query("SELECT * FROM trades WHERE userId = :userId AND tradeDate >= :fromMillis ORDER BY tradeDate DESC LIMIT :limit")
    fun getRecentTrades(userId: String, fromMillis: Long, limit: Int): Flow<List<TradeEntity>>

    @Query("SELECT * FROM trades WHERE userId = :userId AND syncStatus != 'SYNCED'")
    suspend fun getPendingSyncTrades(userId: String): List<TradeEntity>

    @Query("UPDATE trades SET syncStatus = :status, lastSyncAttempt = :timestamp, syncError = :error WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: SyncStatus, timestamp: Long, error: String?)

    @Query("SELECT * FROM trades WHERE id = :tradeId")
    fun observeTrade(tradeId: String): Flow<TradeEntity?>

    @Query("SELECT * FROM trades WHERE id = :tradeId")
    suspend fun getTrade(tradeId: String): TradeEntity?

    /**
     * Records an upload result only if the row hasn't been edited since it was read, so an edit
     * made while its previous version was uploading stays PENDING instead of being lost.
     */
    @Query(
        "UPDATE trades SET syncStatus = :status, lastSyncAttempt = :timestamp, syncError = :error " +
            "WHERE id = :id AND updatedAt IS :updatedAt"
    )
    suspend fun updateSyncStatusIfUnchanged(
        id: String,
        updatedAt: Long?,
        status: SyncStatus,
        timestamp: Long,
        error: String?,
    )

    @Query("DELETE FROM trades WHERE id = :tradeId")
    suspend fun deleteTradeById(tradeId: String)

    @Query("DELETE FROM trades WHERE userId = :userId")
    suspend fun deleteAllTrades(userId: String)
}
