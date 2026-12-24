package com.wallstreet.presentation.trade_detail

import app.cash.turbine.test
import com.wallstreet.core.storage.ScreenshotStore
import com.wallstreet.testutil.FakeTradeRepository
import com.wallstreet.testutil.MainDispatcherRule
import com.wallstreet.testutil.TradeFixtures.trade
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class TradeDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val open = trade(id = "t1", pnl = null).copy(quantity = 10.0, fees = 2.0)

    private fun viewModel(journal: FakeTradeRepository) =
        TradeDetailViewModel("t1", journal, mockk<ScreenshotStore>(relaxed = true))

    @Test
    fun `closing an open trade works out the result after all fees`() = runTest {
        val vm = viewModel(FakeTradeRepository(listOf(open)))
        vm.uiState.test {
            assertEquals(TradeDetailUiState.Loading, awaitItem())
            assertNull((awaitItem() as TradeDetailUiState.Ready).trade.profitLoss)
            vm.close(exitPrice = 104.0, extraFees = 3.0, justNow = true)
            val closed = (awaitItem() as TradeDetailUiState.Ready).trade
            assertEquals(35.0, closed.profitLoss!!, 1e-9)
            assertEquals(5.0, closed.fees, 1e-9)
            assertNotNull(closed.exitTime)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `closing at an earlier moment leaves the exit time empty`() = runTest {
        val vm = viewModel(FakeTradeRepository(listOf(open)))
        vm.uiState.test {
            awaitItem(); awaitItem()
            vm.close(exitPrice = 98.0, extraFees = 0.0, justNow = false)
            val closed = (awaitItem() as TradeDetailUiState.Ready).trade
            assertNull(closed.exitTime)
            assertEquals(-22.0, closed.profitLoss!!, 1e-9)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a deleted trade is reported as gone`() = runTest {
        val vm = viewModel(FakeTradeRepository(listOf(open)))
        vm.uiState.test {
            awaitItem(); awaitItem()
            vm.delete()
            assertEquals(TradeDetailUiState.Gone, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }
}
