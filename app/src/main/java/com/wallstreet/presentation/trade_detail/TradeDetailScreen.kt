package com.wallstreet.presentation.trade_detail

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import com.wallstreet.core.util.formatHoldingTime
import com.wallstreet.core.util.formatMoney
import com.wallstreet.core.util.formatPnl
import com.wallstreet.core.util.holdingMillis
import com.wallstreet.core.util.plannedRewardRisk
import com.wallstreet.core.util.rMultiple
import com.wallstreet.core.util.riskAmount
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeType
import com.wallstreet.domain.model.TrendDirection
import com.wallstreet.presentation.log_trade.TradeForm
import com.wallstreet.presentation.log_trade.components.FlowRow
import com.wallstreet.ui.theme.DangerRed
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.ui.theme.PrimaryBlue
import com.wallstreet.ui.theme.SuccessGreen
import com.wallstreet.ui.theme.White
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun TradeDetailScreen(
    tradeId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    viewModel: TradeDetailViewModel = koinViewModel { parametersOf(tradeId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var closing by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.messageShown()
        }
    }
    LaunchedEffect(state) {
        if (state is TradeDetailUiState.Gone) onBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground)
            }
            Text(
                text = "Trade",
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            if (state is TradeDetailUiState.Ready) {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, "Edit trade", tint = MaterialTheme.colorScheme.onBackground)
                }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Filled.Delete, "Delete trade", tint = MaterialTheme.colorScheme.onBackground)
                }
            }
        }

        when (val current = state) {
            TradeDetailUiState.Loading, TradeDetailUiState.Gone ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

            is TradeDetailUiState.Ready -> TradeDetails(current.trade, onClose = { closing = true })
        }
    }

    val trade = (state as? TradeDetailUiState.Ready)?.trade
    if (confirmDelete && trade != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete trade?") },
            text = { Text("${trade.symbol} will be permanently removed from your journal and your statistics.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; viewModel.delete() }) {
                    Text("Delete", color = DangerRed)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    if (closing && trade != null) {
        CloseTradeDialog(
            trade = trade,
            onDismiss = { closing = false },
            onConfirm = { exit, fees, now -> closing = false; viewModel.close(exit, fees, now) },
        )
    }
}

@Composable
private fun TradeDetails(trade: Trade, onClose: () -> Unit) {
    val currency = LocalCurrencySymbol.current
    val pnl = trade.profitLoss
    val zone = remember { ZoneId.systemDefault() }
    val dayFormat = remember { DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH) }
    val timeFormat = remember { DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH) }
    fun moment(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DetailCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = trade.symbol,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${if (trade.tradeType == TradeType.LONG) "Long" else "Short"} · " +
                            moment(trade.tradeDate).format(dayFormat),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = pnl?.formatPnl(currency) ?: "Open",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = when {
                            pnl == null -> PrimaryBlue
                            pnl > 0 -> SuccessGreen
                            pnl < 0 -> DangerRed
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                    val extras = listOfNotNull(
                        trade.rMultiple?.let { signed(it, 2) + "R" },
                        trade.profitLossPercentage?.let { signed(it, 2) + "%" },
                    )
                    if (extras.isNotEmpty()) {
                        Text(extras.joinToString(" · "), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (pnl == null) {
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(12.dp)) {
                    Text("Close this trade", color = White, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        DetailCard(title = "Execution") {
            Detail("Entry", price(trade.entryPrice, currency))
            Detail("Exit", trade.exitPrice?.let { price(it, currency) } ?: "Not closed")
            Detail("Quantity", TradeForm.plain(trade.quantity))
            if (trade.multiplier != 1.0) Detail("Contract size", TradeForm.plain(trade.multiplier))
            if (trade.fees != 0.0) {
                pnl?.let { Detail("Before fees", (it + trade.fees).formatPnl(currency)) }
                Detail("Fees", trade.fees.formatMoney(currency))
            }
            trade.entryTime?.let { Detail("Opened", moment(it).format(timeFormat)) }
            trade.exitTime?.let { Detail("Closed", moment(it).format(timeFormat)) }
            trade.holdingMillis?.let { Detail("Held for", formatHoldingTime(it)) }
        }

        if (trade.stopLoss != null || trade.target != null) {
            DetailCard(title = "Plan") {
                trade.stopLoss?.let { Detail("Stop loss", price(it, currency)) }
                trade.target?.let { Detail("Target", price(it, currency)) }
                trade.riskAmount?.let { Detail("Money at risk", it.formatMoney(currency)) }
                trade.plannedRewardRisk?.let { Detail("Planned reward", "${String.format(Locale.US, "%.1f", it)} times the risk") }
            }
        }

        val review = listOfNotNull(
            trade.strategy.takeIf { it.isNotBlank() }?.let { "Strategy" to it },
            trade.trendDirection?.let {
                "Market trend" to when (it) {
                    TrendDirection.UP -> "Up"
                    TrendDirection.DOWN -> "Down"
                    TrendDirection.SIDEWAYS -> "Sideways"
                }
            },
            trade.rating?.let { "Setup quality" to "★".repeat(it) + "☆".repeat((5 - it).coerceAtLeast(0)) },
            trade.followedPlan?.let { "Followed the plan" to if (it) "Yes" else "No" },
            trade.emotion?.let { "Felt" to it.label },
        )
        if (review.isNotEmpty() || trade.mistakes.isNotEmpty()) {
            DetailCard(title = "Review") {
                review.forEach { (label, value) -> Detail(label, value) }
                if (trade.mistakes.isNotEmpty()) {
                    Text("Mistakes", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(Modifier.fillMaxWidth()) {
                        trade.mistakes.forEach { mistake ->
                            Text(
                                text = mistake,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = DangerRed,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(DangerRed.copy(alpha = 0.12f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        val notes = trade.comments?.takeIf { it.isNotBlank() } ?: trade.notes
        if (notes.isNotBlank()) {
            DetailCard(title = "Notes") {
                Text(notes, fontSize = 14.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurface)
            }
        }

        trade.imageUrl?.takeIf { it.isNotBlank() }?.let { path ->
            DetailCard(title = "Screenshot") {
                SubcomposeAsyncImage(
                    model = path,
                    contentDescription = "Screenshot of the trade",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(RoundedCornerShape(12.dp)),
                    error = {
                        Text(
                            text = "This picture is only on the phone where you added it.",
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                        )
                    },
                )
            }
        }
    }
}

private fun signed(value: Double, places: Int): String =
    (if (value >= 0) "+" else "") + String.format(Locale.US, "%.${places}f", value)

/** Prices keep every decimal that was typed: 1.08455 must not turn into 1.08. */
private fun price(value: Double, currency: String): String = currency + TradeForm.plain(value)

@Composable
private fun DetailCard(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
        }
        content()
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CloseTradeDialog(trade: Trade, onDismiss: () -> Unit, onConfirm: (Double, Double, Boolean) -> Unit) {
    var exit by rememberSaveable { mutableStateOf("") }
    var fees by rememberSaveable { mutableStateOf("") }
    var justNow by rememberSaveable { mutableStateOf(false) }
    val exitPrice = exit.toDoubleOrNull()?.takeIf { it > 0 }
    val currency = LocalCurrencySymbol.current
    val decimals = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Close ${trade.symbol}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = exit,
                    onValueChange = { input -> TradeForm.cleanDecimal(input)?.let { exit = it } },
                    label = { Text("Exit price") },
                    prefix = { Text(currency) },
                    singleLine = true,
                    keyboardOptions = decimals,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = fees,
                    onValueChange = { input -> TradeForm.cleanDecimal(input)?.let { fees = it } },
                    label = { Text("Fees (optional)") },
                    prefix = { Text(currency) },
                    singleLine = true,
                    keyboardOptions = decimals,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { justNow = !justNow },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = justNow, onCheckedChange = { justNow = it })
                    Text("I closed it just now", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = exitPrice != null,
                onClick = { exitPrice?.let { onConfirm(it, fees.toDoubleOrNull() ?: 0.0, justNow) } },
            ) { Text("Close trade") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
