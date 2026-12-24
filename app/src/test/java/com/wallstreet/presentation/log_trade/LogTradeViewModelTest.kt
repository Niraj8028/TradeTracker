package com.wallstreet.presentation.log_trade

import com.wallstreet.core.storage.ScreenshotStore
import com.wallstreet.domain.model.Strategy
import com.wallstreet.domain.model.TradeType
import com.wallstreet.domain.model.TradingPlan
import com.wallstreet.domain.model.User
import com.wallstreet.domain.repository.AuthRepository
import com.wallstreet.domain.repository.StrategyRepository
import com.wallstreet.domain.usecase.strategy.GetStrategyUseCase
import com.wallstreet.domain.usecase.trade.AddTradeUseCase
import com.wallstreet.testutil.FakeTradeRepository
import com.wallstreet.testutil.FakeTradingPlanRepository
import com.wallstreet.testutil.MainDispatcherRule
import com.wallstreet.testutil.TradeFixtures.trade
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
class LogTradeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val strategies = MutableStateFlow(emptyList<Strategy>())
    private val auth = mockk<AuthRepository> {
        every { getCurrentUser() } returns User("u1", "Nia", "n@x.com", null)
    }
    private val strategyRepository = mockk<StrategyRepository> {
        every { getStrategies() } returns strategies
    }
    private val screenshots = mockk<ScreenshotStore>(relaxed = true) {
        coEvery { keep(any()) } returns null
    }

    private fun viewModel(
        journal: FakeTradeRepository,
        plan: TradingPlan = TradingPlan(),
    ) = LogTradeViewModel(
        addTradeUseCase = AddTradeUseCase(journal),
        authRepository = auth,
        getStrategyUseCase = GetStrategyUseCase(strategyRepository),
        tradeRepository = journal,
        tradingPlanRepository = FakeTradingPlanRepository(plan),
        screenshotStore = screenshots,
    )

    private fun LogTradeViewModel.fillIn(exit: String = "110") {
        onSymbolChanged("aapl"); onQuantityChanged("10"); onEntryPriceChanged("100"); onExitPriceChanged(exit)
    }

    @Test
    fun `a new trade is saved with its result and the form starts clean`() = runTest {
        val journal = FakeTradeRepository()
        val vm = viewModel(journal, TradingPlan(maxTradesPerDay = 3))
        advanceUntilIdle()
        vm.fillIn(); vm.onFeesChanged("5"); vm.onStopLossChanged("95")
        vm.onSaveTrade()
        advanceUntilIdle()

        val saved = journal.trades.value.single()
        assertEquals("AAPL", saved.symbol)
        assertEquals(95.0, saved.profitLoss!!, 1e-9)
        assertEquals(95.0, saved.stopLoss!!, 1e-9)
        val state = vm.uiState.value
        assertTrue(state.success)
        assertEquals("", state.entryPrice)
        assertEquals(listOf("AAPL"), state.recentSymbols)
        assertEquals(3, state.plan.maxTradesPerDay)
        assertNotNull(state.today)
    }

    @Test
    fun `a trade without an exit stays open`() = runTest {
        val journal = FakeTradeRepository()
        val vm = viewModel(journal)
        vm.fillIn(exit = "")
        vm.onSaveTrade()
        advanceUntilIdle()
        assertNull(journal.trades.value.single().profitLoss)
    }

    @Test
    fun `a mistake in the form saves nothing and keeps what was typed`() = runTest {
        val journal = FakeTradeRepository()
        val vm = viewModel(journal)
        vm.fillIn(); vm.onStopLossChanged("105") // a long's stop can't sit above its entry
        vm.onSaveTrade()
        advanceUntilIdle()
        assertTrue(journal.trades.value.isEmpty())
        assertNotNull(vm.uiState.value.stopLossError)
        assertEquals("100", vm.uiState.value.entryPrice)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `editing changes the same trade and keeps what the form does not show`() = runTest {
        val before = trade(id = "t1", pnl = 10.0, mistakes = listOf("FOMO"), strategyId = "s1")
            .copy(strategy = "Breakout")
        val journal = FakeTradeRepository(listOf(before))
        val vm = viewModel(journal)
        vm.startEditing("t1")
        advanceUntilIdle()
        strategies.value = listOf(Strategy(id = "s1", name = "Breakout")) // arrives after the trade
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isEditing)
        vm.onExitPriceChanged("120")
        vm.onSaveTrade()
        advanceUntilIdle()

        val after = journal.trades.value.single()
        assertEquals("t1", after.id)
        assertEquals(20.0, after.profitLoss!!, 1e-9)
        assertEquals(before.tradeDate, after.tradeDate)
        assertEquals(listOf("FOMO"), after.mistakes)
        assertEquals("s1", after.strategyId)
        assertEquals("Breakout", after.strategy)
    }

    @Test
    fun `reopening the same trade after a rotation keeps the typing`() = runTest {
        val vm = viewModel(FakeTradeRepository(listOf(trade(id = "t1", pnl = 10.0))))
        vm.startEditing("t1"); advanceUntilIdle()
        vm.onExitPriceChanged("150")
        vm.startEditing("t1"); advanceUntilIdle()
        assertEquals("150", vm.uiState.value.exitPrice)
    }

    @Test
    fun `a failed save says why and lets the trader try again`() = runTest {
        val journal = FakeTradeRepository().apply { failWith = "Disk full" }
        val vm = viewModel(journal)
        vm.fillIn(); vm.onSaveTrade(); advanceUntilIdle()
        assertEquals("Disk full", vm.uiState.value.error)
        assertFalse(vm.uiState.value.isLoading)
        journal.failWith = null
        vm.onSaveTrade(); advanceUntilIdle()
        assertEquals(1, journal.trades.value.size)
    }

    @Test
    fun `contract size follows the symbol until it is typed by hand`() = runTest {
        val gold = trade(symbol = "XAUUSD", type = TradeType.LONG).copy(multiplier = 100.0)
        val vm = viewModel(FakeTradeRepository(listOf(gold)))
        advanceUntilIdle()
        vm.onSymbolChanged("XAUUSD")
        assertEquals("100", vm.uiState.value.multiplier)
        vm.onSymbolChanged("EURUSD")
        assertEquals("", vm.uiState.value.multiplier)
        vm.onMultiplierChanged("50")
        vm.onSymbolChanged("XAUUSD")
        assertEquals("50", vm.uiState.value.multiplier)
    }
}
