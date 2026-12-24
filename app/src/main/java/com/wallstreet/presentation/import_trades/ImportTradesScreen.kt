package com.wallstreet.presentation.import_trades

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallstreet.core.util.formatPnl
import com.wallstreet.domain.csv.CsvImportResult
import com.wallstreet.domain.model.Trade
import com.wallstreet.presentation.analytics.components.MetricRow
import com.wallstreet.presentation.analytics.components.resultColor
import com.wallstreet.ui.theme.DangerRed
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.ui.theme.PrimaryBlue
import com.wallstreet.ui.theme.White
import org.koin.androidx.compose.koinViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ImportTradesScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
    viewModel: ImportTradesViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::onFilePicked)
    }
    // File managers label CSV files in many ways, so accept anything and check the contents instead.
    val choose = { picker.launch(arrayOf("*/*")) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground)
            }
            Text(
                text = "Import Trades",
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val current = state) {
                ImportUiState.Start -> StartCard(choose)
                ImportUiState.Working -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                is ImportUiState.Problem -> {
                    ImportCard("That didn't work") {
                        Body(current.message)
                        PrimaryButton("Choose another file", choose)
                    }
                    StartCard(onChoose = null)
                }
                is ImportUiState.Preview -> PreviewCards(current.result, viewModel::confirm, viewModel::startOver)
                is ImportUiState.Done -> ImportCard("Imported") {
                    Body("${current.count} ${if (current.count == 1) "trade is" else "trades are"} now in your journal. " +
                        "Open one to add the strategy, your mood or the mistakes you made.")
                    PrimaryButton("See my trades", onDone)
                }
            }
        }
    }
}

@Composable
private fun StartCard(onChoose: (() -> Unit)?) {
    ImportCard("Bring in your past trades") {
        Body("Download your trade history or tradebook from your broker as a CSV file, then choose it here. " +
            "Nothing is saved until you have checked the result.")
        Body("Works with files that have a symbol, buy or sell, quantity, prices and a date. " +
            "Buys and sells listed separately, as in a tradebook, are matched into trades for you.")
        Body("The file is read on this phone and is not uploaded.")
        if (onChoose != null) PrimaryButton("Choose CSV file", onChoose)
    }
}

@Composable
private fun PreviewCards(result: CsvImportResult.Ready, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val currency = LocalCurrencySymbol.current
    val trades = result.trades
    val closed = trades.filter { it.profitLoss != null }
    val net = closed.sumOf { it.profitLoss ?: 0.0 }

    ImportCard(if (trades.isEmpty()) "Nothing new in this file" else "Check before you import") {
        MetricRow(label = "New trades", value = "${trades.size}", meaning = result.kind.label)
        if (trades.size > closed.size) MetricRow(label = "Still open", value = "${trades.size - closed.size}")
        if (closed.isNotEmpty()) {
            MetricRow(
                label = "Total result",
                value = net.formatPnl(currency),
                valueColor = resultColor(net),
                meaning = "Compare this with your broker's figure",
            )
        }
        if (result.duplicates > 0) {
            MetricRow(label = "Already in your journal", value = "${result.duplicates}", meaning = "Left out, so nothing is doubled")
        }
        if (result.skipped.isNotEmpty()) {
            MetricRow(
                label = "Rows we couldn't read",
                value = "${result.skipped.size}",
                valueColor = DangerRed,
                meaning = result.skipped.take(3).joinToString("\n") { "Line ${it.line}: ${it.reason}" },
            )
        }
        if (trades.isNotEmpty()) PrimaryButton("Import ${trades.size} ${if (trades.size == 1) "trade" else "trades"}", onConfirm)
        TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(if (trades.isEmpty()) "Choose another file" else "Cancel", color = PrimaryBlue)
        }
    }
    if (trades.isNotEmpty()) {
        ImportCard("First ${minOf(trades.size, PREVIEW_ROWS)}") {
            trades.take(PREVIEW_ROWS).forEach { PreviewRow(it, currency) }
        }
    }
}

private const val PREVIEW_ROWS = 10

@Composable
private fun PreviewRow(trade: Trade, currency: String) {
    val format = remember { DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH) }
    val day = Instant.ofEpochMilli(trade.tradeDate).atZone(ZoneId.systemDefault()).format(format)
    MetricRow(
        label = trade.symbol,
        value = trade.profitLoss?.formatPnl(currency) ?: "Open",
        valueColor = trade.profitLoss?.let { resultColor(it) } ?: PrimaryBlue,
        meaning = "${trade.tradeType.name.lowercase().replaceFirstChar { it.uppercase() }} · $day",
    )
}

@Composable
private fun ImportCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
        content()
    }
}

@Composable
private fun Body(text: String) {
    Text(text, fontSize = 13.5.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp)) {
        Text(text, color = White, fontWeight = FontWeight.SemiBold)
    }
}
