package com.wallstreet.presentation.analytics.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.wallstreet.core.util.HapticStyle
import com.wallstreet.core.util.hapticClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wallstreet.core.util.calculateTotalPnL
import com.wallstreet.core.util.formatAxisMoney
import com.wallstreet.core.util.formatPnl
import com.wallstreet.core.util.toLocalDate
import com.wallstreet.domain.model.CalendarDay
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeType
import com.wallstreet.ui.theme.DangerRed
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.ui.theme.PrimaryBlue
import com.wallstreet.ui.theme.SuccessGreen
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Month at a glance. Tapping a day lists its trades underneath. */
@Composable
fun Calendar(allTrades: List<Trade>, onOpenTrade: (String) -> Unit = {}) {
    var selectedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val initialPage = 500
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { 1000 })
    val scope = rememberCoroutineScope()
    val baseMonth = remember { YearMonth.now() }

    // Current display month tracks the settled page so the header + summary
    // update only once the swipe animation finishes — no mid-swipe flicker.
    val currentDisplayMonth by remember {
        derivedStateOf {
            baseMonth.plusMonths((pagerState.currentPage - initialPage).toLong())
        }
    }

    val monthlyStats = remember(pagerState.currentPage, allTrades) {
        val days = buildCalendarDays(currentDisplayMonth, allTrades)
        val tradingDays = days.filter { it.isCurrentMonth && it.tradeCount > 0 }
        Triple(
            tradingDays.sumOf { it.pnl },
            tradingDays.count { it.pnl > 0 },
            tradingDays.count { it.pnl < 0 }
        )
    }

    val daysOfWeek = listOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT")

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            MonthHeader(
                currentMonth = currentDisplayMonth,
                onPrev = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } },
                onNext = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } }
            )

            Spacer(modifier = Modifier.height(16.dp))

            DayOfWeekHeader(days = daysOfWeek)

            Spacer(modifier = Modifier.height(4.dp))

            // Each page independently computes its own month's data — no ViewModel
            // round-trip, so the grid content is ready as soon as the page slides in.
            HorizontalPager(state = pagerState) { page ->
                val pageMonth = remember(page) {
                    baseMonth.plusMonths((page - initialPage).toLong())
                }
                val pageDays = remember(page, allTrades) {
                    buildCalendarDays(pageMonth, allTrades)
                }
                CalendarGrid(
                    days = pageDays,
                    selected = selectedDay?.let(LocalDate::ofEpochDay),
                    onSelect = { date ->
                        val day = date.toEpochDay()
                        selectedDay = if (selectedDay == day) null else day
                    }
                )
            }

            selectedDay?.let(LocalDate::ofEpochDay)
                ?.takeIf { YearMonth.from(it) == currentDisplayMonth }
                ?.let { date ->
                    val dayTrades = remember(date, allTrades) {
                        allTrades.filter { it.toLocalDate() == date }.sortedBy { it.entryTime ?: it.tradeDate }
                    }
                    if (dayTrades.isNotEmpty()) DayTrades(date, dayTrades, onOpenTrade)
                }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(12.dp))

            MonthSummary(monthlyStats)
        }
    }
}

/**
 * Pure computation of a 42-slot calendar grid for [yearMonth] from raw trades.
 * Called per-page so each page renders its own data without an async round-trip.
 */
private fun buildCalendarDays(yearMonth: YearMonth, trades: List<Trade>): List<CalendarDay> {
    val gridSize = 42
    val firstDay = yearMonth.atDay(1)
    val offset = firstDay.dayOfWeek.value % 7
    val daysInMonth = yearMonth.lengthOfMonth()
    val today = LocalDate.now()

    val tradesByDate = trades
        .filter { it.tradeDate > 0 }
        .groupBy {
            Instant.ofEpochMilli(it.tradeDate)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
        }

    return List(gridSize) { index ->
        when {
            index < offset -> CalendarDay(
                date = null,
                isCurrentMonth = false,
                isToday = false,
                isSelected = false,
                pnl = 0.0,
                tradeCount = 0
            )
            index < offset + daysInMonth -> {
                val date = yearMonth.atDay(index - offset + 1)
                val dayTrades = tradesByDate[date] ?: emptyList()
                CalendarDay(
                    date = date,
                    isCurrentMonth = true,
                    isToday = date == today,
                    isSelected = false,
                    pnl = dayTrades.calculateTotalPnL(),
                    tradeCount = dayTrades.size
                )
            }
            else -> CalendarDay(
                date = null,
                isCurrentMonth = false,
                isToday = false,
                isSelected = false,
                pnl = 0.0,
                tradeCount = 0
            )
        }
    }
}

@Composable
private fun MonthHeader(currentMonth: YearMonth, onPrev: () -> Unit, onNext: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        NavButton(rotated = true, onClick = onPrev)

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = currentMonth.month
                    .getDisplayName(TextStyle.FULL, Locale.getDefault())
                    .replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = currentMonth.year.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        NavButton(rotated = false, onClick = onNext)
    }
}

@Composable
private fun NavButton(rotated: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .hapticClickable(HapticStyle.Light, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (rotated) Icons.Default.ChevronLeft else Icons.Default.ChevronRight,
            contentDescription = if (rotated) "Previous month" else "Next month",
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DayOfWeekHeader(days: List<String>) {
    Row(modifier = Modifier.fillMaxWidth()) {
        days.forEach { day ->
            Text(
                text = day,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun CalendarGrid(days: List<CalendarDay>, selected: LocalDate?, onSelect: (LocalDate) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        days.chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    DayCell(
                        day = day,
                        isSelected = day.date != null && day.date == selected,
                        onSelect = onSelect,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: CalendarDay,
    isSelected: Boolean,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val currency = LocalCurrencySymbol.current
    val strength = if (isSelected) 0.32f else 0.15f
    val bgColor = when {
        day.isCurrentMonth && day.pnl > 0 -> SuccessGreen.copy(alpha = strength)
        day.isCurrentMonth && day.pnl < 0 -> DangerRed.copy(alpha = strength)
        isSelected -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
        else -> Color.Transparent
    }
    val onSurface = MaterialTheme.colorScheme.onSurface
    val date = day.date
    val hasTrades = date != null && day.tradeCount > 0

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .padding(2.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .then(
                if (day.isToday)
                    Modifier.border(1.dp, PrimaryBlue, RoundedCornerShape(6.dp))
                else Modifier
            )
            .then(
                if (date != null && hasTrades) {
                    val spoken = "${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}, " +
                        "${tradeCount(day.tradeCount)}, ${day.pnl.formatPnl(currency)}"
                    Modifier
                        .hapticClickable(HapticStyle.Light) { onSelect(date) }
                        .clearAndSetSemantics {
                            contentDescription = spoken
                            role = Role.Button
                            onClick(label = "Show trades") { onSelect(date); true }
                        }
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        date?.let {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = date.dayOfMonth.toString(),
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    color = when {
                        !day.isCurrentMonth -> onSurface.copy(alpha = 0.2f)
                        day.isToday -> PrimaryBlue
                        else -> onSurface
                    },
                    fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal
                )
                if (day.isCurrentMonth && day.pnl != 0.0) {
                    Text(
                        // Short form ("+1.2K"): a full amount doesn't fit a cell on a small phone.
                        text = (if (day.pnl > 0) "+" else "") + day.pnl.formatAxisMoney(currency).replace(currency, ""),
                        fontSize = 8.5.sp,
                        lineHeight = 10.sp,
                        maxLines = 1,
                        softWrap = false,
                        color = if (day.pnl > 0) SuccessGreen else DangerRed,
                        fontWeight = FontWeight.SemiBold
                    )
                } else if (hasTrades) {
                    // Open or break-even trades: the day still has something to look at.
                    Box(Modifier.padding(top = 3.dp).size(4.dp).clip(CircleShape).background(onSurface.copy(alpha = 0.5f)))
                }
            }
        }
    }
}

private fun tradeCount(count: Int) = if (count == 1) "1 trade" else "$count trades"

@Composable
private fun DayTrades(date: LocalDate, trades: List<Trade>, onOpenTrade: (String) -> Unit) {
    val currency = LocalCurrencySymbol.current
    val total = trades.sumOf { it.profitLoss ?: 0.0 }
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = date.format(DAY_FORMAT) + " · " + tradeCount(trades.size),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (trades.any { it.profitLoss != null }) {
                Text(
                    text = total.formatPnl(currency),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = resultColor(total)
                )
            }
        }
        trades.forEach { trade ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                    .hapticClickable(HapticStyle.Light) { onOpenTrade(trade.id) }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = trade.symbol,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = if (trade.tradeType == TradeType.LONG) "  Long" else "  Short",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                val pnl = trade.profitLoss
                Text(
                    text = pnl?.formatPnl(currency) ?: "Open",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = pnl?.let { resultColor(it) } ?: PrimaryBlue
                )
            }
        }
    }
}

private val DAY_FORMAT = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)

@Composable
private fun MonthSummary(stats: Triple<Double, Int, Int>) {
    val (totalPnl, winDays, lossDays) = stats
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SummaryItem(
            label = "Monthly P&L",
            value = totalPnl.formatPnl(LocalCurrencySymbol.current),
            color = if (totalPnl >= 0) SuccessGreen else DangerRed
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(32.dp)
                .background(MaterialTheme.colorScheme.outline)
        )
        SummaryItem(label = "Win Days", value = "$winDays", color = SuccessGreen)
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(32.dp)
                .background(MaterialTheme.colorScheme.outline)
        )
        SummaryItem(label = "Loss Days", value = "$lossDays", color = DangerRed)
    }
}

@Composable
private fun SummaryItem(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = color,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
