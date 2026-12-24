package com.wallstreet.presentation.trade_detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wallstreet.core.result.Result
import com.wallstreet.core.storage.ScreenshotStore
import com.wallstreet.core.util.TradeCalculator
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.repository.TradeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface TradeDetailUiState {
    data object Loading : TradeDetailUiState
    data class Ready(val trade: Trade) : TradeDetailUiState
    /** Deleted here, or on another device. */
    data object Gone : TradeDetailUiState
}

class TradeDetailViewModel(
    private val tradeId: String,
    private val tradeRepository: TradeRepository,
    private val screenshotStore: ScreenshotStore,
) : ViewModel() {

    val uiState: StateFlow<TradeDetailUiState> = tradeRepository.observeTrade(tradeId)
        .map { trade -> trade?.let { TradeDetailUiState.Ready(it) } ?: TradeDetailUiState.Gone }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TradeDetailUiState.Loading)

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun delete() {
        val trade = (uiState.value as? TradeDetailUiState.Ready)?.trade ?: return
        viewModelScope.launch {
            when (val result = tradeRepository.deleteTrade(tradeId)) {
                is Result.Error -> _message.value = result.message
                else -> screenshotStore.discard(trade.imageUrl)
            }
        }
    }

    /** Closes an open trade at [exitPrice]. [justNow] also records the current time as the exit time. */
    fun close(exitPrice: Double, extraFees: Double, justNow: Boolean) {
        val trade = (uiState.value as? TradeDetailUiState.Ready)?.trade ?: return
        viewModelScope.launch {
            val fees = trade.fees + extraFees
            val closed = trade.copy(
                exitPrice = exitPrice,
                fees = fees,
                exitTime = if (justNow) System.currentTimeMillis() else null,
                profitLoss = TradeCalculator.netPnl(
                    trade.tradeType, trade.entryPrice, exitPrice, trade.quantity, trade.multiplier, fees,
                ),
                profitLossPercentage = TradeCalculator.returnPercent(trade.tradeType, trade.entryPrice, exitPrice),
            )
            (tradeRepository.updateTrade(closed) as? Result.Error)?.let { _message.value = it.message }
        }
    }

    fun messageShown() {
        _message.value = null
    }
}
