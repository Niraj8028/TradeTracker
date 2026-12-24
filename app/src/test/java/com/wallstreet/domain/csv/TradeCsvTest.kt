package com.wallstreet.domain.csv

import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeEmotion
import com.wallstreet.domain.model.TradeType
import com.wallstreet.domain.model.TrendDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class TradeCsvTest {

    private val ist = ZoneId.of("Asia/Kolkata")

    private fun import(text: String, existing: List<Trade> = emptyList(), zone: ZoneId = ist) =
        TradeCsvImporter.import(text, "u1", existing, zone, now = 1L)

    private fun ready(text: String, existing: List<Trade> = emptyList(), zone: ZoneId = ist) =
        import(text, existing, zone) as CsvImportResult.Ready

    private fun ms(text: String, zone: ZoneId = ist) =
        LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    // ── CSV text ────────────────────────────────────────────────────────────

    @Test
    fun `quotes, commas and line breaks inside a field survive`() {
        val rows = listOf(listOf("a", "x, \"y\"\nz", ""), listOf("1", "2", "3"))
        assertEquals(rows, CsvText.parse(CsvText.write(rows)))
    }

    @Test
    fun `bom, blank lines, semicolons and tabs`() {
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2")), CsvText.parse("\uFEFFa;b\r\n\r\n1;2\r\n"))
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2")), CsvText.parse("a\tb\n1\t2"))
    }

    @Test
    fun `notes can't turn into spreadsheet formulas`() {
        val csv = CsvText.write(listOf(listOf("=HYPERLINK(1)", "-5.2", "@x")))
        assertTrue(csv, csv.startsWith("'=HYPERLINK(1),-5.2,'@x"))
        assertEquals("=HYPERLINK(1)", CsvText.unguard("'=HYPERLINK(1)"))
        assertEquals("'tis fine", CsvText.unguard("'tis fine"))
    }

    // ── Our own export ──────────────────────────────────────────────────────

    @Test
    fun `an exported journal imports back unchanged`() {
        val trades = listOf(
            Trade(
                id = "t1", symbol = "XAUUSD", entryPrice = 2400.125, exitPrice = 2412.5, quantity = 0.05,
                tradeType = TradeType.LONG, tradeDate = ms("2026-03-02T10:15:30"), profitLoss = 61.525,
                strategy = "Breakout, retest", notes = "=not a formula\nsecond \"line\"",
                comments = "=not a formula\nsecond \"line\"", userId = "u1", mistakes = listOf("FOMO", "Small SL"),
                trendDirection = TrendDirection.UP, stopLoss = 2395.0, target = 2420.0, fees = 0.35, multiplier = 100.0,
                entryTime = ms("2026-03-02T10:15:30"), exitTime = ms("2026-03-02T11:00:00"),
                emotion = TradeEmotion.CALM, followedPlan = true, rating = 4,
            ),
            Trade(
                id = "t2", symbol = "NIFTY", entryPrice = 22500.0, quantity = 75.0, tradeType = TradeType.SHORT,
                tradeDate = ms("2026-03-03T12:00:00"), userId = "u1", comments = "",
            ),
        )
        val back = ready(TradeCsvExporter.export(trades, ist)).trades.map { it.copy(createAt = null) }
        val expected = trades.map { t ->
            t.copy(profitLossPercentage = t.exitPrice?.let { (it - t.entryPrice) / t.entryPrice * 100 })
        }
        assertEquals(expected, back)
        assertEquals("a second import adds nothing", 0, ready(TradeCsvExporter.export(trades, ist), trades).trades.size)
        assertEquals(2, ready(TradeCsvExporter.export(trades, ist), trades).duplicates)
    }

    // ── Brokers ─────────────────────────────────────────────────────────────

    @Test
    fun `exness statement, in UTC with commission and swap`() {
        val csv = """
            ticket,opening_time_utc,closing_time_utc,type,lots,original_position_size,symbol,opening_price,closing_price,stop_loss,take_profit,commission_usd,swap_usd,profit_usd
            101,2026-03-02T04:45:30.123,2026-03-02T05:30:00.000,buy,0.05,0.05,XAUUSDm,2400.00,2412.50,2395.00,2420.00,-0.35,-0.10,62.50
            102,2026-03-02T06:00:00,2026-03-02T06:10:00,sell,0.10,0.10,USDJPYm,146.000,146.200,0,0,0.00,0.00,-13.68
        """.trimIndent()
        val (gold, yen) = ready(csv).trades
        assertEquals("XAUUSDM", gold.symbol)
        assertEquals(ms("2026-03-02T10:15:30"), gold.entryTime!! / 1000 * 1000)
        assertEquals(100.0, gold.multiplier, 1e-9)
        assertEquals(0.45, gold.fees, 1e-9)
        assertEquals(62.05, gold.profitLoss!!, 1e-9)
        assertEquals(2395.0, gold.stopLoss!!, 1e-9)

        assertEquals(TradeType.SHORT, yen.tradeType)
        assertNull("zero means no stop", yen.stopLoss)
        assertEquals(-13.68, yen.profitLoss!!, 1e-9)
        // Converted from yen: the odd contract size reproduces the broker's own result.
        assertEquals(yen.profitLoss!!, yen.calculateProfitLoss()!!, 1e-6)
    }

    @Test
    fun `metatrader 5 report with repeated column names and a title block`() {
        val csv = """
            Trade History Report;;;;;;;;;;;;
            Name:;Someone;;;;;;;;;;;
            Time;Position;Symbol;Type;Volume;Price;S / L;T / P;Time;Price;Commission;Swap;Profit
            2026.03.02 10:15:30;555;EURUSD;buy;0.10;1.08455;1.08255;1.08855;2026.03.02 12:00:00;1.08655;-0.70;0.00;20.00
            ;;;;;;;;;;;;20.00
        """.trimIndent()
        val t = ready(csv).trades.single()
        assertEquals(1.08455, t.entryPrice, 1e-9)
        assertEquals(1.08655, t.exitPrice!!, 1e-9)
        assertEquals(100_000.0, t.multiplier, 1e-9)
        assertEquals(19.30, t.profitLoss!!, 1e-9)
        assertEquals(ms("2026-03-02T12:00:00"), t.exitTime)
    }

    @Test
    fun `zerodha tradebook fills become round trips`() {
        val csv = """
            symbol,isin,trade_date,exchange,segment,series,trade_type,auction,quantity,price,trade_id,order_id,order_execution_time
            RELIANCE,INE002A01018,2026-03-02,NSE,EQ,EQ,buy,false,60,2900.00,1,11,2026-03-02T09:20:11
            RELIANCE,INE002A01018,2026-03-02,NSE,EQ,EQ,buy,false,40,2901.00,2,11,2026-03-02T09:20:12
            RELIANCE,INE002A01018,2026-03-02,NSE,EQ,EQ,sell,false,100,2910.00,3,12,2026-03-02T10:05:00
            INFY,INE009A01021,2026-03-02,NSE,EQ,EQ,sell,false,50,1600.00,4,13,2026-03-02T11:00:00
            INFY,INE009A01021,2026-03-02,NSE,EQ,EQ,buy,false,20,1590.00,5,14,2026-03-02T11:30:00
            INFY,INE009A01021,2026-03-02,NSE,EQ,EQ,buy,false,30,1610.00,6,15,2026-03-02T12:30:00
            TCS,INE467B01029,2026-03-02,NSE,EQ,EQ,buy,false,10,4000.00,7,16,2026-03-02T13:00:00
        """.trimIndent()
        val result = ready(csv)
        assertEquals(CsvKind.ORDERS, result.kind)
        val reliance = result.trades.single { it.symbol == "RELIANCE" }
        assertEquals(100.0, reliance.quantity, 1e-9)
        assertEquals(2900.40, reliance.entryPrice, 1e-9)
        assertEquals(960.0, reliance.profitLoss!!, 1e-6)

        val infy = result.trades.filter { it.symbol == "INFY" }
        assertEquals("two separate exits", 2, infy.size)
        assertTrue(infy.all { it.tradeType == TradeType.SHORT })
        assertEquals(listOf(200.0, -300.0), infy.sortedBy { it.exitTime }.map { it.profitLoss })

        val tcs = result.trades.single { it.symbol == "TCS" }
        assertNull(tcs.profitLoss)
        assertEquals(10.0, tcs.quantity, 1e-9)

        // Total must equal cash in minus cash out on the closed quantity.
        assertEquals(960.0 - 100.0, result.trades.sumOf { it.profitLoss ?: 0.0 }, 1e-6)
        assertEquals("importing twice adds nothing", 0, ready(csv, result.trades).trades.size)
    }

    @Test
    fun `an order that flips the position closes one trade and opens another`() {
        val csv = """
            Symbol,Type,Qty,Price,Time
            X,BUY,10,100,2026-03-02 09:15
            X,SELL,25,110,2026-03-02 10:15
            X,BUY,15,105,2026-03-02 11:15
        """.trimIndent()
        val trades = ready(csv).trades
        assertEquals(listOf(TradeType.LONG, TradeType.SHORT), trades.map { it.tradeType })
        assertEquals(listOf(100.0, 75.0), trades.map { it.profitLoss })
    }

    @Test
    fun `buy and sell price reports work out the direction from the dates`() {
        val csv = """
            Stock name,Quantity,Buy date,Buy price,Sell date,Sell price,Realised P&L
            Tata Motors,10,05-03-2026,"1,000.50",09-03-2026,"1,010.50",100
            Wipro,5,13-03-2026,500,12-03-2026,520,100
        """.trimIndent()
        val (long, short) = ready(csv).trades
        assertEquals(TradeType.LONG, long.tradeType)
        assertEquals(1000.5, long.entryPrice, 1e-9)
        assertEquals(100.0, long.profitLoss!!, 1e-9)
        assertNull("a bare date has no clock time", long.entryTime)
        assertEquals(TradeType.SHORT, short.tradeType)
        assertEquals(520.0, short.entryPrice, 1e-9)
        assertEquals(LocalDate.of(2026, 3, 12).atTime(12, 0).atZone(ist).toInstant().toEpochMilli(), short.tradeDate)
    }

    // ── Dates and numbers ───────────────────────────────────────────────────

    private fun dayOf(vararg dates: String): List<LocalDate> {
        val csv = "Symbol,Side,Qty,Entry Price,Exit Price,Date\n" +
            dates.mapIndexed { i, d -> "S$i,Long,1,100,101,\"$d\"" }.joinToString("\n")
        return ready(csv).trades.map { java.time.Instant.ofEpochMilli(it.tradeDate).atZone(ist).toLocalDate() }
    }

    @Test
    fun `day-first unless the file proves otherwise`() {
        assertEquals(listOf(LocalDate.of(2026, 4, 3)), dayOf("03/04/2026"))
        assertEquals(listOf(LocalDate.of(2026, 3, 4), LocalDate.of(2026, 3, 25)), dayOf("03/04/2026", "03/25/2026"))
        assertEquals(
            List(5) { LocalDate.of(2026, 3, 2) },
            dayOf("2026-03-02", "2 Mar 2026", "02-Mar-2026", "Mar 2, 2026", "20260302"),
        )
    }

    @Test
    fun `clock times in am and pm, with date and time in separate columns`() {
        val csv = "Symbol,Side,Qty,Entry Price,Exit Price,Date,Entry Time\nA,Buy,1,100,101,2026-03-02,02:05 PM"
        assertEquals(ms("2026-03-02T14:05:00"), ready(csv).trades.single().entryTime)
    }

    @Test
    fun `rupee signs, brackets and european decimals`() {
        val rupee = ready("Symbol,Side,Qty,Entry Price,Exit Price,Date,P&L\nA,Buy,1,\"₹1,00,000.50\",Rs. 99000.50,2026-03-02,(1000)").trades.single()
        assertEquals(100000.5, rupee.entryPrice, 1e-9)
        assertEquals(99000.5, rupee.exitPrice!!, 1e-9)
        assertEquals(-1000.0, rupee.profitLoss!!, 1e-9)
        val euro = ready("Symbol;Side;Qty;Entry Price;Exit Price;Date\nDAX;Buy;1;18.200,50;18.210,75;2026-03-02").trades.single()
        assertEquals(18200.5, euro.entryPrice, 1e-9)
        assertEquals(10.25, euro.profitLoss!!, 1e-9)
    }

    // ── Problems ────────────────────────────────────────────────────────────

    @Test
    fun `bad rows are reported with their line and don't stop the rest`() {
        val csv = """
            Symbol,Side,Qty,Entry Price,Exit Price,Date
            A,Buy,1,100,101,2026-03-02
            B,Hold,1,100,101,2026-03-02
            C,Buy,,100,101,2026-03-02
            D,Buy,1,100,101,someday
            ,,,,,
        """.trimIndent()
        val r = ready(csv)
        assertEquals(1, r.trades.size)
        assertEquals(listOf(3, 4, 5), r.skipped.map { it.line })
    }

    @Test
    fun `files that can't work say why`() {
        fun reason(text: String) = (import(text) as CsvImportResult.Unreadable).reason
        assertTrue(reason("").contains("empty"))
        assertTrue(reason("hello\nworld").contains("column names"))
        assertTrue(reason("Symbol,Qty,Date\nA,1,2026-03-02").contains("price"))
        assertTrue(reason("Symbol,Qty,Entry Price,Exit Price,Date\nA,1,1,2,2026-03-02").contains("buys"))
        assertTrue(reason("Symbol,Side,Qty,Entry Price,Exit Price\nA,Buy,1,1,2").contains("date"))
    }

    @Test
    fun `a trade typed in by hand is recognised in the broker file`() {
        val typed = Trade(
            id = "hand", symbol = "A", entryPrice = 100.0, exitPrice = 101.0, quantity = 1.0,
            tradeDate = ms("2026-03-02T20:00:00"), profitLoss = 1.0, userId = "u1",
        )
        val csv = "Symbol,Side,Qty,Entry Price,Exit Price,Entry Time\nA,Buy,1,100,101,2026-03-02 09:30\nA,Buy,1,100,102,2026-03-02 09:40"
        val r = ready(csv, listOf(typed))
        assertEquals(1, r.duplicates)
        assertEquals(102.0, r.trades.single().exitPrice!!, 1e-9)
    }
}
