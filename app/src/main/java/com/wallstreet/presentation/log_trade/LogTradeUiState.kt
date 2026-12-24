package com.wallstreet.presentation.log_trade

import com.wallstreet.domain.analytics.TodayStatus
import com.wallstreet.domain.model.Strategy
import com.wallstreet.domain.model.TradeEmotion
import com.wallstreet.domain.model.TradeType
import com.wallstreet.domain.model.TradingPlan
import com.wallstreet.domain.model.TrendDirection
import java.time.LocalDate
import java.time.LocalTime

data class LogTradeUiState(
    /** Set while editing an existing trade; `null` when logging a new one. */
    val editingId: String? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val success: Boolean = false,

    // Form fields
    val tradeType: TradeType = TradeType.LONG,
    val symbol: String = "",
    val quantity: String = "",
    val entryPrice: String = "",
    val exitPrice: String = "",
    val stopLoss: String = "",
    val target: String = "",
    val fees: String = "",
    val multiplier: String = "",
    val day: LocalDate = LocalDate.now(),
    val entryTime: LocalTime? = null,
    val exitTime: LocalTime? = null,
    /** Only for trades held past the day they were opened. */
    val exitDay: LocalDate? = null,
    val selectedStrategy: Strategy? = null,
    val trendDirection: TrendDirection? = null,
    val emotion: TradeEmotion? = null,
    val followedPlan: Boolean? = null,
    val rating: Int? = null,
    val selectedMistakes: Set<String> = emptySet(),
    val comments: String = "",
    val imageUri: String? = null,

    // Choices and context
    val strategies: List<Strategy> = emptyList(),
    val recentSymbols: List<String> = emptyList(),
    val plan: TradingPlan = TradingPlan(),
    val today: TodayStatus? = null,

    // Validation
    val symbolError: String? = null,
    val quantityError: String? = null,
    val entryPriceError: String? = null,
    val exitPriceError: String? = null,
    val stopLossError: String? = null,
    val targetError: String? = null,
    val multiplierError: String? = null,
    val timeError: String? = null,
) {
    val isEditing: Boolean get() = editingId != null

    val hasErrors: Boolean
        get() = listOf(
            symbolError, quantityError, entryPriceError, exitPriceError,
            stopLossError, targetError, multiplierError, timeError,
        ).any { it != null }
}
