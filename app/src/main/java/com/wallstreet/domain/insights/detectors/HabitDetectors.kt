package com.wallstreet.domain.insights.detectors

import com.wallstreet.domain.analytics.BehaviourAnalysis
import com.wallstreet.domain.analytics.PerformanceMetrics
import com.wallstreet.domain.analytics.RMultipleAnalysis
import com.wallstreet.domain.analytics.TimingAnalysis
import com.wallstreet.domain.insights.InsightDetector
import com.wallstreet.domain.model.insights.Insight
import com.wallstreet.domain.model.insights.InsightCategory.DISCIPLINE
import com.wallstreet.domain.model.insights.InsightCategory.RISK
import com.wallstreet.domain.model.insights.InsightCategory.TIMING
import com.wallstreet.domain.model.insights.InsightContext
import com.wallstreet.domain.model.insights.InsightSeverity.CRITICAL
import com.wallstreet.domain.model.insights.InsightSeverity.INFO
import com.wallstreet.domain.model.insights.InsightSeverity.WARNING
import java.util.Locale
import kotlin.math.abs
import com.wallstreet.domain.insights.copy.InsightThresholds as T

private fun times(value: Double): String = "${String.format(Locale.US, "%.1f", value)}x"

/** Trades taken straight after a loss do clearly worse than the rest, and lose money. */
internal object AfterLossDetector : InsightDetector {
    override val id = "discipline.afterLoss"
    override val category = DISCIPLINE
    override fun detect(ctx: InsightContext): List<Insight> {
        val after = BehaviourAnalysis.of(ctx.current.trades).afterLoss ?: return emptyList()
        if (after.count < T.MIN_SAMPLE_DIRECTION || after.netPnl >= 0.0) return emptyList()
        if (ctx.current.overview.winRate - after.winRate < T.WIN_RATE_GAP_PP) return emptyList()
        return listOf(
            insight(
                id = id, category = DISCIPLINE, severity = WARNING, title = "Trading after a loss",
                templateKey = "discipline.afterLoss",
                args = mapOf(
                    "winRate" to percent(after.winRate),
                    "overall" to percent(ctx.current.overview.winRate),
                    "pnl" to money(after.netPnl, ctx.currencySymbol),
                    "count" to after.count.toString(),
                ),
                impact = after.netPnl, scale = ctx.impactScale, sample = after.count,
            )
        )
    }
}

/** Positions get bigger right after a loss. */
internal object SizeAfterLossDetector : InsightDetector {
    override val id = "discipline.sizeAfterLoss"
    override val category = DISCIPLINE
    override fun detect(ctx: InsightContext): List<Insight> {
        val behaviour = BehaviourAnalysis.of(ctx.current.trades)
        val ratio = behaviour.sizeAfterLossRatio ?: return emptyList()
        if (ratio < T.SIZE_UP_RATIO) return emptyList()
        val after = behaviour.afterLoss ?: return emptyList()
        return listOf(
            insight(
                id = id, category = DISCIPLINE, severity = if (after.netPnl < 0) CRITICAL else WARNING,
                title = "Bigger size after a loss", templateKey = "discipline.sizeAfterLoss",
                args = mapOf("ratio" to times(ratio)),
                impact = minOf(after.netPnl, 0.0), scale = ctx.impactScale, sample = after.count,
            )
        )
    }
}

/** The first few trades of the day make money and the later ones give it back. */
internal object OvertradingDetector : InsightDetector {
    override val id = "discipline.overtrading"
    override val category = DISCIPLINE
    override fun detect(ctx: InsightContext): List<Insight> {
        val order = BehaviourAnalysis.of(ctx.current.trades).byTradeOfDay
        if (order.size <= T.EARLY_TRADES) return emptyList()
        val early = order.take(T.EARLY_TRADES).sumOf { it.netPnl }
        val late = order.drop(T.EARLY_TRADES)
        val latePnl = late.sumOf { it.netPnl }
        val lateCount = late.sumOf { it.count }
        if (early <= 0.0 || latePnl >= 0.0 || lateCount < T.MIN_SAMPLE_DIRECTION) return emptyList()
        return listOf(
            insight(
                id = id, category = DISCIPLINE, severity = WARNING, title = "Overtrading",
                templateKey = "discipline.overtrading",
                args = mapOf(
                    "early" to money(early, ctx.currencySymbol),
                    "late" to money(latePnl, ctx.currencySymbol),
                    "n" to T.EARLY_TRADES.toString(),
                ),
                impact = latePnl, scale = ctx.impactScale, sample = lateCount,
            )
        )
    }
}

/** Trades that broke the trader's own plan do worse than the ones that kept it. */
internal object BrokenPlanDetector : InsightDetector {
    override val id = "discipline.brokePlan"
    override val category = DISCIPLINE
    override fun detect(ctx: InsightContext): List<Insight> {
        val behaviour = BehaviourAnalysis.of(ctx.current.trades)
        val broke = behaviour.brokePlan ?: return emptyList()
        val kept = behaviour.followedPlan ?: return emptyList()
        if (broke.count < T.MIN_SAMPLE_MISTAKE || kept.count < T.MIN_SAMPLE_MISTAKE) return emptyList()
        if (broke.netPnl >= 0.0 || broke.avgPnl >= kept.avgPnl) return emptyList()
        return listOf(
            insight(
                id = id, category = DISCIPLINE, severity = WARNING, title = "Breaking the plan",
                templateKey = "discipline.brokePlan",
                args = mapOf(
                    "broke" to money(broke.avgPnl, ctx.currencySymbol),
                    "kept" to money(kept.avgPnl, ctx.currencySymbol),
                ),
                impact = broke.netPnl, scale = ctx.impactScale, sample = broke.count,
            )
        )
    }
}

/** One state of mind that keeps costing money. */
internal object EmotionDetector : InsightDetector {
    override val id = "discipline.emotion"
    override val category = DISCIPLINE
    override fun detect(ctx: InsightContext): List<Insight> {
        val worst = BehaviourAnalysis.of(ctx.current.trades).byEmotion
            .filter { it.count >= T.MIN_SAMPLE_DIRECTION && it.netPnl < 0.0 }
            .minByOrNull { it.netPnl } ?: return emptyList()
        return listOf(
            insight(
                id = id, category = DISCIPLINE, severity = WARNING, title = worst.label,
                templateKey = "discipline.emotion",
                args = mapOf(
                    "emotion" to worst.label.lowercase(),
                    "count" to worst.count.toString(),
                    "pnl" to money(worst.netPnl, ctx.currencySymbol),
                ),
                impact = worst.netPnl, scale = ctx.impactScale, sample = worst.count,
            )
        )
    }
}

/** Losers are held much longer than winners. */
internal object HoldingLosersDetector : InsightDetector {
    override val id = "discipline.holdingLosers"
    override val category = DISCIPLINE
    override fun detect(ctx: InsightContext): List<Insight> {
        val timing = TimingAnalysis.of(ctx.current.trades)
        val held = timing.byHoldingTime.sumOf { it.count }
        val ratio = timing.loserHoldRatio ?: return emptyList()
        if (held < T.CONFIDENT_SAMPLE || ratio < T.HOLD_LOSERS_RATIO) return emptyList()
        return listOf(
            insight(
                id = id, category = DISCIPLINE, severity = WARNING, title = "Holding losers",
                templateKey = "discipline.holdingLosers",
                args = mapOf("ratio" to times(ratio)),
                impact = ctx.current.avgLoss, scale = ctx.impactScale, sample = held,
            )
        )
    }
}

/** Losses that ran past the stop the trader had planned. */
internal object StopOverrunDetector : InsightDetector {
    override val id = "risk.stopOverrun"
    override val category = RISK
    override fun detect(ctx: InsightContext): List<Insight> {
        val risk = RMultipleAnalysis.of(ctx.current.trades) ?: return emptyList()
        if (risk.overrunCount < 2) return emptyList()
        return listOf(
            insight(
                id = id, category = RISK, severity = CRITICAL, title = "Stops not respected",
                templateKey = "risk.stopOverrun",
                args = mapOf(
                    "count" to risk.overrunCount.toString(),
                    "cost" to money(-risk.overrunCost, ctx.currencySymbol),
                ),
                impact = risk.overrunCost, scale = ctx.impactScale, sample = risk.measuredTrades,
            )
        )
    }
}

/** Most trades have no stop on record, so risk can't be judged at all. */
internal object MissingStopDetector : InsightDetector {
    override val id = "risk.missingStop"
    override val category = RISK
    override fun detect(ctx: InsightContext): List<Insight> {
        val closed = ctx.current.closedCount
        if (closed < T.CONFIDENT_SAMPLE) return emptyList()
        val coverage = RMultipleAnalysis.of(ctx.current.trades)?.stopCoverage ?: 0.0
        if (coverage >= T.STOP_COVERAGE_FLOOR) return emptyList()
        return listOf(
            insight(
                id = id, category = RISK, severity = INFO, title = "Log your stop",
                templateKey = "risk.missingStop",
                args = mapOf("missing" to percent(100.0 - coverage)),
                impact = 0.0, scale = ctx.impactScale, sample = closed,
            )
        )
    }
}

/** Costs are eating a large share of what the trades make. */
internal object FeeDragDetector : InsightDetector {
    override val id = "risk.fees"
    override val category = RISK
    override fun detect(ctx: InsightContext): List<Insight> {
        val m = PerformanceMetrics.of(ctx.current.trades)
        if (m.closedCount < T.CONFIDENT_SAMPLE || m.grossProfit <= 0.0) return emptyList()
        val share = m.fees / m.grossProfit * 100.0
        if (share < T.FEE_SHARE_PCT) return emptyList()
        return listOf(
            insight(
                id = id, category = RISK, severity = WARNING, title = "Fees",
                templateKey = "risk.fees",
                args = mapOf("fees" to money(-m.fees, ctx.currencySymbol), "share" to percent(share)),
                impact = m.fees, scale = ctx.impactScale, sample = m.closedCount,
            )
        )
    }
}

/** One instrument that keeps losing. */
internal object SymbolLeakDetector : InsightDetector {
    override val id = "risk.symbolLeak"
    override val category = RISK
    override fun detect(ctx: InsightContext): List<Insight> {
        val worst = ctx.current.symbols
            .filter { it.tradeCount >= T.MIN_SAMPLE_DIRECTION && it.totalPnl <= -ctx.impactScale }
            .minByOrNull { it.totalPnl } ?: return emptyList()
        return listOf(
            insight(
                id = id, category = RISK, severity = WARNING, title = worst.symbol,
                templateKey = "risk.symbolLeak",
                args = mapOf(
                    "symbol" to worst.symbol,
                    "count" to worst.tradeCount.toString(),
                    "pnl" to money(worst.totalPnl, ctx.currencySymbol),
                    "winRate" to percent(worst.winRate),
                ),
                impact = worst.totalPnl, scale = ctx.impactScale, sample = worst.tradeCount,
            )
        )
    }
}

/** An hour of the day that keeps losing. */
internal object WorstHourDetector : InsightDetector {
    override val id = "timing.worstHour"
    override val category = TIMING
    override fun detect(ctx: InsightContext): List<Insight> {
        val worst = TimingAnalysis.of(ctx.current.trades).byHour
            .filter { it.count >= T.MIN_SAMPLE_DIRECTION && it.netPnl < 0.0 && abs(it.netPnl) >= ctx.impactScale }
            .minByOrNull { it.netPnl } ?: return emptyList()
        return listOf(
            insight(
                id = id, category = TIMING, severity = WARNING, title = worst.label,
                templateKey = "timing.worstHour",
                args = mapOf(
                    "hour" to worst.label,
                    "count" to worst.count.toString(),
                    "pnl" to money(worst.netPnl, ctx.currencySymbol),
                ),
                impact = worst.netPnl, scale = ctx.impactScale, sample = worst.count,
                deltaBoost = roleBoost(ctx.roles, "Scalping", "Intraday"),
            )
        )
    }
}
