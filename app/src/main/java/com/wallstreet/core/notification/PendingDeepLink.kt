package com.wallstreet.core.notification

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Carries a "notification was tapped, open Log Trade" signal from [com.wallstreet.MainActivity]
 * down into the Home nav graph, which lives several composable layers below it. Mirrors
 * [com.wallstreet.core.splash.SplashGate]'s shape.
 */
object PendingDeepLink {
    private val _openLogTrade = MutableStateFlow(false)
    val openLogTrade = _openLogTrade.asStateFlow()

    fun requestLogTrade() {
        _openLogTrade.value = true
    }

    fun consume() {
        _openLogTrade.value = false
    }
}
