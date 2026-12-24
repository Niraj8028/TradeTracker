package com.wallstreet.presentation.history

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallstreet.core.util.formatPnl
import com.wallstreet.domain.model.RecentTradeItem
import com.wallstreet.domain.usecase.trade.HistoryFilter
import com.wallstreet.domain.usecase.trade.HistorySort
import com.wallstreet.presentation.analytics.components.EmptyAnalysis
import com.wallstreet.presentation.analytics.components.resultColor
import com.wallstreet.presentation.home.components.PeriodChip
import com.wallstreet.presentation.home.components.TradeRow
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.ui.theme.PrimaryBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TradeHistoryScreen(
    onBack: () -> Unit,
    onOpenTrade: (String) -> Unit,
    onImport: () -> Unit,
    viewModel: TradeHistoryViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val csv = viewModel.exportCsv()
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    // The BOM makes Excel read ₹ and other symbols correctly.
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(("\uFEFF" + csv).toByteArray()) }
                }.isSuccess
            }
            val message = if (saved) "Journal exported" else "Couldn't write the file"
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        HistoryTopBar(
            sort = query.sort,
            canExport = state.totalTrades > 0,
            onBack = onBack,
            onSort = viewModel::onSort,
            onExport = { saveCsv.launch("tradecoach-journal-${LocalDate.now()}.csv") },
            onImport = onImport,
        )

        OutlinedTextField(
            value = query.text,
            onValueChange = viewModel::onSearch,
            placeholder = { Text("Symbol, strategy, note or mistake", fontSize = 14.sp) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.text.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onSearch("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HistoryFilter.entries.forEach { filter ->
                PeriodChip(filter.label, isSelected = query.filter == filter) { viewModel.onFilter(filter) }
            }
        }

        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

            state.totalTrades == 0 -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f)) {
                    EmptyAnalysis(
                        icon = Icons.Outlined.Inbox,
                        title = "Your journal is empty",
                        message = "Log a trade with the + button, or bring in your past trades from your broker's CSV file.",
                    )
                }
                TextButton(onClick = onImport, modifier = Modifier.padding(bottom = 32.dp)) {
                    Text("Import trades", color = PrimaryBlue, fontWeight = FontWeight.SemiBold)
                }
            }

            state.rows.isEmpty() -> EmptyAnalysis(
                icon = Icons.Outlined.Inbox,
                title = "No matching trades",
                message = "Try another word or a different filter.",
            )

            else -> HistoryList(state, query.sort, onOpenTrade, viewModel::delete)
        }
    }
}

@Composable
private fun HistoryTopBar(
    sort: HistorySort,
    canExport: Boolean,
    onBack: () -> Unit,
    onSort: (HistorySort) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground)
        }
        Text(
            text = "All Trades",
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, "Sort, import and export", tint = MaterialTheme.colorScheme.onBackground)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                HistorySort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option.label,
                                fontWeight = if (option == sort) FontWeight.Bold else FontWeight.Normal,
                                color = if (option == sort) PrimaryBlue else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        onClick = { menu = false; onSort(option) },
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(text = { Text("Import from CSV") }, onClick = { menu = false; onImport() })
                DropdownMenuItem(
                    text = { Text("Export to CSV") },
                    enabled = canExport,
                    onClick = { menu = false; onExport() },
                )
            }
        }
    }
}

@Composable
private fun HistoryList(
    state: TradeHistoryUiState,
    sort: HistorySort,
    onOpenTrade: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val currency = LocalCurrencySymbol.current
    // Day headings only make sense while the list is in date order.
    val byDate = sort == HistorySort.NEWEST || sort == HistorySort.OLDEST
    val sections = remember(state.rows, byDate) {
        if (byDate) state.rows.groupBy { dayOf(it) }.toList() else listOf(null to state.rows)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "summary") {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = buildString {
                        append(state.rows.size).append(if (state.rows.size == 1) " trade" else " trades")
                        if (state.closedCount > 0) append(" · ${state.winRate.roundToInt()}% won")
                    },
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (state.closedCount > 0) {
                    Text(
                        text = state.netPnl.formatPnl(currency),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = resultColor(state.netPnl),
                    )
                }
            }
        }
        sections.forEach { (day, rows) ->
            if (day != null) {
                item(key = "day-$day") {
                    val total = rows.filterNot { it.isOpen }.sumOf { it.profitLoss }
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp, end = 2.dp)) {
                        Text(
                            text = dayLabel(day),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (rows.any { !it.isOpen }) {
                            Text(
                                text = total.formatPnl(currency),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = resultColor(total),
                            )
                        }
                    }
                }
            }
            items(rows, key = { it.id }) { row ->
                TradeRow(trade = row, onClick = { onOpenTrade(row.id) }, onDelete = onDelete)
            }
        }
    }
}

private fun dayOf(item: RecentTradeItem): LocalDate =
    Instant.ofEpochMilli(item.tradeDate).atZone(ZoneId.systemDefault()).toLocalDate()

private fun dayLabel(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "EEE, d MMM" else "d MMM yyyy", Locale.ENGLISH))
    }
}
