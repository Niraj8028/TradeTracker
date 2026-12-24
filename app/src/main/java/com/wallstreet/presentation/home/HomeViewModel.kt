package com.wallstreet.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wallstreet.data.sync.SyncScheduler
import com.wallstreet.domain.model.TimePeriod
import com.wallstreet.domain.repository.AuthRepository
import com.wallstreet.domain.analytics.ReviewPrompt
import com.wallstreet.domain.analytics.TodayStatus
import com.wallstreet.domain.repository.ReviewNotesRepository
import com.wallstreet.domain.repository.TradeRepository
import com.wallstreet.domain.repository.TradingPlanRepository
import java.time.LocalDate
import com.wallstreet.domain.usecase.home.ComputeHeatMapDataUsecase
import com.wallstreet.domain.usecase.home.GetEquityCurveDataUsecase
import com.wallstreet.domain.usecase.home.GetHomeStateUsecase
import com.wallstreet.domain.usecase.home.GetMistakesAnalysisUsecase
import com.wallstreet.domain.usecase.home.GetSymbolPerformanceUsecase
import com.wallstreet.domain.usecase.home.RecentTradesDataUsecase
import com.wallstreet.domain.usecase.home.getRecentTradeData
import com.wallstreet.domain.usecase.trade.GetTradesUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

class HomeViewModel(
    private val getTradesUsecase: GetTradesUseCase,
    private val getHomeStateUsecase: GetHomeStateUsecase,
    private val heatMapDataUsecase: ComputeHeatMapDataUsecase,
    private val recentTradesDataUsecase: RecentTradesDataUsecase,
    private val equityCurveDataUsecase: GetEquityCurveDataUsecase,
    private val mistakesAnalysisUsecase: GetMistakesAnalysisUsecase,
    private val symbolPerformanceUsecase: GetSymbolPerformanceUsecase,
    private val authRepository: AuthRepository,
    private val syncScheduler: SyncScheduler,
    private val tradeRepository: TradeRepository,
    private val tradingPlanRepository: TradingPlanRepository,
    private val reviewNotesRepository: ReviewNotesRepository
) : ViewModel() {

    init {
        authRepository.getCurrentUser()?.id?.let { userId ->
            syncScheduler.scheduleSync(userId)
            viewModelScope.launch {
                tradeRepository.seedFromFirestore(userId)
                tradingPlanRepository.restorePlanIfMissing(userId)
                reviewNotesRepository.restoreMissing(userId)
            }
        }
    }

    val selectedPeriod = MutableStateFlow(TimePeriod.ONE_MONTH)

    val homeUiState: StateFlow<HomeUiState> = selectedPeriod
        .flatMapLatest { period ->
            val userId = authRepository.getCurrentUser()?.id
                ?: return@flatMapLatest flowOf(HomeUiState.Loading)
            val heatmapPeriod = if (period == TimePeriod.ONE_WEEK) TimePeriod.ONE_MONTH else period
            combine(
                getTradesUsecase(userId, period),
                getTradesUsecase(userId, heatmapPeriod),
                tradingPlanRepository.observePlan(userId),
                reviewNotesRepository.observeNotes(userId)
            ) { trades, heatmapTrades, plan, reviewNotes ->
                HomeUiState.Success(
                    stats = getHomeStateUsecase(trades),
                    recentTrades = getRecentTradeData(heatmapTrades),
                    heatMapData = heatMapDataUsecase(heatmapTrades, 4),
                    selectedPeriod = period,
                    equityCurveData = equityCurveDataUsecase(trades),
                    mistakesAnalysisData = mistakesAnalysisUsecase(trades),
                    symbolPerformance = symbolPerformanceUsecase(trades),
                    plan = plan,
                    today = TodayStatus.of(trades, plan, LocalDate.now()),
                    // The heat map always covers at least a month, so last week is in there.
                    review = ReviewPrompt.of(heatmapTrades, reviewNotes, LocalDate.now())
                ) as HomeUiState
            }
                .flowOn(Dispatchers.Default)
                .catch { e ->
                    emit(HomeUiState.Error(e.message ?: "Unknown error"))
                }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = HomeUiState.Loading
        )

    fun onPeriodSelected(period: TimePeriod) {
        selectedPeriod.value = period
    }

    fun deleteTrade(tradeId: String) {
        viewModelScope.launch {
            tradeRepository.deleteTrade(tradeId)
        }
    }

}
