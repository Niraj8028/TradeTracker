package com.wallstreet.presentation.analytics.components

import androidx.compose.runtime.Composable
import com.wallstreet.domain.analytics.DeepAnalysis
import com.wallstreet.domain.model.DayPerformance
import com.wallstreet.domain.model.OverviewStats
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeSummary
import com.wallstreet.domain.model.insights.Insight
import com.wallstreet.presentation.components.InsightsCard

@Composable
fun OverView(
    summary: TradeSummary,
    overviewStats: OverviewStats,
    dayPerformance: DayPerformance,
    allTrades: List<Trade>,
    deep: DeepAnalysis,
    insights: List<Insight> = emptyList(),
    onOpenTrade: (String) -> Unit = {},
) {
    AnalysisPage {
        OverviewKpiStrip(stats = overviewStats)
        InsightsCard(title = "What stands out", insights = insights)
        CoachScoreCard(
            score = deep.score,
            previous = deep.previousScore,
            closedTrades = deep.metrics.closedCount,
        )
        if (deep.metrics.hasTrades) {
            KeyNumbersCard(m = deep.metrics, previous = deep.previous)
            EdgeCard(edge = deep.edge)
            DistributionCard(bins = deep.distribution)
        }
        LongShortCard(summary = summary)
        DayWisePerformance(dayPerformance)
        MonthlyCard(timing = deep.timing)
        Calendar(allTrades = allTrades, onOpenTrade = onOpenTrade)
    }
}
