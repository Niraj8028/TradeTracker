package com.wallstreet.testutil

import com.wallstreet.core.result.Result
import com.wallstreet.domain.model.TradingPlan
import com.wallstreet.domain.repository.TradingPlanRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeTradingPlanRepository(initial: TradingPlan = TradingPlan()) : TradingPlanRepository {
    val plan = MutableStateFlow(initial)
    override fun observePlan(userId: String): Flow<TradingPlan> = plan
    override suspend fun savePlan(userId: String, plan: TradingPlan): Result<Unit> {
        this.plan.value = plan
        return Result.Success(Unit)
    }
    override suspend fun restorePlanIfMissing(userId: String) = Unit
    override suspend fun clearLocalData(userId: String) { plan.value = TradingPlan() }
}
