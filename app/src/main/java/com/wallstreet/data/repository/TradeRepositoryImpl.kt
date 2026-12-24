package com.wallstreet.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.wallstreet.core.result.Result
import com.wallstreet.data.local.dao.TradeDao
import com.wallstreet.data.local.entity.SyncStatus
import com.wallstreet.data.local.entity.TradeEntity
import com.wallstreet.data.mapper.toDomain
import com.wallstreet.data.mapper.toDto
import com.wallstreet.data.mapper.toEntity
import com.wallstreet.data.model.TradeDto
import com.wallstreet.data.remote.FirebaseService
import com.wallstreet.data.sync.SyncScheduler
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.repository.TradeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import timber.log.Timber

class TradeRepositoryImpl(
    private val tradeDao: TradeDao,
    private val syncScheduler: SyncScheduler,
    private val firestore: FirebaseFirestore
) : TradeRepository {

    private val tradesCollection = firestore.collection(FirebaseService.Collections.TRADES)

    override fun getAllTrades(userId: String): Flow<List<Trade>> =
        tradeDao.getAllTrades(userId)
            .map { entities -> entities.map { it.toDomain() } }

    override suspend fun addTrade(trade: Trade): Result<String> {
        return try {
            val entity = trade.toEntity()
            tradeDao.insertTrade(entity)
            syncScheduler.scheduleSync(trade.userId)
            Result.Success(entity.id)
        } catch (e: Exception) {
            Result.Error(e.toString())
        }
    }

    override fun getRecentTrades(userId: String, fromMilis: Long, limit: Int): Flow<List<Trade>> =
        tradeDao.getRecentTrades(userId, fromMilis, limit)
            .map { entities -> entities.map { it.toDomain() } }

    override fun observeTrade(tradeId: String): Flow<Trade?> =
        tradeDao.observeTrade(tradeId).map { it?.toDomain() }

    override suspend fun getTrade(tradeId: String): Trade? = tradeDao.getTrade(tradeId)?.toDomain()

    override suspend fun updateTrade(trade: Trade): Result<Unit> {
        if (trade.id.isBlank()) return Result.Error("This trade can't be edited")
        return try {
            tradeDao.insertTrade(trade.copy(updatedAt = System.currentTimeMillis()).toEntity())
            syncScheduler.scheduleSync(trade.userId)
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e.message ?: "Couldn't save the changes", e)
        }
    }

    override suspend fun addTrades(trades: List<Trade>): Result<Int> {
        if (trades.isEmpty()) return Result.Success(0)
        return try {
            tradeDao.insertTrades(trades.map { it.toEntity() })
            syncScheduler.scheduleSync(trades.first().userId)
            Result.Success(trades.size)
        } catch (e: Exception) {
            Result.Error(e.message ?: "Couldn't import the trades", e)
        }
    }

    override suspend fun syncPendingTrades(userId: String): Boolean {
        var allSucceeded = true
        // A trade saved while this runs can't start a second worker (unique work, KEEP), so go
        // round again for anything that turned PENDING meanwhile. FAILED rows wait for the retry.
        repeat(MAX_SYNC_PASSES) { pass ->
            val rows = tradeDao.getPendingSyncTrades(userId)
                .filter { pass == 0 || it.syncStatus == SyncStatus.PENDING }
            if (rows.isEmpty()) return allSucceeded
            rows.forEach { entity -> if (!upload(entity)) allSucceeded = false }
        }
        return allSucceeded
    }

    private suspend fun upload(entity: TradeEntity): Boolean {
        val error = try {
            tradesCollection.document(entity.id).set(entity.toDomain().toDto()).await()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: e.toString()
        }
        tradeDao.updateSyncStatusIfUnchanged(
            id = entity.id,
            updatedAt = entity.updatedAt,
            status = if (error == null) SyncStatus.SYNCED else SyncStatus.FAILED,
            timestamp = System.currentTimeMillis(),
            error = error,
        )
        return error == null
    }

    override suspend fun clearLocalData(userId: String) {
        tradeDao.deleteAllTrades(userId)
    }

    override suspend fun hasPendingTrades(userId: String): Boolean {
        return tradeDao.getPendingSyncTrades(userId).isNotEmpty()
    }

    override suspend fun deleteTrade(tradeId: String): Result<Unit> {
        return try {
            tradeDao.deleteTradeById(tradeId)
            // Not awaited: offline, the task only completes once the network is back, which would
            // leave the caller hanging. Firestore queues the delete on disk and sends it later.
            tradesCollection.document(tradeId).delete()
                .addOnFailureListener { Timber.w(it, "Remote delete failed for trade $tradeId") }
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e.message ?: "Couldn't delete the trade", e)
        }
    }

    override suspend fun seedFromFirestore(userId: String) {
        try {
            val snapshot = tradesCollection
                .whereEqualTo("userId", userId)
                .get()
                .await()

            Timber.d("seedFromFirestore: fetched ${snapshot.documents.size} docs for userId=$userId")

            val pendingIds = tradeDao.getPendingSyncTrades(userId).map { it.id }.toSet()

            // One unreadable document must not cost the user the rest of the journal, and one bulk
            // insert means the screens recalculate once rather than once per trade.
            val remote = snapshot.documents.mapNotNull { doc ->
                runCatching { doc.toObject(TradeDto::class.java)?.toDomain() }
                    .onFailure { Timber.w(it, "Skipping unreadable trade ${doc.id}") }
                    .getOrNull()
            }
            tradeDao.insertTrades(
                remote.filter { it.id !in pendingIds }.map { it.toEntity(SyncStatus.SYNCED) }
            )
        } catch (e: Exception) {
            Timber.e(e, "seedFromFirestore failed for userId=$userId")
        }
    }

    private companion object {
        const val MAX_SYNC_PASSES = 3
    }
}
