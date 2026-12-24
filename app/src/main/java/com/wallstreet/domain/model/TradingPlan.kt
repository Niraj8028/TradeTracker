package com.wallstreet.domain.model

/** The trader's own limits. Every field is optional; an unset limit is never checked. */
data class TradingPlan(
    val accountSize: Double? = null,
    /** Most of the account to lose on one trade, in percent. */
    val riskPerTradePercent: Double? = null,
    /** Largest loss for one day, as a positive amount of money. */
    val maxDailyLoss: Double? = null,
    val maxTradesPerDay: Int? = null,
) {
    val isEmpty: Boolean
        get() = accountSize == null && riskPerTradePercent == null &&
            maxDailyLoss == null && maxTradesPerDay == null

    /** Money allowed at risk on one trade, when both the account size and the percent are set. */
    val riskPerTrade: Double?
        get() {
            val size = accountSize ?: return null
            val percent = riskPerTradePercent ?: return null
            return size * percent / 100.0
        }
}
