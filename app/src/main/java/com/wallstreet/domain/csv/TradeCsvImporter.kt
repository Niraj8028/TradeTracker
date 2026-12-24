package com.wallstreet.domain.csv

import com.wallstreet.core.util.TradeCalculator
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeEmotion
import com.wallstreet.domain.model.TradeType
import com.wallstreet.domain.model.TrendDirection
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

enum class CsvKind(val label: String) {
    /** One row per finished trade: our own export, MT4/MT5 and Exness statements, most P&L reports. */
    TRADES("One row per trade"),
    /** One row per buy or sell, paired up here: Zerodha tradebook and similar. */
    ORDERS("Buys and sells, matched into trades"),
}

data class SkippedRow(val line: Int, val reason: String)

sealed interface CsvImportResult {
    data class Ready(
        val kind: CsvKind,
        val trades: List<Trade>,
        /** Already in the journal, so left out of [trades]. */
        val duplicates: Int,
        val skipped: List<SkippedRow>,
    ) : CsvImportResult

    data class Unreadable(val reason: String) : CsvImportResult
}

/**
 * Turns a broker's CSV into trades. Columns are found by name, in any order, so a new broker
 * usually works without a new version; when something essential is missing it says what.
 */
object TradeCsvImporter {

    fun import(
        text: String,
        userId: String,
        existing: List<Trade> = emptyList(),
        zone: ZoneId = ZoneId.systemDefault(),
        now: Long = System.currentTimeMillis(),
    ): CsvImportResult {
        val delimiter = CsvText.detectDelimiter(text)
        val rows = CsvText.parse(text, delimiter)
        if (rows.isEmpty()) return CsvImportResult.Unreadable("The file is empty.")

        // Statements often start with a title and account details; the header is the first row
        // that names a symbol and a quantity.
        val headerIndex = rows.take(MAX_PREAMBLE).indexOfFirst { row ->
            val c = Columns(row)
            c.has(Field.SYMBOL) && c.has(Field.QUANTITY)
        }
        if (headerIndex < 0) {
            return CsvImportResult.Unreadable(
                "Couldn't find the column names. The file needs at least a symbol, a quantity, a side (buy or sell) and prices."
            )
        }
        val columns = Columns(rows[headerIndex])
        // Files split by semicolons usually come from places that write 1.234,50.
        val decimalComma = delimiter == ';' && rows.drop(headerIndex + 1).any { r -> r.any { DECIMAL_COMMA.matches(it) } }
        val body = rows.drop(headerIndex + 1)
            .mapIndexed { i, cells -> Row(headerIndex + i + 2, cells, columns, decimalComma) }
        val dates = DateReader(body, zone)

        val kind = when {
            columns.isBuySellReport -> CsvKind.TRADES
            columns.has(Field.ENTRY_PRICE) && columns.has(Field.EXIT_PRICE) -> CsvKind.TRADES
            columns.has(Field.PRICE) && columns.has(Field.SIDE) -> CsvKind.ORDERS
            columns.has(Field.ENTRY_PRICE) -> CsvKind.TRADES
            else -> return CsvImportResult.Unreadable("Couldn't find any price columns in this file.")
        }
        if (!columns.has(Field.SIDE) && !columns.isBuySellReport) {
            return CsvImportResult.Unreadable("Couldn't find which trades are buys and which are sells.")
        }
        if (dates.isMissing) return CsvImportResult.Unreadable("Couldn't find a date column in this file.")

        val skipped = ArrayList<SkippedRow>()
        val parsed = when (kind) {
            CsvKind.TRADES -> readTrades(body, columns, dates, userId, now, skipped)
            CsvKind.ORDERS -> matchOrders(body, dates, userId, now, skipped)
        }

        val knownIds = existing.mapTo(HashSet()) { it.id }
        // A trade typed in by hand often has no clock time, so then the day has to be enough.
        val (timed, untimed) = existing.partition { it.entryTime != null }
        val timedKeys = timed.mapTo(HashSet()) { fingerprint(it, zone) to it.entryTime!! / MINUTE }
        val dayKeys = timed.mapTo(HashSet()) { fingerprint(it, zone) }
        val untimedKeys = untimed.mapTo(HashSet()) { fingerprint(it, zone) }
        fun known(trade: Trade): Boolean {
            val key = fingerprint(trade, zone)
            val time = trade.entryTime ?: return key in untimedKeys || key in dayKeys
            return key in untimedKeys || (key to time / MINUTE) in timedKeys
        }
        val fresh = parsed.distinctBy { it.id }.filter { it.id !in knownIds && !known(it) }
        return CsvImportResult.Ready(kind, fresh, duplicates = parsed.size - fresh.size, skipped = skipped)
    }

    // ── One row per trade ───────────────────────────────────────────────────────────────────

    private fun readTrades(
        body: List<Row>,
        columns: Columns,
        dates: DateReader,
        userId: String,
        now: Long,
        skipped: MutableList<SkippedRow>,
    ): List<Trade> = body.mapNotNull { row ->
        fun skip(reason: String): Trade? {
            skipped += SkippedRow(row.line, reason)
            return null
        }

        val symbol = row.text(Field.SYMBOL).uppercase()
        // Balance lines, deposits and totals carry no symbol: not an error, just not a trade.
        if (symbol.isEmpty()) return@mapNotNull null
        val quantity = row.number(Field.QUANTITY)?.let { abs(it) }?.takeIf { it > 0 }
            ?: return@mapNotNull skip("No quantity")

        val type: TradeType
        val entry: Double
        val exit: Double?
        val opened: Moment
        val closed: Moment?
        if (columns.isBuySellReport) {
            // "Buy price, sell price" reports don't name a direction: whichever came first opened it.
            val bought = dates.read(row, Field.BUY_DATE) ?: dates.entry(row)
            val sold = dates.read(row, Field.SELL_DATE) ?: bought
            if (bought == null || sold == null) return@mapNotNull skip("Date not understood")
            val buy = row.number(Field.BUY_PRICE)?.takeIf { it > 0 } ?: return@mapNotNull skip("No buy price")
            val sell = row.number(Field.SELL_PRICE)?.takeIf { it > 0 } ?: return@mapNotNull skip("No sell price")
            val long = bought.millis <= sold.millis
            type = side(row.text(Field.SIDE)) ?: if (long) TradeType.LONG else TradeType.SHORT
            entry = if (type == TradeType.LONG) buy else sell
            exit = if (type == TradeType.LONG) sell else buy
            opened = if (long) bought else sold
            closed = if (long) sold else bought
        } else {
            type = side(row.text(Field.SIDE)) ?: return@mapNotNull skip("Side is neither buy nor sell")
            entry = row.number(Field.ENTRY_PRICE)?.takeIf { it > 0 } ?: return@mapNotNull skip("No entry price")
            exit = row.number(Field.EXIT_PRICE)?.takeIf { it > 0 }
            opened = dates.entry(row) ?: return@mapNotNull skip("Date not understood")
            closed = dates.exit(row)
        }
        val fees = row.costs()

        val gross = row.number(Field.GROSS_PNL)
        val net = row.number(Field.NET_PNL) ?: gross?.let { it - fees }
        val multiplier = row.number(Field.MULTIPLIER)?.takeIf { it > 0 }
            ?: exit?.let { inferMultiplier(type, entry, it, quantity, net?.plus(fees)) }
            ?: 1.0

        val stop = row.number(Field.STOP)?.takeIf { it > 0 }
        val target = row.number(Field.TARGET)?.takeIf { it > 0 }
        val notes = CsvText.unguard(row.text(Field.NOTES))
        val key = listOf(symbol, type, quantity, entry, exit, opened.millis, closed?.millis, row.text(Field.TICKET))

        Trade(
            // Our own export carries the original id, so importing it back restores, not doubles.
            id = row.text(Field.ID).ifEmpty { stableId(userId, key) },
            symbol = symbol,
            entryPrice = entry,
            exitPrice = exit,
            quantity = quantity,
            tradeType = type,
            tradeDate = opened.millis,
            // The broker's own figure wins: it knows the conversion rates that prices don't show.
            profitLoss = exit?.let {
                net ?: TradeCalculator.netPnl(type, entry, it, quantity, multiplier, fees)
            },
            profitLossPercentage = exit?.let { TradeCalculator.returnPercent(type, entry, it) },
            strategy = CsvText.unguard(row.text(Field.STRATEGY)),
            notes = notes,
            comments = notes,
            userId = userId,
            mistakes = row.text(Field.MISTAKES).split(';', '|').map { it.trim() }.filter { it.isNotEmpty() },
            createAt = now,
            trendDirection = TrendDirection.entries.firstOrNull { it.name.equals(row.text(Field.TREND), true) },
            stopLoss = stop,
            target = target,
            fees = fees,
            multiplier = multiplier,
            entryTime = opened.millis.takeIf { opened.hasTime },
            exitTime = closed?.takeIf { it.hasTime && exit != null }?.millis,
            emotion = TradeEmotion.entries.firstOrNull { it.label.equals(row.text(Field.EMOTION), true) },
            followedPlan = when (row.text(Field.FOLLOWED_PLAN).lowercase()) {
                "yes", "true", "1" -> true
                "no", "false", "0" -> false
                else -> null
            },
            rating = row.number(Field.RATING)?.toInt()?.takeIf { it in 1..5 },
        )
    }

    /**
     * Works the contract size back from the broker's profit: gold at 0.05 lots making $62.50 on a
     * 12.5 move must be 100 oz a lot. When the result isn't a size anyone uses, the profit was
     * converted between currencies, and the raw figure keeps later edits and risk sums correct.
     */
    internal fun inferMultiplier(type: TradeType, entry: Double, exit: Double, quantity: Double, gross: Double?): Double? {
        val plain = TradeCalculator.grossPnl(type, entry, exit, quantity)
        if (gross == null || abs(plain) < 1e-9 || gross / plain <= 0) return null
        val raw = gross / plain
        // Profits are rounded to a cent, which matters when the profit itself is a few cents.
        val tolerance = maxOf(0.02, 0.006 / abs(gross))
        return COMMON_MULTIPLIERS.minByOrNull { abs(raw / it - 1) }?.takeIf { abs(raw / it - 1) <= tolerance } ?: raw
    }

    // ── One row per order ───────────────────────────────────────────────────────────────────

    private class Fill(val type: TradeType, val price: Double, var left: Double, val at: Moment, val fees: Double, val full: Double)

    /**
     * First in, first out, per symbol: a sell closes the oldest open buy, and a sell with nothing
     * to close opens a short. Several fills closing one entry become one trade each, so results
     * always add up to the broker's total.
     */
    private fun matchOrders(
        body: List<Row>,
        dates: DateReader,
        userId: String,
        now: Long,
        skipped: MutableList<SkippedRow>,
    ): List<Trade> {
        class Order(val symbol: String, val fill: Fill)

        val orders = body.mapNotNull { row ->
            val symbol = row.text(Field.SYMBOL).uppercase()
            if (symbol.isEmpty()) return@mapNotNull null
            val type = side(row.text(Field.SIDE))
            val quantity = row.number(Field.QUANTITY)?.let { abs(it) }
            val price = row.number(Field.PRICE)
            val at = dates.entry(row)
            val problem = when {
                type == null -> "Side is neither buy nor sell"
                quantity == null || quantity <= 0 -> "No quantity"
                price == null || price <= 0 -> "No price"
                at == null -> "Date not understood"
                else -> null
            }
            if (problem != null) {
                skipped += SkippedRow(row.line, problem)
                return@mapNotNull null
            }
            Order(symbol, Fill(type!!, price!!, quantity!!, at!!, row.costs(), quantity))
        }

        val trades = ArrayList<Trade>()
        orders.groupBy { it.symbol }.forEach { (symbol, list) ->
            val open = ArrayDeque<Fill>()
            // sortedBy is stable, so orders in the same second keep the order of the file.
            list.map { it.fill }.sortedBy { it.at.millis }.forEach { order ->
                while (order.left > EPSILON && open.isNotEmpty() && open.first().type != order.type) {
                    val entry = open.first()
                    val matched = minOf(entry.left, order.left)
                    trades += closedTrade(symbol, entry, order, matched, userId, now, trades.size)
                    entry.left -= matched
                    order.left -= matched
                    if (entry.left <= EPSILON) open.removeFirst()
                }
                if (order.left > EPSILON) open.addLast(order)
            }
            open.forEach { trades += openTrade(symbol, it, userId, now, trades.size) }
        }
        return mergeSameOrders(trades).sortedBy { it.tradeDate }
    }

    private fun closedTrade(symbol: String, entry: Fill, exit: Fill, quantity: Double, userId: String, now: Long, index: Int): Trade {
        // Each fill's costs are shared out by how much of it this trade used.
        val fees = entry.fees * quantity / entry.full + exit.fees * quantity / exit.full
        return Trade(
            id = "$index",
            symbol = symbol,
            entryPrice = entry.price,
            exitPrice = exit.price,
            quantity = quantity,
            tradeType = entry.type,
            tradeDate = entry.at.millis,
            profitLoss = TradeCalculator.netPnl(entry.type, entry.price, exit.price, quantity, 1.0, fees),
            profitLossPercentage = TradeCalculator.returnPercent(entry.type, entry.price, exit.price),
            userId = userId,
            createAt = now,
            fees = fees,
            entryTime = entry.at.millis.takeIf { entry.at.hasTime },
            exitTime = exit.at.millis.takeIf { exit.at.hasTime },
        )
    }

    private fun openTrade(symbol: String, entry: Fill, userId: String, now: Long, index: Int) = Trade(
        id = "$index",
        symbol = symbol,
        entryPrice = entry.price,
        quantity = entry.left,
        tradeType = entry.type,
        tradeDate = entry.at.millis,
        userId = userId,
        createAt = now,
        fees = entry.fees * entry.left / entry.full,
        entryTime = entry.at.millis.takeIf { entry.at.hasTime },
    )

    /**
     * Brokers split one order into many fills. Pieces opened in the same minute and closed in the
     * same minute are one decision by the trader, so they become one trade at average prices.
     */
    private fun mergeSameOrders(trades: List<Trade>): List<Trade> = trades
        .groupBy { t -> listOf(t.symbol, t.tradeType, t.tradeDate / MINUTE, t.exitTime?.div(MINUTE), t.exitPrice == null) }
        .values.map { pieces ->
            val quantity = pieces.sumOf { it.quantity }
            val entry = pieces.sumOf { it.entryPrice * it.quantity } / quantity
            val exit = pieces.first().exitPrice?.let { pieces.sumOf { p -> (p.exitPrice ?: 0.0) * p.quantity } / quantity }
            val first = pieces.first()
            first.copy(
                id = stableId(first.userId, listOf(first.symbol, first.tradeType, quantity, first.tradeDate, first.exitTime, round(entry), exit?.let(::round))),
                quantity = quantity,
                entryPrice = entry,
                exitPrice = exit,
                fees = pieces.sumOf { it.fees },
                profitLoss = exit?.let { pieces.sumOf { p -> p.profitLoss ?: 0.0 } },
                profitLossPercentage = exit?.let { TradeCalculator.returnPercent(first.tradeType, entry, it) },
            )
        }

    // ── Shared helpers ──────────────────────────────────────────────────────────────────────

    private fun side(text: String): TradeType? {
        val t = text.lowercase()
        return when {
            t.isEmpty() -> null
            t.startsWith("buy") || t.startsWith("long") || t == "b" -> TradeType.LONG
            t.startsWith("sell") || t.startsWith("short") || t == "s" -> TradeType.SHORT
            else -> null
        }
    }

    /** The same row always gets the same id, so importing a file twice can't double the journal. */
    private fun stableId(userId: String, parts: List<Any?>): String =
        UUID.nameUUIDFromBytes((listOf(userId) + parts).joinToString("|").toByteArray()).toString()

    /** Same day, symbol, side, size and prices: the same trade, however it got here. */
    private fun fingerprint(t: Trade, zone: ZoneId): List<Any?> = listOf(
        t.symbol.uppercase(), t.tradeType,
        Instant.ofEpochMilli(t.tradeDate).atZone(zone).toLocalDate(),
        round(t.quantity), round(t.entryPrice), t.exitPrice?.let(::round),
    )

    private fun round(value: Double): Long = Math.round(value * 10_000)

    private const val EPSILON = 1e-9
    private const val MINUTE = 60_000L
    private const val MAX_PREAMBLE = 40
    private val DECIMAL_COMMA = Regex("-?\\d{1,3}(\\.?\\d{3})*,\\d+")
    private val COMMON_MULTIPLIERS =
        listOf(1.0, 10.0, 100.0, 1_000.0, 5_000.0, 10_000.0, 100_000.0, 15.0, 20.0, 25.0, 30.0, 35.0, 50.0, 65.0, 75.0)
}

// ── Columns ─────────────────────────────────────────────────────────────────────────────────

internal enum class Field(vararg val names: String) {
    ID("id"),
    TICKET("ticket", "positionid", "position", "orderid", "tradeid", "deal", "order"),
    SYMBOL("symbol", "instrument", "tradingsymbol", "scrip", "scripname", "stocksymbol", "stockname", "ticker", "pair", "market"),
    SIDE("side", "type", "tradetype", "buysell", "transactiontype", "direction", "action", "buyorsell"),
    QUANTITY("quantity", "qty", "lots", "volume", "size", "units", "shares", "filledqty", "tradedqty", "tradedquantity"),
    MULTIPLIER("contractsize", "multiplier"),
    PRICE("price", "averageprice", "avgprice", "tradeprice", "fillprice", "rate"),
    ENTRY_PRICE("entryprice", "openprice", "openingprice", "entry", "avgentryprice", "averageentryprice", "priceopen"),
    EXIT_PRICE("exitprice", "closeprice", "closingprice", "exit", "avgexitprice", "averageexitprice", "priceclose"),
    BUY_PRICE("buyprice", "buyavg", "buyaverage", "avgbuyprice", "averagebuyprice", "buyavgprice", "buyrate"),
    SELL_PRICE("sellprice", "sellavg", "sellaverage", "avgsellprice", "averagesellprice", "sellavgprice", "sellrate"),
    STOP("stoploss", "sl", "stop"),
    TARGET("target", "takeprofit", "tp"),
    FEES("fees", "fee", "charges", "brokerage", "totalcharges", "cost"),
    COMMISSION("commission", "commissions"),
    SWAP("swap", "rollover", "overnight"),
    NET_PNL("netpnl", "netpl", "netprofit", "netprofitloss", "netrealisedpnl"),
    GROSS_PNL("profit", "pnl", "pl", "profitloss", "realizedpnl", "realisedpnl", "realizedpl", "realisedpl", "grosspnl", "grosspl"),
    DATE("date", "tradedate", "orderdate", "day"),
    ENTRY_TIME("entrytime", "opentime", "openingtime", "openingtimeutc", "opentimeutc", "opendate", "entrydate", "timeopen", "openedat"),
    EXIT_TIME("exittime", "closetime", "closingtime", "closingtimeutc", "closetimeutc", "closedate", "exitdate", "timeclose", "closedat"),
    BUY_DATE("buydate", "buytime", "purchasedate"),
    SELL_DATE("selldate", "selltime"),
    ORDER_TIME("orderexecutiontime", "executiontime", "tradetime", "time", "datetime", "filltime", "filledat"),
    STRATEGY("strategy", "setup"),
    TREND("markettrend", "trend"),
    EMOTION("feeling", "emotion"),
    FOLLOWED_PLAN("followedplan"),
    RATING("setuprating", "rating"),
    MISTAKES("mistakes", "mistake"),
    NOTES("notes", "comment", "comments", "remarks"),
}

internal class Columns(header: List<String>) {
    /** "Opening Time (UTC)" and "opening_time_utc" both become "openingtimeutc". */
    private val names = header.map { h -> h.lowercase().filter { it.isLetterOrDigit() } }

    private val index: Map<Field, Int> = buildMap {
        Field.entries.forEach { field ->
            val at = field.names.firstNotNullOfOrNull { name -> names.indexOf(name).takeIf { it >= 0 } }
                // "Profit USD", "commission_usd": the same column with the account currency added.
                ?: field.names.firstNotNullOfOrNull { name ->
                    names.indexOfFirst { it.startsWith(name) && it.removePrefix(name) in CURRENCIES }.takeIf { it >= 0 }
                }
            if (at != null) put(field, at)
        }
        // MetaTrader 5 reports have two "Time" and two "Price" columns: opening, then closing.
        pair("price")?.let { (open, close) ->
            putIfAbsent(Field.ENTRY_PRICE, open); putIfAbsent(Field.EXIT_PRICE, close)
        }
        pair("time")?.let { (open, close) ->
            putIfAbsent(Field.ENTRY_TIME, open); putIfAbsent(Field.EXIT_TIME, close)
        }
    }

    private fun pair(name: String): Pair<Int, Int>? =
        names.indices.filter { names[it] == name }.takeIf { it.size == 2 }?.let { it[0] to it[1] }

    /** Profit reports that list a buy price and a sell price instead of a direction. */
    val isBuySellReport: Boolean
        get() = has(Field.BUY_PRICE) && has(Field.SELL_PRICE) && !has(Field.ENTRY_PRICE)

    fun has(field: Field) = field in index
    fun of(field: Field): Int? = index[field]
    fun isUtc(field: Field) = index[field]?.let { names[it].endsWith("utc") || names[it].endsWith("gmt") } == true

    private companion object {
        val CURRENCIES = setOf("usd", "inr", "eur", "gbp", "jpy", "aud", "cad", "usc", "rs")
    }
}

internal class Row(
    val line: Int,
    private val cells: List<String>,
    private val columns: Columns,
    private val decimalComma: Boolean = false,
) {
    fun text(field: Field): String = columns.of(field)?.let { cells.getOrNull(it) }.orEmpty().trim()

    /** "1,234.50", "₹1,234.50", "(35.20)" and "-35.20 USD" are all numbers. */
    fun number(field: Field): Double? {
        val raw = text(field)
        if (raw.isEmpty()) return null
        val negative = raw.startsWith("(") && raw.endsWith(")")
        val pointed = if (decimalComma) raw.replace(".", "").replace(',', '.') else raw.replace(",", "")
        // Drops currency symbols and spaces. "Rs." would leave a stray leading point, hence the trim.
        val digits = pointed.replace('\u2212', '-').filter { it.isDigit() || it == '.' || it == '-' }
            .let { if (it.count { c -> c == '.' } > 1) it.replaceFirst(".", "") else it }
        val value = digits.toDoubleOrNull() ?: return null
        return if (negative) -value else value
    }

    /** Fees and commission are costs whatever their sign; a swap can really be a credit. */
    fun costs(): Double =
        abs(number(Field.FEES) ?: 0.0) + abs(number(Field.COMMISSION) ?: 0.0) - (number(Field.SWAP) ?: 0.0)

    fun utc(field: Field) = columns.isUtc(field)
}

internal class Moment(val millis: Long, val hasTime: Boolean)

/**
 * Reads whatever date style the file uses. 03/04/2026 is ambiguous, so the whole column decides:
 * one date with a day above 12 settles it, and with no such date day-first wins, as in India,
 * Europe and Australia.
 */
internal class DateReader(rows: List<Row>, private val zone: ZoneId) {

    private val entryField = pick(rows, Field.ENTRY_TIME, Field.BUY_DATE, Field.ORDER_TIME, Field.DATE)
    private val exitField = pick(rows, Field.EXIT_TIME)
    val isMissing: Boolean get() = entryField == null

    private val monthFirst: Boolean = run {
        val parts = rows.flatMap { row -> DATE_FIELDS.map { row.text(it) } }
            .mapNotNull { SLASHED.find(it) }
            .map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        parts.any { it.second > 12 } && parts.none { it.first > 12 }
    }

    fun entry(row: Row): Moment? {
        val field = entryField ?: return null
        val text = row.text(field)
        read(text, row.utc(field))?.let { return it }
        // Some files put the date and the clock time in separate columns: join them.
        val day = read(row.text(Field.DATE), utc = false) ?: return null
        val clock = clock(text) ?: return day
        val date = Instant.ofEpochMilli(day.millis).atZone(zone).toLocalDate()
        return Moment(date.atTime(clock).atZone(zone).toInstant().toEpochMilli(), hasTime = true)
    }

    fun exit(row: Row): Moment? = exitField?.let { read(row, it) }

    fun read(row: Row, field: Field): Moment? = read(row.text(field), row.utc(field))

    private fun pick(rows: List<Row>, vararg fields: Field): Field? =
        fields.firstOrNull { f -> rows.any { it.text(f).isNotEmpty() } }

    private fun read(text: String, utc: Boolean): Moment? {
        if (text.isEmpty()) return null
        // An explicit offset or Z beats everything else.
        runCatching { return Moment(DateTimeFormatter.ISO_OFFSET_DATE_TIME.parse(text, Instant::from).toEpochMilli(), true) }

        val source: ZoneId = if (utc) ZoneOffset.UTC else zone
        val tidy = text.replace('T', ' ').replace(Regex("\\s+"), " ").replace(Regex("(?i)\\s*(utc|gmt|ist)$"), "").trim()
        // "12 Mar 2026 09:15" has spaces inside the date, so split where the clock starts.
        val split = CLOCK_START.find(tidy)?.range?.first ?: tidy.length
        val date = date(tidy.substring(0, split).trim().trimEnd(',')) ?: return null
        val time = clock(tidy.substring(split).trim())
        val local: LocalDateTime = if (time != null) date.atTime(time) else date.atTime(MIDDAY)
        // A bare date is a calendar day wherever you are; only a clock time needs converting.
        return Moment(local.atZone(if (time != null) source else zone).toInstant().toEpochMilli(), time != null)
    }

    private fun date(text: String): LocalDate? {
        SLASHED.matchEntire(text)?.let { m ->
            val (a, b, y) = m.destructured
            val year = if (y.length == 2) 2000 + y.toInt() else y.toInt()
            val (day, month) = if (monthFirst) b.toInt() to a.toInt() else a.toInt() to b.toInt()
            return runCatching { LocalDate.of(year, month, day) }.getOrNull()
        }
        return DATES.firstNotNullOfOrNull { f ->
            try { LocalDate.parse(text, f) } catch (_: DateTimeParseException) { null }
        }
    }

    private fun clock(text: String): LocalTime? {
        val m = CLOCK.matchEntire(text.trim()) ?: return null
        var hour = m.groupValues[1].toInt()
        when (m.groupValues[4].lowercase()) {
            "pm" -> if (hour < 12) hour += 12
            "am" -> if (hour == 12) hour = 0
        }
        return runCatching {
            LocalTime.of(hour, m.groupValues[2].toInt(), m.groupValues[3].ifEmpty { "0" }.toInt())
        }.getOrNull()
    }

    private companion object {
        val DATE_FIELDS =
            listOf(Field.ENTRY_TIME, Field.ORDER_TIME, Field.DATE, Field.EXIT_TIME, Field.BUY_DATE, Field.SELL_DATE)
        val MIDDAY: LocalTime = LocalTime.NOON
        val SLASHED = Regex("(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4}|\\d{2})")
        val CLOCK = Regex("(\\d{1,2}):(\\d{2})(?::(\\d{2})(?:\\.\\d+)?)?\\s*([AaPp][Mm])?")
        val CLOCK_START = Regex("\\d{1,2}:\\d{2}")
        val DATES: List<DateTimeFormatter> = listOf("yyyy-M-d", "yyyy/M/d", "yyyy.M.d", "yyyyMMdd", "d MMM yyyy", "d-MMM-yyyy", "MMM d, yyyy", "MMM d yyyy", "d-MMM-yy")
            .map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH) }
    }
}
