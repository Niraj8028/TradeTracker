package com.wallstreet.domain.insights

import com.wallstreet.domain.insights.copy.InsightThresholds
import com.wallstreet.domain.model.Trade
import kotlin.math.abs

private const val MIN_SCALE_SAMPLE = 5
private const val TYPICAL_TRADES_PER_SCALE = 3.0

/**
 * What counts as "a lot of money" for this trader: three times their typical (median) result.
 * A fixed amount would be trivial in rupees and out of reach on a small dollar account.
 */
fun typicalImpactScale(trades: List<Trade>): Double {
    val sizes = trades.mapNotNull { it.profitLoss }.map { abs(it) }.filter { it > 0.0 }.sorted()
    if (sizes.size < MIN_SCALE_SAMPLE) return InsightThresholds.IMPACT_SCALE
    return sizes[sizes.size / 2] * TYPICAL_TRADES_PER_SCALE
}
