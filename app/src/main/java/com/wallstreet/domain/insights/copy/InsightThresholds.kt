package com.wallstreet.domain.insights.copy

/**
 * Every tunable constant the engine uses. Kept in one object so it can later be backed by a
 * remote source without touching detector code.
 */
object InsightThresholds {

    // Minimum trade counts before a detector is allowed to fire.
    const val MIN_SAMPLE_MISTAKE = 3
    const val MIN_SAMPLE_STRATEGY = 8
    const val MIN_SAMPLE_DIRECTION = 5
    const val MIN_SAMPLE_DAY = 3
    const val MIN_PREV_WINDOW_TRADES = 3
    const val CONFIDENT_SAMPLE = 10

    // Trigger thresholds.
    const val WIN_RATE_GAP_PP = 10.0
    const val CLEAN_EDGE_GAP_PP = 15.0
    const val TREND_WEAK_WR = 45.0
    const val DO_NOT_ENTER_WR = 30.0
    const val PROFIT_FACTOR_FLOOR = 1.0
    const val MIN_SAMPLE_RR = 10          // closed trades before judging reward:risk size
    const val RR_WEAK_MAX = 1.5           // avgWin/avgLoss below this = "barely ahead"
    const val RR_STRONG = 2.0             // avgWin/avgLoss at or above this = ideal
    const val LOSS_STREAK = 3
    const val REDUCE_FRACTION = 0.34          // ≥ 1/3 fewer occurrences ⇒ "reducing"
    const val CONCENTRATION_PCT = 50.0
    const val OVERALL_RATE_MOVE_PP = 10.0
    const val SIZE_UP_RATIO = 1.3             // position after a loss vs the usual position
    const val EARLY_TRADES = 3                // trades of the day before "late" begins
    const val HOLD_LOSERS_RATIO = 1.5         // loser holding time vs winner holding time
    const val STOP_COVERAGE_FLOOR = 50.0      // % of trades with a stop logged
    const val FEE_SHARE_PCT = 20.0            // fees as % of gross profit
    const val STRATEGY_SCALE_PF = 1.5
    const val STRATEGY_STEADY_PF = 1.2
    const val STRATEGY_STEADY_DD_FRACTION = 0.4

    // Priority scoring.
    // Fallback only: normally derived from the trader's own results (BuildInsightContextUseCase).
    const val IMPACT_SCALE = 500.0            // currency units
    const val W_IMPACT = 0.50
    const val W_SEVERITY = 0.30
    const val W_CONFIDENCE = 0.20
    const val DELTA_BOOST = 0.10
    const val ROLE_BOOST = 0.05
}
