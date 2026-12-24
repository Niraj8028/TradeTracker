package com.wallstreet.presentation.review

import com.wallstreet.core.preferences.CurrencyPreferences
import com.wallstreet.domain.analytics.ReviewPeriod
import com.wallstreet.domain.analytics.ReviewSpan
import com.wallstreet.domain.model.ReviewNotes
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.User
import com.wallstreet.domain.repository.AuthRepository
import com.wallstreet.testutil.FakeReviewNotesRepository
import com.wallstreet.testutil.FakeTradeRepository
import com.wallstreet.testutil.FakeTradingPlanRepository
import com.wallstreet.testutil.MainDispatcherRule
import com.wallstreet.testutil.SessionFixtures.session
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val today = LocalDate.now()
    private val thisWeek = ReviewPeriod.of(ReviewSpan.WEEK, today)
    private val lastWeek = thisWeek.previous()
    private val notes = FakeReviewNotesRepository()

    private fun viewModel(vararg trades: Trade) = ReviewViewModel(
        authRepository = mockk<AuthRepository> { every { getCurrentUser() } returns User("u1", "Nia", "n@x.com", null) },
        tradeRepository = FakeTradeRepository(trades.toList()),
        tradingPlanRepository = FakeTradingPlanRepository(),
        notesRepository = notes,
        currencyPreferences = mockk<CurrencyPreferences> { every { currencySymbol } returns flowOf("$") },
        computeDispatcher = mainDispatcherRule.dispatcher,
    )

    /** Keeps the screen "open" for the length of the test. */
    private fun TestScope.show(vm: ReviewViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        advanceUntilIdle()
    }

    @Test
    fun `opens on last week when that is where the trades are`() = runTest {
        val vm = viewModel(session(50.0, day = lastWeek.start))
        show(vm)
        val state = vm.uiState.value!!
        assertEquals(lastWeek, state.review.period)
        assertTrue(state.canGoForward)
        vm.onNext(); advanceUntilIdle()
        assertEquals(thisWeek, vm.uiState.value!!.review.period)
        assertFalse(vm.uiState.value!!.canGoForward)
        vm.onNext(); advanceUntilIdle()
        assertEquals(thisWeek, vm.uiState.value!!.review.period)
    }

    @Test
    fun `typing shows at once and is saved after a short pause, as one write`() = runTest {
        val vm = viewModel(session(50.0, day = lastWeek.start))
        show(vm)
        vm.onFocus("W"); vm.onFocus("Wa"); vm.onFocus("Wait")
        runCurrent()
        assertEquals("Wait", vm.uiState.value!!.notes.focus)
        assertEquals(0, notes.saves)
        advanceTimeBy(1_000); runCurrent()
        assertEquals(1, notes.saves)
        assertEquals("Wait", notes.notes.value.getValue(lastWeek.key).focus)
    }

    @Test
    fun `moving to another week saves the first and keeps the two apart`() = runTest {
        val vm = viewModel(session(50.0, day = lastWeek.start))
        show(vm)
        vm.onWentWell("Patience"); vm.onFocus("Fewer trades")
        vm.onNext(); advanceUntilIdle()
        val state = vm.uiState.value!!
        assertEquals("Fewer trades", state.lastFocus)
        assertEquals(ReviewNotes(), state.notes)
        vm.onKeptFocus(true); vm.saveNow(); advanceUntilIdle()
        assertEquals(ReviewNotes(wentWell = "Patience", focus = "Fewer trades"), notes.notes.value[lastWeek.key])
        assertEquals(ReviewNotes(keptFocus = true), notes.notes.value[thisWeek.key])
        vm.onKeptFocus(true); vm.saveNow(); advanceUntilIdle()
        assertNull(notes.notes.value.getValue(thisWeek.key).keptFocus)
    }

    @Test
    fun `switching to months lands on the month being looked at, never a future one`() = runTest {
        val vm = viewModel(session(50.0, day = lastWeek.start))
        show(vm)
        vm.onSpan(ReviewSpan.MONTH); advanceUntilIdle()
        val month = vm.uiState.value!!.review.period
        assertEquals(ReviewPeriod.of(ReviewSpan.MONTH, lastWeek.end), month)
        assertTrue(month.start <= today)
        vm.onSpan(ReviewSpan.WEEK); advanceUntilIdle()
        assertTrue(vm.uiState.value!!.review.period.start <= today)
    }

    @Test
    fun `earlier focus points are listed with whether they were kept`() = runTest {
        val twoAgo = lastWeek.previous()
        notes.notes.value = mapOf(
            twoAgo.previous().key to ReviewNotes(focus = "Use a stop"),
            twoAgo.key to ReviewNotes(focus = "Trade smaller", keptFocus = true),
        )
        val vm = viewModel(session(50.0, day = lastWeek.start))
        show(vm)
        val state = vm.uiState.value!!
        assertEquals("Trade smaller", state.lastFocus)
        assertEquals(listOf(PastFocus(twoAgo, "Use a stop", kept = true)), state.pastFocuses)
    }
}
