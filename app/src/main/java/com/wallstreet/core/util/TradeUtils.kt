package com.wallstreet.core.util

import com.wallstreet.domain.model.Trade
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.Instant
import java.time.LocalDate
import java.util.Locale

fun List<Trade>.calculateTotalPnL(): Double =
    sumOf { it.profitLoss ?: it.calculateProfitLoss() ?: 0.0 }

/** 0..100 over closed trades only: an open trade has no result yet, so it can't count either way. */
fun List<Trade>.calculateWinRate(): Double {
    val results = mapNotNull { it.profitLoss ?: it.calculateProfitLoss() }
    if (results.isEmpty()) return 0.0
    return results.count { it > 0.0 }.toDouble() / results.size * 100
}

fun Trade.toLocalDate(): LocalDate {
    return Instant.ofEpochMilli(this.tradeDate)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
}

fun Trade.toDayOfWeek(): DayOfWeek = toLocalDate().dayOfWeek

/** Formats a raw dollar amount: 1380 → "1380", 23992 → "23992" etc. */
fun formatAmount(value: Double): String {
    val absValue = kotlin.math.abs(value).toInt()
    return absValue.toString()
}

/** Signed money for results: "+₹1,500", "-$12.50". */
fun Double.formatPnl(symbol: String = "$"): String =
    (if (this >= 0) "+" else "-") + formatMoney(symbol)

/** Money without a sign, for sizes and limits: "₹1,500", "$12.50". */
fun Double.formatMoney(symbol: String = "$"): String {
    val abs = kotlin.math.abs(this)
    val rupees = symbol == "₹"
    val text = when {
        rupees && abs >= 10_000_000 -> decimals(abs / 10_000_000, 2) + "Cr"
        rupees && abs >= 1_000_000 -> decimals(abs / 100_000, 2) + "L"
        abs >= 1_000_000 -> decimals(abs / 1_000_000, 2) + "M"
        // Small results keep their cents: on a small account 0.45 is a real result, not zero.
        abs < 100 && Math.round(abs * 100) % 100 != 0L -> decimals(abs, 2)
        else -> groupDigits(decimals(abs, 0), indian = rupees)
    }
    return symbol + text
}

/** Short form for chart axes: "₹12K", "-$1.5K", "₹2.4L". */
fun Double.formatAxisMoney(symbol: String = "$"): String {
    val abs = kotlin.math.abs(this)
    fun short(value: Double) = decimals(value, 1).removeSuffix(".0")
    val text = when {
        symbol == "₹" && abs >= 10_000_000 -> short(abs / 10_000_000) + "Cr"
        symbol == "₹" && abs >= 100_000 -> short(abs / 100_000) + "L"
        abs >= 1_000_000 -> short(abs / 1_000_000) + "M"
        abs >= 1_000 -> short(abs / 1_000) + "K"
        abs >= 10 || abs == 0.0 -> decimals(abs, 0)
        else -> decimals(abs, 2).trimEnd('0').trimEnd('.')
    }
    return (if (this < 0) "-" else "") + symbol + text
}

private fun decimals(value: Double, places: Int): String = String.format(Locale.US, "%.${places}f", value)

/** 1234567 → "1,234,567", or "12,34,567" the Indian way. */
private fun groupDigits(digits: String, indian: Boolean): String {
    if (digits.length <= 3) return digits
    val head = digits.dropLast(3)
    val size = if (indian) 2 else 3
    return head.reversed().chunked(size).joinToString(",").reversed() + "," + digits.takeLast(3)
}
