package com.wallstreet.domain.usecase.trade

import com.wallstreet.domain.model.Trade

enum class HistoryFilter(val label: String) { ALL("All"), OPEN("Open"), WINS("Wins"), LOSSES("Losses"), MISTAKES("Mistakes") }

enum class HistorySort(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    BIGGEST_WIN("Biggest win first"),
    BIGGEST_LOSS("Biggest loss first"),
}

data class TradeHistoryQuery(
    val text: String = "",
    val filter: HistoryFilter = HistoryFilter.ALL,
    val sort: HistorySort = HistorySort.NEWEST,
) {
    /**
     * Trades matching every word of [text] in the symbol, strategy, notes or mistakes. Sorting by
     * result leaves open trades at the end, since they don't have one.
     */
    fun apply(trades: List<Trade>): List<Trade> {
        val words = text.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val matching = trades.filter { trade -> filter.accepts(trade) && words.all { trade.mentions(it) } }
        return when (sort) {
            HistorySort.NEWEST -> matching.sortedWith(byTime.reversed())
            HistorySort.OLDEST -> matching.sortedWith(byTime)
            HistorySort.BIGGEST_WIN ->
                matching.sortedByDescending { it.profitLoss ?: Double.NEGATIVE_INFINITY }
            HistorySort.BIGGEST_LOSS ->
                matching.sortedBy { it.profitLoss ?: Double.POSITIVE_INFINITY }
        }
    }

    private fun HistoryFilter.accepts(trade: Trade): Boolean = when (this) {
        HistoryFilter.ALL -> true
        HistoryFilter.OPEN -> trade.profitLoss == null
        HistoryFilter.WINS -> (trade.profitLoss ?: 0.0) > 0.0
        HistoryFilter.LOSSES -> (trade.profitLoss ?: 0.0) < 0.0
        HistoryFilter.MISTAKES -> trade.mistakes.isNotEmpty()
    }

    private fun Trade.mentions(word: String): Boolean =
        symbol.lowercase().contains(word) || strategy.lowercase().contains(word) ||
            (comments ?: notes).lowercase().contains(word) || mistakes.any { it.lowercase().contains(word) }

    private companion object {
        val byTime: Comparator<Trade> = compareBy({ it.tradeDate }, { it.createAt ?: 0L }, { it.id })
    }
}
