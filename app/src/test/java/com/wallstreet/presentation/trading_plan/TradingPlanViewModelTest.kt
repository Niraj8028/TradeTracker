package com.wallstreet.presentation.trading_plan

import com.wallstreet.domain.model.TradingPlan
import com.wallstreet.domain.model.User
import com.wallstreet.domain.repository.AuthRepository
import com.wallstreet.testutil.FakeTradingPlanRepository
import com.wallstreet.testutil.MainDispatcherRule
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TradingPlanViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val auth = mockk<AuthRepository> {
        every { getCurrentUser() } returns User("u1", "Nia", "n@x.com", null)
    }

    @Test
    fun `saved limits are shown, changed and saved, and an empty box removes a limit`() = runTest {
        val repository = FakeTradingPlanRepository(TradingPlan(accountSize = 50_000.0, maxTradesPerDay = 4))
        val vm = TradingPlanViewModel(auth, repository)
        advanceUntilIdle()
        assertEquals("50000", vm.uiState.value.accountSize)
        vm.onRiskPercent("1.5"); vm.onMaxTrades("")
        vm.save()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.saved)
        assertEquals(1.5, repository.plan.value.riskPerTradePercent!!, 1e-9)
        assertNull(repository.plan.value.maxTradesPerDay)
    }

    @Test
    fun `risking more than the whole account is refused`() = runTest {
        val repository = FakeTradingPlanRepository()
        val vm = TradingPlanViewModel(auth, repository)
        advanceUntilIdle()
        vm.onRiskPercent("150"); vm.save(); advanceUntilIdle()
        assertNotNull(vm.uiState.value.riskError)
        assertFalse(vm.uiState.value.saved)
        assertNull(repository.plan.value.riskPerTradePercent)
    }
}
