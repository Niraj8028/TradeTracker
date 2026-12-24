package com.wallstreet.presentation.trading_plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wallstreet.domain.model.TradingPlan
import com.wallstreet.domain.repository.AuthRepository
import com.wallstreet.domain.repository.TradingPlanRepository
import com.wallstreet.presentation.log_trade.TradeForm
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TradingPlanUiState(
    val accountSize: String = "",
    val riskPercent: String = "",
    val maxDailyLoss: String = "",
    val maxTrades: String = "",
    val riskError: String? = null,
    val saved: Boolean = false,
) {
    fun toPlan() = TradingPlan(
        accountSize = accountSize.toDoubleOrNull()?.takeIf { it > 0 },
        riskPerTradePercent = riskPercent.toDoubleOrNull()?.takeIf { it > 0 },
        maxDailyLoss = maxDailyLoss.toDoubleOrNull()?.takeIf { it > 0 },
        maxTradesPerDay = maxTrades.toIntOrNull()?.takeIf { it > 0 },
    )
}

class TradingPlanViewModel(
    authRepository: AuthRepository,
    private val repository: TradingPlanRepository,
) : ViewModel() {

    private val userId = authRepository.getCurrentUser()?.id
    private val _uiState = MutableStateFlow(TradingPlanUiState())
    val uiState: StateFlow<TradingPlanUiState> = _uiState.asStateFlow()

    init {
        userId?.let { id ->
            viewModelScope.launch {
                val plan = repository.observePlan(id).first()
                _uiState.value = TradingPlanUiState(
                    accountSize = plan.accountSize?.let(TradeForm::plain).orEmpty(),
                    riskPercent = plan.riskPerTradePercent?.let(TradeForm::plain).orEmpty(),
                    maxDailyLoss = plan.maxDailyLoss?.let(TradeForm::plain).orEmpty(),
                    maxTrades = plan.maxTradesPerDay?.toString().orEmpty(),
                )
            }
        }
    }

    fun onAccountSize(value: String) = decimal(value) { copy(accountSize = it) }
    fun onRiskPercent(value: String) = decimal(value) { copy(riskPercent = it, riskError = null) }
    fun onMaxDailyLoss(value: String) = decimal(value) { copy(maxDailyLoss = it) }
    fun onMaxTrades(value: String) {
        if (value.length <= 3 && value.all { it.isDigit() }) _uiState.update { it.copy(maxTrades = value) }
    }

    private fun decimal(value: String, change: TradingPlanUiState.(String) -> TradingPlanUiState) {
        val clean = TradeForm.cleanDecimal(value) ?: return
        _uiState.update { it.change(clean) }
    }

    fun save() {
        val id = userId ?: return
        val percent = _uiState.value.riskPercent.toDoubleOrNull()
        if (percent != null && percent > 100) {
            _uiState.update { it.copy(riskError = "This can't be more than 100%") }
            return
        }
        viewModelScope.launch {
            repository.savePlan(id, _uiState.value.toPlan())
            _uiState.update { it.copy(saved = true) }
        }
    }
}
