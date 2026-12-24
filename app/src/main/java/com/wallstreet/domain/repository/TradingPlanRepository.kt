package com.wallstreet.domain.repository

import com.wallstreet.core.result.Result
import com.wallstreet.domain.model.TradingPlan
import kotlinx.coroutines.flow.Flow

/** The trader's own limits. Kept on the phone so they work offline, and copied to the account. */
interface TradingPlanRepository {
    fun observePlan(userId: String): Flow<TradingPlan>

    /** Always saved on the phone; an error only means the account copy couldn't be updated. */
    suspend fun savePlan(userId: String, plan: TradingPlan): Result<Unit>

    /** Brings the plan over from the account the first time someone signs in on a new phone. */
    suspend fun restorePlanIfMissing(userId: String)

    /** Forgets the limits kept on this phone, once the account is gone. */
    suspend fun clearLocalData(userId: String)
}
