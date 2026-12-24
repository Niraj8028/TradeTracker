package com.wallstreet.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.wallstreet.core.notification.PendingDeepLink
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import com.wallstreet.presentation.analytics.AnalyticsScreen
import com.wallstreet.presentation.components.AppBottomBar
import com.wallstreet.presentation.home.HomeScreen
import com.wallstreet.presentation.trading_plan.TradingPlanScreen
import com.wallstreet.presentation.trade_detail.TradeDetailScreen
import com.wallstreet.presentation.import_trades.ImportTradesScreen
import com.wallstreet.presentation.home.HomeLinks
import com.wallstreet.presentation.history.TradeHistoryScreen
import com.wallstreet.presentation.analytics.PendingAnalyticsTab
import com.wallstreet.presentation.analytics.AnalyticsTab
import com.wallstreet.presentation.log_trade.LogTradeScreen
import com.wallstreet.presentation.profile.ProfileScreen
import com.wallstreet.presentation.profile.screens.DeleteAccountScreen
import com.wallstreet.presentation.review.ReviewScreen
import com.wallstreet.presentation.strategy.StrategiesScreen
import com.wallstreet.presentation.strategy.detail.StrategyDetailsScreen
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic

@Composable
fun HomeNavigation(onLogout: () -> Unit, modifier: Modifier = Modifier) {

    val slideFromRight = remember { mutableStateOf(true) }
    val tabKeys = remember { BottomNavItem.items.map { it.key }.toSet() }

    val homeBackStack = rememberNavBackStack(
        configuration = SavedStateConfiguration {
            serializersModule = SerializersModule {
                polymorphic(NavKey::class) {
                    subclass(
                        AppRoute.Home.DashboardRoute::class,
                        AppRoute.Home.DashboardRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.TradeHistoryRoute::class,
                        AppRoute.Home.TradeHistoryRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.LogTradeRoute::class,
                        AppRoute.Home.LogTradeRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.StrategiesRoute::class,
                        AppRoute.Home.StrategiesRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.ProfileRoute::class,
                        AppRoute.Home.ProfileRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.EquityMetricsRoute::class,
                        AppRoute.Home.EquityMetricsRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.MistakeAnalysisRoute::class,
                        AppRoute.Home.MistakeAnalysisRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.CalendarRoute::class,
                        AppRoute.Home.CalendarRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.JournalDetailRoute::class,
                        AppRoute.Home.JournalDetailRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.EditTradeRoute::class,
                        AppRoute.Home.EditTradeRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.TradingPlanRoute::class,
                        AppRoute.Home.TradingPlanRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.ImportTradesRoute::class,
                        AppRoute.Home.ImportTradesRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.ReviewRoute::class,
                        AppRoute.Home.ReviewRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.StrategyDetailRoute::class,
                        AppRoute.Home.StrategyDetailRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.DeleteAccountRoute::class,
                        AppRoute.Home.DeleteAccountRoute.serializer()
                    )
                    subclass(
                        AppRoute.Home.AnalyticsRoute::class,
                        AppRoute.Home.AnalyticsRoute.serializer()
                    )
                }
            }
        },
        AppRoute.Home.DashboardRoute
    )

    val goBack: () -> Unit = {
        if (homeBackStack.size > 1) homeBackStack.removeLastOrNull()
    }

    val openLogTradeRequested by PendingDeepLink.openLogTrade.collectAsState()
    LaunchedEffect(openLogTradeRequested) {
        if (openLogTradeRequested) {
            if (homeBackStack.last() != AppRoute.Home.LogTradeRoute) {
                homeBackStack.add(AppRoute.Home.LogTradeRoute)
            }
            PendingDeepLink.consume()
        }
    }

    val openReviewRequested by PendingDeepLink.openReview.collectAsState()
    LaunchedEffect(openReviewRequested) {
        if (openReviewRequested) {
            if (homeBackStack.last() != AppRoute.Home.ReviewRoute) {
                homeBackStack.add(AppRoute.Home.ReviewRoute)
            }
            PendingDeepLink.consume()
        }
    }

    Scaffold(
        modifier = modifier,
        bottomBar = {
            HomeBottomBar(homeBackStack, tabKeys, slideFromRight)
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            NavDisplay(
                backStack = homeBackStack,
                onBack = {
                    if (homeBackStack.size > 1) {
                        homeBackStack.removeLastOrNull()
                    }
                },
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator()
                ),
                transitionSpec = {
                    if (slideFromRight.value) {
                        slideInHorizontally(
                            animationSpec = tween(300, easing = FastOutSlowInEasing),
                            initialOffsetX = { it }
                        ) togetherWith slideOutHorizontally(
                            animationSpec = tween(300, easing = FastOutSlowInEasing),
                            targetOffsetX = { -it / 4 }
                        )
                    } else {
                        slideInHorizontally(
                            animationSpec = tween(300, easing = FastOutSlowInEasing),
                            initialOffsetX = { -it }
                        ) togetherWith slideOutHorizontally(
                            animationSpec = tween(300, easing = FastOutSlowInEasing),
                            targetOffsetX = { it / 4 }
                        )
                    }
                },
                popTransitionSpec = {
                    slideInHorizontally(
                        animationSpec = tween(300, easing = FastOutSlowInEasing),
                        initialOffsetX = { -it / 4 }
                    ) togetherWith slideOutHorizontally(
                        animationSpec = tween(300, easing = FastOutSlowInEasing),
                        targetOffsetX = { it }
                    )
                },
                predictivePopTransitionSpec = {
                    slideInHorizontally(
                        animationSpec = tween(300, easing = FastOutSlowInEasing),
                        initialOffsetX = { -it / 4 }
                    ) togetherWith slideOutHorizontally(
                        animationSpec = tween(300, easing = FastOutSlowInEasing),
                        targetOffsetX = { it }
                    )
                },

                entryProvider = entryProvider {

                    // ---- Bottom nav tabs ----

                    entry<AppRoute.Home.DashboardRoute> {
                        HomeScreen(
                            links = HomeLinks(
                                onOpenTrade = { homeBackStack.add(AppRoute.Home.JournalDetailRoute(it)) },
                                onSeeAllTrades = { homeBackStack.add(AppRoute.Home.TradeHistoryRoute) },
                                onSeeMistakes = {
                                    PendingAnalyticsTab.request(AnalyticsTab.MISTAKES)
                                    slideFromRight.value = true
                                    homeBackStack.add(AppRoute.Home.AnalyticsRoute)
                                },
                                onEditPlan = { homeBackStack.add(AppRoute.Home.TradingPlanRoute) },
                                onReview = { homeBackStack.add(AppRoute.Home.ReviewRoute) },
                            )
                        )
                    }
                    entry<AppRoute.Home.AnalyticsRoute> {
                        AnalyticsScreen(
                            onEditPlan = { homeBackStack.add(AppRoute.Home.TradingPlanRoute) },
                            onOpenTrade = { homeBackStack.add(AppRoute.Home.JournalDetailRoute(it)) }
                        )
                    }
                    entry<AppRoute.Home.TradeHistoryRoute> {
                        TradeHistoryScreen(
                            onBack = goBack,
                            onOpenTrade = { homeBackStack.add(AppRoute.Home.JournalDetailRoute(it)) },
                            onImport = { homeBackStack.add(AppRoute.Home.ImportTradesRoute) }
                        )
                    }
                    entry<AppRoute.Home.TradingPlanRoute> {
                        TradingPlanScreen(onBack = goBack)
                    }
                    entry<AppRoute.Home.ReviewRoute> {
                        ReviewScreen(
                            onBack = goBack,
                            onOpenTrade = { homeBackStack.add(AppRoute.Home.JournalDetailRoute(it)) }
                        )
                    }
                    entry<AppRoute.Home.ImportTradesRoute> {
                        ImportTradesScreen(
                            onBack = goBack,
                            onDone = {
                                // The list may already be underneath; never stack it twice.
                                homeBackStack.remove(AppRoute.Home.ImportTradesRoute)
                                if (homeBackStack.last() != AppRoute.Home.TradeHistoryRoute) {
                                    homeBackStack.add(AppRoute.Home.TradeHistoryRoute)
                                }
                            }
                        )
                    }
                    entry<AppRoute.Home.EditTradeRoute> { key ->
                        LogTradeScreen(onNavigateBack = goBack, editTradeId = key.tradeId)
                    }
                    entry<AppRoute.Home.StrategiesRoute> {
                        Text("Strategies")
                    }
                    entry<AppRoute.Home.EquityMetricsRoute> {
                        Text("Equity Metrics")
                    }
                    entry<AppRoute.Home.ProfileRoute> {
                        ProfileScreen(
                            onLogout = onLogout,
                            onDeleteAccount = { homeBackStack.add(AppRoute.Home.DeleteAccountRoute) },
                            onEditPlan = { homeBackStack.add(AppRoute.Home.TradingPlanRoute) },
                            onImportTrades = { homeBackStack.add(AppRoute.Home.ImportTradesRoute) },
                            onSeeAllTrades = { homeBackStack.add(AppRoute.Home.TradeHistoryRoute) },
                            onReview = { homeBackStack.add(AppRoute.Home.ReviewRoute) }
                        )
                    }
                    entry<AppRoute.Home.CalendarRoute> {
                        StrategiesScreen(
                            onStrategyClick = { strategyId ->
                                homeBackStack.add(AppRoute.Home.StrategyDetailRoute(strategyId))
                            },
                            onAddStrategy = { },
                        )
                    }

                    // ---- Push screens (no bottom bar) ----

                    entry<AppRoute.Home.LogTradeRoute> {
                        LogTradeScreen(
                            onNavigateBack = {
                                if (homeBackStack.size > 1) {
                                    homeBackStack.removeLastOrNull()
                                }
                            },
                            onNavigateToHome = {
                                while (homeBackStack.size > 1) {
                                    homeBackStack.removeLastOrNull()
                                }
                            }
                        )
                    }
                    entry<AppRoute.Home.MistakeAnalysisRoute> {
                        Text("Mistake Analysis")
                    }
                    entry<AppRoute.Home.JournalDetailRoute> { key ->
                        TradeDetailScreen(
                            tradeId = key.tradeId,
                            onBack = goBack,
                            onEdit = { homeBackStack.add(AppRoute.Home.EditTradeRoute(key.tradeId)) }
                        )
                    }
                    entry<AppRoute.Home.StrategyDetailRoute> { key ->
                        StrategyDetailsScreen(
                            strategyId = key.strategyId,
                            onBack = {
                                if (homeBackStack.size > 1) {
                                    homeBackStack.removeLastOrNull()
                                }
                            }
                        )
                    }
                    entry<AppRoute.Home.DeleteAccountRoute> {
                        DeleteAccountScreen(
                            onBack = {
                                if (homeBackStack.size > 1) {
                                    homeBackStack.removeLastOrNull()
                                }
                            },
                            onDelete = onLogout
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun HomeBottomBar(
    backStack: NavBackStack<NavKey>,
    tabKeys: Set<NavKey>,
    slideFromRight: MutableState<Boolean>
) {
    val currentKey by remember { derivedStateOf { backStack.last() } }

    if (currentKey !in tabKeys) {
        Spacer(modifier = Modifier.fillMaxWidth().navigationBarsPadding())
        return
    }

    AppBottomBar(
        currentKey = currentKey,
        onItemClick = { key ->
            if (backStack.last() != key) {
                val currentIndex = BottomNavItem.items.indexOfFirst { it.key == backStack.last() }
                val targetIndex = BottomNavItem.items.indexOfFirst { it.key == key }
                slideFromRight.value = targetIndex > currentIndex

                while (backStack.size > 1 && backStack.last() in tabKeys) {
                    backStack.removeLastOrNull()
                }
                backStack.add(key)
            }
        },
        onFabClick = {
            backStack.add(AppRoute.Home.LogTradeRoute)
        }
    )
}
