package com.wallstreet.presentation.profile

import com.wallstreet.core.preferences.CurrencyPreferences
import com.wallstreet.core.result.Result
import com.wallstreet.core.storage.ScreenshotStore
import com.wallstreet.domain.model.ReviewNotes
import com.wallstreet.domain.model.TradingPlan
import com.wallstreet.domain.model.User
import com.wallstreet.domain.repository.AuthRepository
import com.wallstreet.domain.repository.UserRepository
import com.wallstreet.domain.usecase.auth.DeleteAccountUseCase
import com.wallstreet.domain.usecase.auth.GetCurrentUserUseCase
import com.wallstreet.domain.usecase.auth.SignOutUseCase
import com.wallstreet.presentation.profile.screens.DeleteUiState
import com.wallstreet.testutil.FakeReviewNotesRepository
import com.wallstreet.testutil.FakeTradeRepository
import com.wallstreet.testutil.FakeTradingPlanRepository
import com.wallstreet.testutil.MainDispatcherRule
import com.wallstreet.testutil.TradeFixtures.trade
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val journal = FakeTradeRepository(listOf(trade(id = "t1")))
    private val plan = FakeTradingPlanRepository(TradingPlan(maxTradesPerDay = 3))
    private val notes = FakeReviewNotesRepository(mapOf("W2026-03-02" to ReviewNotes(focus = "Wait")))
    private val auth = mockk<AuthRepository>(relaxed = true) {
        every { getCurrentUser() } returns User("u1", "Nia", "n@x.com", null)
    }

    private fun viewModel() = ProfileViewModel(
        getCurrentUserUseCase = GetCurrentUserUseCase(auth),
        signOutUseCase = SignOutUseCase(auth),
        deleteAccountUseCase = DeleteAccountUseCase(auth),
        tradeRepository = journal,
        currencyPreferences = mockk<CurrencyPreferences>(relaxed = true),
        userRepository = mockk<UserRepository>(relaxed = true),
        tradingPlanRepository = plan,
        reviewNotesRepository = notes,
        screenshotStore = mockk<ScreenshotStore>(relaxed = true),
    )

    @Test
    fun `deleting the account leaves nothing on the phone`() = runTest {
        coEvery { auth.deleteAccount() } returns Result.Success(true)
        val vm = viewModel()
        vm.deleteAccount()
        advanceUntilIdle()
        assertEquals(DeleteUiState.Success, vm.deleteState.value)
        assertTrue(journal.trades.value.isEmpty())
        assertNull(plan.plan.value.maxTradesPerDay)
        assertTrue(notes.notes.value.isEmpty())
    }

    @Test
    fun `a failed deletion keeps everything`() = runTest {
        coEvery { auth.deleteAccount() } returns Result.Error("Sign in again")
        val vm = viewModel()
        vm.deleteAccount()
        advanceUntilIdle()
        assertEquals(DeleteUiState.Error("Sign in again"), vm.deleteState.value)
        assertEquals(1, journal.trades.value.size)
        assertEquals(3, plan.plan.value.maxTradesPerDay)
        assertEquals(1, notes.notes.value.size)
    }

    @Test
    fun `signing out keeps limits and reviews for next time`() = runTest {
        val vm = viewModel()
        vm.onSignOutClicked()
        advanceUntilIdle()
        assertTrue(vm.isLoggedOut.value)
        assertTrue(journal.trades.value.isEmpty())
        assertEquals(3, plan.plan.value.maxTradesPerDay)
        assertEquals(1, notes.notes.value.size)
    }
}
