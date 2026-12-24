package com.wallstreet.domain.usecase.trade

import com.wallstreet.testutil.TradeFixtures.trade
import org.junit.Assert.assertEquals
import org.junit.Test

class TradeHistoryQueryTest {

    private val trades = listOf(
        trade(id = "win", pnl = 100.0, daysAgo = 3, symbol = "NIFTY").copy(strategy = "Breakout"),
        trade(id = "loss", pnl = -40.0, daysAgo = 1, symbol = "BANKNIFTY", mistakes = listOf("FOMO")).copy(comments = "chased the open"),
        trade(id = "open", pnl = null, daysAgo = 2, symbol = "TCS"),
        trade(id = "flat", pnl = 0.0, daysAgo = 4, symbol = "TCS"),
    )

    private fun ids(query: TradeHistoryQuery) = query.apply(trades).map { it.id }

    @Test
    fun `filters`() {
        assertEquals(listOf("loss", "open", "win", "flat"), ids(TradeHistoryQuery()))
        assertEquals(listOf("open"), ids(TradeHistoryQuery(filter = HistoryFilter.OPEN)))
        assertEquals(listOf("win"), ids(TradeHistoryQuery(filter = HistoryFilter.WINS)))
        assertEquals(listOf("loss"), ids(TradeHistoryQuery(filter = HistoryFilter.LOSSES)))
        assertEquals(listOf("loss"), ids(TradeHistoryQuery(filter = HistoryFilter.MISTAKES)))
    }

    @Test
    fun `search looks everywhere and needs every word`() {
        assertEquals(listOf("loss", "win"), ids(TradeHistoryQuery("nifty")))
        assertEquals(listOf("win"), ids(TradeHistoryQuery(" break  NIFTY ")))
        assertEquals(listOf("loss"), ids(TradeHistoryQuery("chased")))
        assertEquals(listOf("loss"), ids(TradeHistoryQuery("fomo")))
        assertEquals(emptyList<String>(), ids(TradeHistoryQuery("nifty tcs")))
    }

    @Test
    fun `sorting by result puts open trades last both ways`() {
        assertEquals(listOf("win", "flat", "loss", "open"), ids(TradeHistoryQuery(sort = HistorySort.BIGGEST_WIN)))
        assertEquals(listOf("loss", "flat", "win", "open"), ids(TradeHistoryQuery(sort = HistorySort.BIGGEST_LOSS)))
        assertEquals(listOf("flat", "win", "open", "loss"), ids(TradeHistoryQuery(sort = HistorySort.OLDEST)))
    }
}
