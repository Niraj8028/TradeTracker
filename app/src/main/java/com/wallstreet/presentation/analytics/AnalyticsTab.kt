package com.wallstreet.presentation.analytics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Tabs of the Analytics screen, in the order they appear. */
enum class AnalyticsTab(val title: String) {
    OVERVIEW("Overview"),
    RISK("Risk"),
    BEHAVIOUR("Habits"),
    MISTAKES("Mistakes"),
    TIMING("Timing"),
    SYMBOLS("Symbols"),
    TREND("Trend"),
    WHAT_IF("What if"),
}

/**
 * Lets another screen open Analytics on a particular tab ("View All" on the mistakes card).
 * Same shape as PendingDeepLink: set by the sender, consumed once by the Analytics screen.
 */
object PendingAnalyticsTab {
    private val _tab = MutableStateFlow<AnalyticsTab?>(null)
    val tab = _tab.asStateFlow()

    fun request(tab: AnalyticsTab) {
        _tab.value = tab
    }

    fun consume() {
        _tab.value = null
    }
}
