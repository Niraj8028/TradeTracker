package com.wallstreet.presentation.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wallstreet.domain.csv.TradeCsvExporter
import com.wallstreet.domain.model.RecentTradeItem
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.repository.AuthRepository
import com.wallstreet.domain.repository.TradeRepository
import com.wallstreet.domain.usecase.home.toListItem
import com.wallstreet.domain.usecase.trade.HistoryFilter
import com.wallstreet.domain.usecase.trade.HistorySort
import com.wallstreet.domain.usecase.trade.TradeHistoryQuery
import com.wallstreet.core.util.TradeMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TradeHistoryUiState(
    val isLoading: Boolean = true,
    val totalTrades: Int = 0,
    val rows: List<RecentTradeItem> = emptyList(),
    val netPnl: Double = 0.0,
    val winRate: Double = 0.0,
    val closedCount: Int = 0,
)

class TradeHistoryViewModel(
    authRepository: AuthRepository,
    private val tradeRepository: TradeRepository,
) : ViewModel() {

    private val userId = authRepository.getCurrentUser()?.id

    private val _query = MutableStateFlow(TradeHistoryQuery())
    val query: StateFlow<TradeHistoryQuery> = _query.asStateFlow()

    val uiState: StateFlow<TradeHistoryUiState> = combine(
        userId?.let { tradeRepository.getAllTrades(it) } ?: flowOf(emptyList()),
        _query,
    ) { trades, query ->
        val matching = query.apply(trades)
        val closed = matching.filter { it.profitLoss != null }
        TradeHistoryUiState(
            isLoading = false,
            totalTrades = trades.size,
            rows = matching.map { it.toListItem() },
            netPnl = closed.sumOf { it.profitLoss ?: 0.0 },
            winRate = TradeMath.winRate(closed),
            closedCount = closed.size,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TradeHistoryUiState())

    fun onSearch(text: String) = _query.update { it.copy(text = text) }
    fun onFilter(filter: HistoryFilter) = _query.update { it.copy(filter = filter) }
    fun onSort(sort: HistorySort) = _query.update { it.copy(sort = sort) }

    fun delete(tradeId: String) {
        viewModelScope.launch { tradeRepository.deleteTrade(tradeId) }
    }

    /** The whole journal as CSV, whatever is filtered on screen: a backup must be complete. */
    suspend fun exportCsv(): String = withContext(Dispatchers.Default) {
        val trades: List<Trade> = userId?.let { tradeRepository.getAllTrades(it).first() }.orEmpty()
        TradeCsvExporter.export(trades)
    }
}
