package com.wallstreet.presentation.log_trade

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wallstreet.core.constants.AppConstants
import com.wallstreet.core.result.Result
import com.wallstreet.core.storage.ScreenshotStore
import com.wallstreet.domain.analytics.TodayStatus
import com.wallstreet.domain.model.Strategy
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeEmotion
import com.wallstreet.domain.model.TradeType
import com.wallstreet.domain.model.TrendDirection
import com.wallstreet.domain.repository.AuthRepository
import com.wallstreet.domain.repository.TradeRepository
import com.wallstreet.domain.repository.TradingPlanRepository
import com.wallstreet.domain.usecase.strategy.GetStrategyUseCase
import com.wallstreet.domain.usecase.trade.AddTradeUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.LocalDate
import java.time.LocalTime

class LogTradeViewModel(
    private val addTradeUseCase: AddTradeUseCase,
    private val authRepository: AuthRepository,
    private val getStrategyUseCase: GetStrategyUseCase,
    private val tradeRepository: TradeRepository,
    private val tradingPlanRepository: TradingPlanRepository,
    private val screenshotStore: ScreenshotStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LogTradeUiState())
    val uiState: StateFlow<LogTradeUiState> = _uiState.asStateFlow()
    val mistakes = AppConstants.mistakes

    /** The trade being edited, exactly as saved. */
    private var original: Trade? = null

    /** Contract size last used for each symbol, so gold lots only have to be set up once. */
    private var knownMultipliers: Map<String, Double> = emptyMap()

    init {
        observeStrategies()
        observeJournal()
    }

    private fun observeStrategies() {
        viewModelScope.launch {
            getStrategyUseCase()
                // Losing the live list (signed out, no permission) must not crash the form.
                .catch { Timber.w(it, "Strategies unavailable") }
                .collect { list -> _uiState.update { it.copy(strategies = list) } }
        }
    }

    private fun observeJournal() {
        val userId = authRepository.getCurrentUser()?.id ?: return
        viewModelScope.launch {
            combine(
                tradeRepository.getAllTrades(userId),
                tradingPlanRepository.observePlan(userId),
            ) { trades, plan -> trades to plan }
                .catch { Timber.w(it, "Journal context unavailable") }
                .collect { (trades, plan) ->
                    knownMultipliers = trades.sortedBy { it.tradeDate }
                        .associate { it.symbol to it.multiplier }
                    _uiState.update {
                        it.copy(
                            recentSymbols = trades.map { t -> t.symbol }.filter(String::isNotBlank)
                                .distinct().take(MAX_RECENT_SYMBOLS),
                            plan = plan,
                            today = TodayStatus.of(trades, plan, LocalDate.now()),
                        )
                    }
                }
        }
    }

    /** Loads a saved trade into the form once; later calls (rotation) keep what was typed. */
    fun startEditing(tradeId: String) {
        if (original?.id == tradeId) return
        viewModelScope.launch {
            val trade = tradeRepository.getTrade(tradeId)
            if (trade == null) {
                _uiState.update { it.copy(error = "This trade no longer exists") }
                return@launch
            }
            original = trade
            _uiState.update { TradeForm.fromTrade(trade, it.strategies, base = it) }
        }
    }

    fun onImageSelected(uri: String) = _uiState.update { it.copy(imageUri = uri.ifBlank { null }) }

    fun onTradeTypeChanged(tradeType: TradeType) = _uiState.update {
        it.copy(
            tradeType = tradeType,
            exitPriceError = null, entryPriceError = null, stopLossError = null, targetError = null,
        )
    }

    fun onTrendDirectionSelected(dir: TrendDirection) =
        _uiState.update { it.copy(trendDirection = dir.takeIf { _ -> it.trendDirection != dir }) }

    fun onSymbolChanged(symbol: String) {
        val clean = symbol.uppercase()
        _uiState.update { state ->
            // Follow the symbol's usual contract size until the trader types one of their own.
            val previousAuto = knownMultipliers[state.symbol]?.let(::multiplierText).orEmpty()
            val followsSymbol = state.multiplier.isEmpty() || state.multiplier == previousAuto
            state.copy(
                symbol = clean,
                symbolError = null,
                multiplier = if (followsSymbol) knownMultipliers[clean]?.let(::multiplierText).orEmpty()
                else state.multiplier,
            )
        }
    }

    private fun multiplierText(value: Double): String = if (value == 1.0) "" else TradeForm.plain(value)

    fun onQuantityChanged(value: String) = decimal(value) { copy(quantity = it, quantityError = null) }
    fun onEntryPriceChanged(value: String) =
        decimal(value) { copy(entryPrice = it, entryPriceError = null, stopLossError = null, targetError = null) }
    fun onExitPriceChanged(value: String) = decimal(value) { copy(exitPrice = it, exitPriceError = null, timeError = null) }
    fun onStopLossChanged(value: String) = decimal(value) { copy(stopLoss = it, stopLossError = null) }
    fun onTargetChanged(value: String) = decimal(value) { copy(target = it, targetError = null) }
    fun onFeesChanged(value: String) = decimal(value) { copy(fees = it) }
    fun onMultiplierChanged(value: String) = decimal(value) { copy(multiplier = it, multiplierError = null) }

    private fun decimal(value: String, change: LogTradeUiState.(String) -> LogTradeUiState) {
        val clean = TradeForm.cleanDecimal(value) ?: return
        _uiState.update { it.change(clean) }
    }

    /** Fills in the quantity that risks exactly what the plan allows. */
    fun onUseSuggestedQuantity(quantity: Double) =
        _uiState.update { it.copy(quantity = TradeForm.plain(quantity), quantityError = null) }

    fun onStrategySelected(strategy: Strategy?) = _uiState.update { it.copy(selectedStrategy = strategy) }

    fun onMistakeToggled(mistake: String) = _uiState.update { state ->
        val updated = if (mistake in state.selectedMistakes) state.selectedMistakes - mistake
        else state.selectedMistakes + mistake
        state.copy(selectedMistakes = updated)
    }

    fun onDayChange(day: LocalDate) = _uiState.update {
        it.copy(day = day, exitDay = it.exitDay?.takeIf { exit -> exit > day }, timeError = null)
    }

    fun onEntryTimeChange(time: LocalTime?) = _uiState.update { it.copy(entryTime = time, timeError = null) }
    fun onExitTimeChange(time: LocalTime?) =
        _uiState.update { it.copy(exitTime = time, exitDay = if (time == null) null else it.exitDay, timeError = null) }

    fun onExitDayChange(day: LocalDate) =
        _uiState.update { it.copy(exitDay = day.takeIf { d -> d != it.day }, timeError = null) }

    fun onEmotionSelected(emotion: TradeEmotion) =
        _uiState.update { it.copy(emotion = emotion.takeIf { _ -> it.emotion != emotion }) }

    fun onFollowedPlanSelected(followed: Boolean) =
        _uiState.update { it.copy(followedPlan = followed.takeIf { _ -> it.followedPlan != followed }) }

    fun onRatingSelected(rating: Int) =
        _uiState.update { it.copy(rating = rating.takeIf { _ -> it.rating != rating }) }

    fun onCommentsAdded(comment: String) = _uiState.update { it.copy(comments = comment) }

    fun onSaveTrade() {
        if (_uiState.value.isLoading) return
        val user = authRepository.getCurrentUser()
        if (user == null) {
            _uiState.update { it.copy(error = "User not logged in") }
            return
        }
        _uiState.update { TradeForm.validate(it) }
        if (_uiState.value.hasErrors) {
            _uiState.update { it.copy(error = "Some fields need another look") }
            return
        }

        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val state = _uiState.value
            val before = original
            val image = screenshotStore.keep(state.imageUri)
            val trade = TradeForm.toTrade(state, user.id, image, before)

            val result = if (before == null) addTradeUseCase(trade) else tradeRepository.updateTrade(trade)
            when (result) {
                is Result.Error -> _uiState.update { it.copy(error = result.message, isLoading = false) }
                is Result.Success -> {
                    if (before?.imageUrl != null && before.imageUrl != image) screenshotStore.discard(before.imageUrl)
                    original = null
                    // A clean form, but keep what the journal feeds in: it may already have refreshed.
                    _uiState.update {
                        LogTradeUiState(
                            strategies = it.strategies, recentSymbols = it.recentSymbols,
                            plan = it.plan, today = it.today, success = true,
                        )
                    }
                }
                Result.Loading -> Unit
            }
        }
    }

    fun resetSuccess() = _uiState.update { it.copy(success = false) }

    private companion object {
        const val MAX_RECENT_SYMBOLS = 6
    }
}
