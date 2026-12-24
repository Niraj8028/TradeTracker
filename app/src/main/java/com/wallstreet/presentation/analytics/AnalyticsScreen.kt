package com.wallstreet.presentation.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallstreet.domain.model.insights.InsightCategory
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.presentation.analytics.components.AppTabRow
import com.wallstreet.presentation.analytics.components.FilterOption
import com.wallstreet.presentation.analytics.components.FilterTab
import com.wallstreet.presentation.analytics.components.MistakesTab
import com.wallstreet.presentation.analytics.components.OverView
import com.wallstreet.presentation.analytics.components.TabItem
import com.wallstreet.presentation.analytics.components.WhatIfTab
import com.wallstreet.presentation.analytics.components.TimingTab
import com.wallstreet.presentation.analytics.components.SymbolsTab
import com.wallstreet.presentation.analytics.components.RiskTab
import com.wallstreet.presentation.analytics.components.BehaviourTab
import androidx.compose.runtime.remember
import com.wallstreet.presentation.analytics.components.TrendTab
import org.koin.androidx.compose.koinViewModel

@Composable
fun AnalyticsScreen(
    onEditPlan: () -> Unit = {},
    onOpenTrade: (String) -> Unit = {},
    viewModel: AnalyticsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tabList = remember { AnalyticsTab.entries.map { TabItem(it.title) } }

    val requestedTab by PendingAnalyticsTab.tab.collectAsStateWithLifecycle()
    LaunchedEffect(requestedTab) {
        requestedTab?.let {
            viewModel.onTabSelect(it.ordinal)
            PendingAnalyticsTab.consume()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        when (val state = uiState) {
            is AnalyticsUiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            is AnalyticsUiState.Error -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(text = state.error, color = MaterialTheme.colorScheme.error)
                }
            }

            is AnalyticsUiState.Success -> {
                AnalyticsContent(
                    state = state,
                    tabList = tabList,
                    onFilterSelect = { option -> viewModel.onSelectFilter(option.toTimePeriod()) },
                    onTabSelect = viewModel::onTabSelect,
                    onEditPlan = onEditPlan,
                    onOpenTrade = onOpenTrade,
                )
            }
        }
    }
}

@Composable
private fun AnalyticsContent(
    state: AnalyticsUiState.Success,
    tabList: List<TabItem>,
    onFilterSelect: (FilterOption) -> Unit,
    onTabSelect: (Int) -> Unit,
    onEditPlan: () -> Unit,
    onOpenTrade: (String) -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = state.selectedTabIndex) { tabList.size }

    // Tab click → jump instantly so currentPage never visits intermediate pages
    LaunchedEffect(state.selectedTabIndex) {
        if (pagerState.currentPage != state.selectedTabIndex) {
            pagerState.scrollToPage(state.selectedTabIndex)
        }
    }

    // Swipe gesture → only notify ViewModel once the pager fully settles
    LaunchedEffect(pagerState.settledPage) {
        if (state.selectedTabIndex != pagerState.settledPage) {
            onTabSelect(pagerState.settledPage)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTabRow(
            tabs = tabList,
            selectedIndex = pagerState.currentPage,
            onTabChange = onTabSelect
        )
        FilterTab(
            filters = FilterOption.all,
            selected = FilterOption.fromTimePeriod(state.selectedFilter),
            onSelectFilter = onFilterSelect
        )

        val byCategory = state.insightsByCategory
        val topInsights = remember(byCategory) {
            byCategory.values.flatten().sortedByDescending { it.priority }.take(OVERVIEW_INSIGHTS)
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f)
        ) { page ->
            when (AnalyticsTab.entries[page]) {
                AnalyticsTab.OVERVIEW -> OverView(
                    summary = state.tradeSummary,
                    overviewStats = state.overviewStats,
                    dayPerformance = state.dayPerformance,
                    allTrades = state.allTrades,
                    deep = state.deep,
                    insights = topInsights,
                    onOpenTrade = onOpenTrade,
                )

                AnalyticsTab.RISK -> RiskTab(
                    deep = state.deep,
                    insights = byCategory[InsightCategory.RISK].orEmpty(),
                )

                AnalyticsTab.BEHAVIOUR -> BehaviourTab(
                    behaviour = state.deep.behaviour,
                    plan = state.deep.plan,
                    insights = byCategory[InsightCategory.DISCIPLINE].orEmpty(),
                    onEditPlan = onEditPlan,
                )

                AnalyticsTab.MISTAKES -> MistakesTab(
                    data = state.mistakesAnalysis,
                    insights = byCategory[InsightCategory.MISTAKES].orEmpty(),
                    comparisons = state.mistakeComparisons,
                    currencySymbol = LocalCurrencySymbol.current,
                )

                AnalyticsTab.TIMING -> TimingTab(
                    timing = state.deep.timing,
                    insights = byCategory[InsightCategory.TIMING].orEmpty(),
                )

                AnalyticsTab.SYMBOLS -> SymbolsTab(symbols = state.deep.symbols)

                AnalyticsTab.TREND -> TrendTab(
                    data = state.trendPerformance,
                    insights = byCategory[InsightCategory.TREND].orEmpty(),
                )

                AnalyticsTab.WHAT_IF -> WhatIfTab(
                    trades = state.periodTrades,
                    levers = state.deep.levers,
                )
            }
        }
    }
}

/** The Overview shows only the most important few; each tab carries the rest of its own. */
private const val OVERVIEW_INSIGHTS = 4
