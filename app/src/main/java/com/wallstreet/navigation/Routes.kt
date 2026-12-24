package com.wallstreet.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable


@Serializable
sealed interface AppRoute : NavKey {
// Auth flow

    @Serializable
    data object OnBoarding : AppRoute, NavKey {
        @Serializable
        data object Welcome : NavKey

        @Serializable
        data object Onboarding : NavKey


        @Serializable
        data object Login : NavKey

        @Serializable
        data object Register : NavKey

        @Serializable
        data class EmailVerificationScreen(val email: String) : NavKey
    }

// Bottom nav destinations

    @Serializable
    data object Home : AppRoute, NavKey {

        @Serializable
        data object DashboardRoute : NavKey

        @Serializable
        data object TradeHistoryRoute : NavKey

        @Serializable
        data object LogTradeRoute : NavKey

        @Serializable
        data object StrategiesRoute : NavKey

        @Serializable
        data object ProfileRoute : NavKey

        // Push screens
        @Serializable
        data object EquityMetricsRoute : NavKey

        @Serializable
        data object MistakeAnalysisRoute : NavKey

        @Serializable
        data object CalendarRoute : NavKey

        // Screens with arguments
        @Serializable
        data class JournalDetailRoute(val tradeId: String) : NavKey

        @Serializable
        data class EditTradeRoute(val tradeId: String) : NavKey

        @Serializable
        data object TradingPlanRoute : NavKey

        @Serializable
        data object ImportTradesRoute : NavKey

        @Serializable
        data object ReviewRoute : NavKey

        @Serializable
        data class StrategyDetailRoute(val strategyId: String) : NavKey

        @Serializable
        data object DeleteAccountRoute : NavKey

        @Serializable
        data object AnalyticsRoute : NavKey

    }
}