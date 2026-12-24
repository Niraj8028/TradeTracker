package com.wallstreet.domain.csv

import com.wallstreet.core.util.rMultiple
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeType
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Writes the whole journal to CSV. [TradeCsvImporter] reads this format back without losses. */
object TradeCsvExporter {

    val HEADER = listOf(
        "Id", "Date", "Symbol", "Side", "Quantity", "Contract Size", "Entry Price", "Exit Price",
        "Stop Loss", "Target", "Fees", "Net P&L", "R Multiple", "Entry Time", "Exit Time", "Strategy",
        "Market Trend", "Feeling", "Followed Plan", "Setup Rating", "Mistakes", "Notes",
    )

    private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val MOMENT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun export(trades: List<Trade>, zone: ZoneId = ZoneId.systemDefault()): String {
        fun at(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone)
        val rows = trades.sortedWith(compareBy({ it.tradeDate }, { it.id })).map { t ->
            listOf(
                t.id,
                at(t.tradeDate).format(DATE),
                t.symbol,
                if (t.tradeType == TradeType.LONG) "Long" else "Short",
                number(t.quantity),
                number(t.multiplier),
                number(t.entryPrice),
                t.exitPrice?.let(::number).orEmpty(),
                t.stopLoss?.let(::number).orEmpty(),
                t.target?.let(::number).orEmpty(),
                number(t.fees),
                t.profitLoss?.let(::number).orEmpty(),
                t.rMultiple?.let { number(Math.round(it * 100) / 100.0) }.orEmpty(),
                t.entryTime?.let { at(it).format(MOMENT) }.orEmpty(),
                t.exitTime?.let { at(it).format(MOMENT) }.orEmpty(),
                t.strategy,
                t.trendDirection?.name.orEmpty(),
                t.emotion?.label.orEmpty(),
                t.followedPlan?.let { if (it) "Yes" else "No" }.orEmpty(),
                t.rating?.toString().orEmpty(),
                t.mistakes.joinToString("; "),
                t.comments ?: t.notes,
            )
        }
        return CsvText.write(listOf(HEADER) + rows)
    }

    private fun number(value: Double): String =
        BigDecimal.valueOf(value).setScale(8, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
}
