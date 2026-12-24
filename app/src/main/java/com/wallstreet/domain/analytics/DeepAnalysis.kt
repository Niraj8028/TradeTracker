package com.wallstreet.domain.analytics

import com.wallstreet.domain.model.TimePeriod
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradingPlan
import com.wallstreet.domain.model.toDuration
import java.time.LocalDate
import java.time.ZoneId

/** Every analysis of one period, worked out together so all the tabs agree with each other. */
data class DeepAnalysis(
    val metrics: PerformanceMetrics,
    /** The equally long period before this one, or `null` when there's too little to compare with. */
    val previous: PerformanceMetrics?,
    val score: CoachScore?,
    val previousScore: CoachScore?,
    val risk: RMultipleAnalysis?,
    val drawdown: DrawdownAnalysis,
    val distribution: List<PnlBin>,
    val timing: TimingAnalysis,
    val behaviour: BehaviourAnalysis,
    /** Every symbol traded, most profitable first. */
    val symbols: List<GroupStat>,
    val levers: List<WhatIfOutcome>,
    val projection: FutureProjection?,
    val edge: EdgeCheck?,
    val plan: PlanAdherence?,
) {
    companion object {
        val EMPTY: DeepAnalysis = BuildDeepAnalysisUseCase()(emptyList(), TimePeriod.ALL)
    }
}

/** Pure: takes the full history, returns the finished analysis for [TimePeriod]. */
class BuildDeepAnalysisUseCase {

    operator fun invoke(
        allTrades: List<Trade>,
        period: TimePeriod,
        plan: TradingPlan = TradingPlan(),
        today: LocalDate = LocalDate.now(),
    ): DeepAnalysis {
        val (current, before) = split(allTrades, period, today)
        val metrics = PerformanceMetrics.of(current)
        val risk = RMultipleAnalysis.of(current)
        val previous = before?.let { PerformanceMetrics.of(it) }?.takeIf { it.closedCount >= MIN_PREVIOUS }

        return DeepAnalysis(
            metrics = metrics,
            previous = previous,
            score = CoachScore.of(current, metrics, risk),
            previousScore = previous?.let { CoachScore.of(before, it, RMultipleAnalysis.of(before)) },
            risk = risk,
            drawdown = DrawdownAnalysis.of(current),
            distribution = PnlDistribution.of(current),
            timing = TimingAnalysis.of(current),
            behaviour = BehaviourAnalysis.of(current),
            symbols = current.filter { it.profitLoss != null && it.symbol.isNotBlank() }
                .groupBy { it.symbol }
                .map { (symbol, group) -> GroupStat.of(symbol, group) }
                .sortedByDescending { it.netPnl },
            levers = WhatIfSimulator.bestLevers(current),
            projection = FutureProjection.of(current),
            edge = EdgeCheck.of(current),
            plan = PlanAdherence.of(current, plan),
        )
    }

    /** Current window and the one before it. "All time" has nothing before it. */
    private fun split(
        trades: List<Trade>,
        period: TimePeriod,
        today: LocalDate,
    ): Pair<List<Trade>, List<Trade>?> {
        if (period == TimePeriod.ALL) return trades to null
        val zone = ZoneId.systemDefault()
        val start = today.minus(period.toDuration())
        val startMs = start.atStartOfDay(zone).toInstant().toEpochMilli()
        val previousMs = start.minus(period.toDuration()).atStartOfDay(zone).toInstant().toEpochMilli()
        return trades.filter { it.tradeDate >= startMs } to
            trades.filter { it.tradeDate in previousMs until startMs }
    }

    private companion object {
        const val MIN_PREVIOUS = 3
    }
}
