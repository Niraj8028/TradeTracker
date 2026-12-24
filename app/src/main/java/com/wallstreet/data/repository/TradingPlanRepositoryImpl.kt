package com.wallstreet.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.wallstreet.core.preferences.dataStore
import com.wallstreet.core.result.Result
import com.wallstreet.data.remote.FirebaseService
import com.wallstreet.domain.model.TradingPlan
import com.wallstreet.domain.repository.TradingPlanRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import timber.log.Timber

class TradingPlanRepositoryImpl(
    private val context: Context,
    private val firestore: FirebaseFirestore,
) : TradingPlanRepository {

    /** Keyed per account, so two people sharing a phone never see each other's limits. */
    private class Keys(userId: String) {
        val saved = booleanPreferencesKey("plan_saved_$userId")
        val account = doublePreferencesKey("plan_account_$userId")
        val riskPercent = doublePreferencesKey("plan_risk_percent_$userId")
        val dailyLoss = doublePreferencesKey("plan_daily_loss_$userId")
        val dailyTrades = intPreferencesKey("plan_daily_trades_$userId")
    }

    private fun userDoc(userId: String) =
        firestore.collection(FirebaseService.Collections.USERS).document(userId)

    override fun observePlan(userId: String): Flow<TradingPlan> {
        val keys = Keys(userId)
        return context.dataStore.data.map { prefs ->
            TradingPlan(
                accountSize = prefs[keys.account],
                riskPerTradePercent = prefs[keys.riskPercent],
                maxDailyLoss = prefs[keys.dailyLoss],
                maxTradesPerDay = prefs[keys.dailyTrades],
            )
        }.distinctUntilChanged()
    }

    override suspend fun savePlan(userId: String, plan: TradingPlan): Result<Unit> {
        storeLocally(userId, plan)
        return try {
            // Not awaited: offline this would only finish once the phone reconnects. Firestore
            // keeps the write queued on disk until then.
            userDoc(userId).set(mapOf(FIELD_PLAN to plan.toMap()), SetOptions.merge())
                .addOnFailureListener { Timber.w(it, "Trading plan not copied to the account") }
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e.message ?: "Plan saved on this phone only", e)
        }
    }

    override suspend fun restorePlanIfMissing(userId: String) {
        if (userId.isBlank()) return
        if (context.dataStore.data.first()[Keys(userId).saved] == true) return
        try {
            val stored = userDoc(userId).get().await().get(FIELD_PLAN) as? Map<*, *> ?: return
            storeLocally(userId, stored.toPlan())
        } catch (e: Exception) {
            Timber.w(e, "Couldn't restore the trading plan")
        }
    }

    override suspend fun clearLocalData(userId: String) {
        val keys = Keys(userId)
        context.dataStore.edit { prefs ->
            prefs.remove(keys.saved)
            prefs.remove(keys.account)
            prefs.remove(keys.riskPercent)
            prefs.remove(keys.dailyLoss)
            prefs.remove(keys.dailyTrades)
        }
    }

    private suspend fun storeLocally(userId: String, plan: TradingPlan) {
        val keys = Keys(userId)
        context.dataStore.edit { prefs ->
            prefs[keys.saved] = true
            plan.accountSize?.let { prefs[keys.account] = it } ?: prefs.remove(keys.account)
            plan.riskPerTradePercent?.let { prefs[keys.riskPercent] = it } ?: prefs.remove(keys.riskPercent)
            plan.maxDailyLoss?.let { prefs[keys.dailyLoss] = it } ?: prefs.remove(keys.dailyLoss)
            plan.maxTradesPerDay?.let { prefs[keys.dailyTrades] = it } ?: prefs.remove(keys.dailyTrades)
        }
    }

    private fun TradingPlan.toMap(): Map<String, Any?> = mapOf(
        "accountSize" to accountSize,
        "riskPerTradePercent" to riskPerTradePercent,
        "maxDailyLoss" to maxDailyLoss,
        "maxTradesPerDay" to maxTradesPerDay,
    )

    private fun Map<*, *>.toPlan(): TradingPlan = TradingPlan(
        accountSize = (this["accountSize"] as? Number)?.toDouble(),
        riskPerTradePercent = (this["riskPerTradePercent"] as? Number)?.toDouble(),
        maxDailyLoss = (this["maxDailyLoss"] as? Number)?.toDouble(),
        maxTradesPerDay = (this["maxTradesPerDay"] as? Number)?.toInt(),
    )

    private companion object {
        const val FIELD_PLAN = "tradingPlan"
    }
}
