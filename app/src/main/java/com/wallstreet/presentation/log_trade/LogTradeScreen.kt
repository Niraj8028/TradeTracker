package com.wallstreet.presentation.log_trade

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallstreet.core.util.HapticStyle
import com.wallstreet.core.util.formatPnl
import com.wallstreet.core.util.hapticClickable
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.domain.model.TradeType
import com.wallstreet.domain.model.TrendDirection
import com.wallstreet.presentation.log_trade.components.FlowRow
import com.wallstreet.presentation.log_trade.components.StrategyDropdown
import com.wallstreet.ui.theme.DangerRed
import com.wallstreet.ui.theme.PrimaryBlue
import com.wallstreet.ui.theme.SuccessGreen
import com.wallstreet.ui.theme.White
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.wallstreet.core.util.formatMoney
import com.wallstreet.domain.analytics.DayState
import com.wallstreet.domain.analytics.TodayStatus
import com.wallstreet.domain.model.TradeEmotion
import java.time.LocalTime
import java.time.ZoneOffset
import org.koin.androidx.compose.koinViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TrendAmber = Color(0xFFF59E0B)

@Composable
fun LogTradeScreen(
    onNavigateBack: () -> Unit = {},
    onNavigateToHome: () -> Unit = onNavigateBack,
    editTradeId: String? = null,
    viewModel: LogTradeViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(editTradeId) {
        if (editTradeId != null) viewModel.startEditing(editTradeId)
    }
    LaunchedEffect(uiState.success) {
        if (uiState.success) {
            // Editing returns to the trade it was opened from; a new trade goes to the journal.
            if (editTradeId != null) onNavigateBack() else onNavigateToHome()
            viewModel.resetSuccess()
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.onImageSelected(it.toString()) }
    }

    var picker by remember { mutableStateOf<FormPicker?>(null) }
    val live = remember(uiState) { TradeForm.live(uiState) }
    val currency = LocalCurrencySymbol.current

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {

            // ── Header ───────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .shadow(2.dp, CircleShape)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .hapticClickable(HapticStyle.Light) { onNavigateBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = if (editTradeId != null) "Edit Trade" else "Log Trade",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    letterSpacing = (-0.3).sp,
                    modifier = Modifier.weight(1f)
                )
            }

            // ── Scrollable body ──────────────────────────────────────────────
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!uiState.isEditing) DailyLimitBanner(uiState.today, currency)

                // ── Card 1: Trade ────────────────────────────────────────────
                TradeCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FieldBlock(label = "Symbol", modifier = Modifier.weight(1.6f)) {
                            TradeInput(
                                value = uiState.symbol,
                                onChange = viewModel::onSymbolChanged,
                                placeholder = "NIFTY",
                                isError = uiState.symbolError != null,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Characters,
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Next
                                )
                            )
                            FieldError(uiState.symbolError)
                        }
                        FieldBlock(label = "Qty", modifier = Modifier.weight(1f)) {
                            TradeInput(
                                value = uiState.quantity,
                                onChange = viewModel::onQuantityChanged,
                                placeholder = "100",
                                isError = uiState.quantityError != null,
                                keyboardOptions = DecimalKeyboard
                            )
                            FieldError(uiState.quantityError)
                        }
                    }

                    if (uiState.symbol.isEmpty() && uiState.recentSymbols.isNotEmpty()) {
                        ChoiceChips(
                            options = uiState.recentSymbols,
                            isSelected = { false },
                            label = { it },
                            onSelect = viewModel::onSymbolChanged
                        )
                    }

                    FieldBlock(label = "Direction") {
                        DirectionSegment(
                            selected = uiState.tradeType,
                            onSelect = { viewModel.onTradeTypeChanged(it) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FieldBlock(label = "Entry", modifier = Modifier.weight(1f)) {
                            PriceInput(uiState.entryPrice, viewModel::onEntryPriceChanged, uiState.entryPriceError)
                        }
                        FieldBlock(label = "Exit", optional = true, modifier = Modifier.weight(1f)) {
                            PriceInput(uiState.exitPrice, viewModel::onExitPriceChanged, uiState.exitPriceError)
                        }
                    }
                    if (uiState.exitPrice.isEmpty()) {
                        HelperText("Leave the exit empty while the trade is open. You can close it later from the journal.")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FieldBlock(label = "Stop loss", optional = true, modifier = Modifier.weight(1f)) {
                            PriceInput(uiState.stopLoss, viewModel::onStopLossChanged, uiState.stopLossError)
                        }
                        FieldBlock(label = "Target", optional = true, modifier = Modifier.weight(1f)) {
                            PriceInput(uiState.target, viewModel::onTargetChanged, uiState.targetError)
                        }
                    }

                    SizeAdvice(
                        live = live,
                        quantityIsEmpty = uiState.quantity.isEmpty(),
                        allowedRisk = uiState.plan.riskPerTrade,
                        currency = currency,
                        onUse = viewModel::onUseSuggestedQuantity
                    )

                    LiveCalcStrip(live = live, currency = currency)
                }

                // ── Card 2: Costs, size and times ────────────────────────────
                TradeCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FieldBlock(label = "Fees", optional = true, modifier = Modifier.weight(1f)) {
                            PriceInput(uiState.fees, viewModel::onFeesChanged, null)
                        }
                        FieldBlock(label = "Contract size", optional = true, modifier = Modifier.weight(1f)) {
                            TradeInput(
                                value = uiState.multiplier,
                                onChange = viewModel::onMultiplierChanged,
                                placeholder = "1",
                                isError = uiState.multiplierError != null,
                                keyboardOptions = DecimalKeyboard
                            )
                            FieldError(uiState.multiplierError)
                        }
                    }
                    HelperText(
                        "Contract size is what 1 unit of quantity stands for. Shares: 1. Gold (XAUUSD) in lots: 100. " +
                            "Forex in lots: 100000. F&O in lots: the lot size."
                    )

                    FieldBlock(label = "Trade date") {
                        DateChipRow(
                            day = uiState.day,
                            onToday = { viewModel.onDayChange(LocalDate.now()) },
                            onYesterday = { viewModel.onDayChange(LocalDate.now().minusDays(1)) },
                            onPick = { picker = FormPicker.DAY }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FieldBlock(label = "Entry time", optional = true, modifier = Modifier.weight(1f)) {
                            TimeField(
                                time = uiState.entryTime,
                                onPick = { picker = FormPicker.ENTRY_TIME },
                                onClear = { viewModel.onEntryTimeChange(null) }
                            )
                        }
                        FieldBlock(label = "Exit time", optional = true, modifier = Modifier.weight(1f)) {
                            TimeField(
                                time = uiState.exitTime,
                                enabled = uiState.exitPrice.isNotEmpty(),
                                onPick = { picker = FormPicker.EXIT_TIME },
                                onClear = { viewModel.onExitTimeChange(null) }
                            )
                        }
                    }
                    FieldError(uiState.timeError)
                    if (uiState.exitTime != null && uiState.exitPrice.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .hapticClickable(HapticStyle.Light) { picker = FormPicker.EXIT_DAY }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            HelperText(
                                uiState.exitDay?.let { "Closed on ${it.format(DAY_FORMAT)}" } ?: "Closed the same day"
                            )
                            Text("Change", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryBlue)
                        }
                    }
                }

                // ── Card 3: Setup ────────────────────────────────────────────
                TradeCard {
                    FieldBlock(label = "Strategy", optional = true) {
                        StrategyDropdown(
                            selectedStrategy = uiState.selectedStrategy,
                            strategies = uiState.strategies,
                            onStrategySelected = { viewModel.onStrategySelected(it) }
                        )
                    }

                    FieldBlock(label = "Market trend", optional = true) {
                        TrendSegment(
                            selected = uiState.trendDirection,
                            onSelect = { viewModel.onTrendDirectionSelected(it) }
                        )
                    }

                    FieldBlock(label = "Setup quality", optional = true) {
                        StarRating(rating = uiState.rating, onSelect = viewModel::onRatingSelected)
                    }
                }

                // ── Card 4: Mindset ──────────────────────────────────────────
                TradeCard {
                    FieldBlock(label = "Did you follow your plan?", optional = true) {
                        ChoiceChips(
                            options = listOf(true, false),
                            isSelected = { uiState.followedPlan == it },
                            label = { if (it) "Yes" else "No" },
                            onSelect = viewModel::onFollowedPlanSelected
                        )
                    }
                    FieldBlock(label = "How did you feel going in?", optional = true) {
                        ChoiceChips(
                            options = TradeEmotion.entries,
                            isSelected = { uiState.emotion == it },
                            label = { it.label },
                            onSelect = viewModel::onEmotionSelected
                        )
                    }
                    FieldBlock(label = "Mistakes", optional = true) {
                        MistakeChipSet(
                            selected = uiState.selectedMistakes,
                            // Tags from an import or an older version stay visible, so they can be removed.
                            mistakes = (viewModel.mistakes + uiState.selectedMistakes).distinct(),
                            onToggle = { viewModel.onMistakeToggled(it) }
                        )
                    }
                }

                // ── Card 5: Notes + Screenshot ───────────────────────────────
                TradeCard {
                    FieldBlock(
                        label = "Notes",
                        optional = true,
                        hint = "${uiState.comments.length} / $MAX_NOTE_LENGTH"
                    ) {
                        NotesTextArea(
                            value = uiState.comments,
                            onChange = { if (it.length <= MAX_NOTE_LENGTH) viewModel.onCommentsAdded(it) }
                        )
                    }
                    FieldBlock(label = "Screenshot", optional = true) {
                        ScreenshotUploadButton(
                            uri = uiState.imageUri,
                            onPick = { imagePickerLauncher.launch("image/*") },
                            onClear = { viewModel.onImageSelected("") }
                        )
                    }
                }
            }
        }

        // ── Sticky save bar ──────────────────────────────────────────────────
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.95f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            uiState.error?.let { message ->
                Text(
                    text = message,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 8.dp,
                        shape = RoundedCornerShape(12.dp),
                        ambientColor = PrimaryBlue.copy(alpha = 0.35f),
                        spotColor = PrimaryBlue.copy(alpha = 0.35f)
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(PrimaryBlue)
                    .hapticClickable(HapticStyle.Medium, enabled = !uiState.isLoading) { viewModel.onSaveTrade() }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                if (uiState.isLoading) {
                    CircularProgressIndicator(
                        color = White,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Check, null, tint = White, modifier = Modifier.size(15.dp))
                        Text(
                            text = if (editTradeId != null) "Save Changes" else "Save Trade",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = White
                        )
                    }
                }
            }
        }
    }

    when (picker) {
        FormPicker.DAY -> DayPickerDialog(
            initial = uiState.day,
            onDismiss = { picker = null },
            onPicked = { viewModel.onDayChange(it); picker = null }
        )
        FormPicker.EXIT_DAY -> DayPickerDialog(
            initial = uiState.exitDay ?: uiState.day,
            onDismiss = { picker = null },
            onPicked = { viewModel.onExitDayChange(it); picker = null }
        )
        FormPicker.ENTRY_TIME -> ClockDialog(
            title = "Entry time",
            initial = uiState.entryTime,
            onDismiss = { picker = null },
            onPicked = { viewModel.onEntryTimeChange(it); picker = null }
        )
        FormPicker.EXIT_TIME -> ClockDialog(
            title = "Exit time",
            initial = uiState.exitTime ?: uiState.entryTime,
            onDismiss = { picker = null },
            onPicked = { viewModel.onExitTimeChange(it); picker = null }
        )
        null -> Unit
    }
}

private enum class FormPicker { DAY, EXIT_DAY, ENTRY_TIME, EXIT_TIME }

private const val MAX_NOTE_LENGTH = 1000
private val DAY_FORMAT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val DecimalKeyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next)

@Composable
private fun FieldError(message: String?) {
    if (message == null) return
    Text(
        text = message,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 2.dp, start = 2.dp)
    )
}

@Composable
private fun HelperText(text: String) {
    Text(
        text = text,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun PriceInput(value: String, onChange: (String) -> Unit, error: String?) {
    TradeInput(
        value = value,
        onChange = onChange,
        placeholder = "0.00",
        prefix = LocalCurrencySymbol.current,
        isError = error != null,
        keyboardOptions = DecimalKeyboard
    )
    FieldError(error)
}

/** Shown before another trade is logged on a day that has already reached one of the limits. */
@Composable
private fun DailyLimitBanner(today: TodayStatus?, currency: String) {
    if (today == null || today.state == DayState.CLEAR) return
    val stop = today.state == DayState.STOP
    val color = if (stop) DangerRed else TrendAmber
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = if (stop) "You've reached today's limit" else "Close to today's limit",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        val trades = "${today.totalTrades} ${if (today.totalTrades == 1) "trade" else "trades"}"
        HelperText(
            "$trades, ${today.netPnl.formatPnl(currency)} today." +
                if (stop) " Your plan says to stop here." else ""
        )
    }
}

/** Position size worked out from the trading plan, or a warning when the stop risks too much. */
@Composable
private fun SizeAdvice(
    live: LiveNumbers,
    quantityIsEmpty: Boolean,
    allowedRisk: Double?,
    currency: String,
    onUse: (Double) -> Unit
) {
    val suggested = live.suggestedQuantity ?: return
    if (allowedRisk == null || (!quantityIsEmpty && !live.overPlanRisk)) return
    val color = if (live.overPlanRisk) DangerRed else PrimaryBlue
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.10f))
            .hapticClickable(HapticStyle.Light) { onUse(suggested) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = if (live.overPlanRisk) {
                "This risks ${(live.risk ?: 0.0).formatMoney(currency)}. Your plan allows ${allowedRisk.formatMoney(currency)}."
            } else {
                "A quantity of ${TradeForm.plain(suggested)} risks ${allowedRisk.formatMoney(currency)}, as your plan allows."
            },
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "Use ${TradeForm.plain(suggested)}",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
private fun <T> ChoiceChips(
    options: List<T>,
    isSelected: (T) -> Boolean,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    FlowRow(modifier = Modifier.fillMaxWidth()) {
        options.forEach { option ->
            val active = isSelected(option)
            Text(
                text = label(option),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (active) PrimaryBlue else MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        1.5.dp,
                        if (active) PrimaryBlue else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        RoundedCornerShape(999.dp)
                    )
                    .hapticClickable(HapticStyle.Light) { onSelect(option) }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun StarRating(rating: Int?, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        (1..5).forEach { star ->
            val filled = rating != null && star <= rating
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .hapticClickable(HapticStyle.Light) { onSelect(star) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (filled) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = "$star out of 5",
                    tint = if (filled) TrendAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@Composable
private fun TimeField(time: LocalTime?, onPick: () -> Unit, onClear: () -> Unit, enabled: Boolean = true) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .hapticClickable(HapticStyle.Light, enabled = enabled) { onPick() }
            .padding(start = 11.dp, end = 4.dp)
            .height(42.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = when {
                time != null -> time.format(CLOCK_FORMAT)
                enabled -> "Set time"
                else -> "Needs an exit"
            },
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (time != null) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 0.7f else 0.4f),
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        if (time != null) {
            IconButton(onClick = onClear, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Clear time",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

private val CLOCK_FORMAT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPickerDialog(initial: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    // The picker works in UTC midnights, so convert through UTC both ways. Using the phone's own
    // zone here moves the date back a day anywhere west of Greenwich.
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis
                    ?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    ?: onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    ) {
        DatePicker(state = state)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClockDialog(title: String, initial: LocalTime?, onDismiss: () -> Unit, onPicked: (LocalTime) -> Unit) {
    val start = remember { initial ?: LocalTime.now() }
    val state = rememberTimePickerState(initialHour = start.hour, initialMinute = start.minute, is24Hour = false)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = { onPicked(LocalTime.of(state.hour, state.minute)) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ── Card container ────────────────────────────────────────────────────────────

@Composable
private fun TradeCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(1.dp, RoundedCornerShape(14.dp),
                ambientColor = Color.Black.copy(alpha = 0.08f),
                spotColor = Color.Black.copy(alpha = 0.10f))
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

// ── Field label + content wrapper ────────────────────────────────────────────

@Composable
private fun FieldBlock(
    label: String,
    modifier: Modifier = Modifier,
    optional: Boolean = false,
    hint: String? = null,
    hintContent: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = label,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.1.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (optional) {
                    Text(
                        text = " · optional",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            when {
                hintContent != null -> hintContent()
                hint != null -> Text(
                    text = hint,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    maxLines = 1
                )
            }
        }
        content()
    }
}

// ── Text input ────────────────────────────────────────────────────────────────

@Composable
private fun TradeInput(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    prefix: String? = null,
    isError: Boolean = false,
    trailingContent: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val borderColor by animateColorAsState(
        targetValue = when {
            isError  -> MaterialTheme.colorScheme.error
            isFocused -> PrimaryBlue
            else     -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
        },
        animationSpec = tween(150),
        label = "border"
    )

    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = keyboardOptions,
        interactionSource = interactionSource,
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium
        ),
        cursorBrush = SolidColor(PrimaryBlue),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.5.dp, borderColor, RoundedCornerShape(10.dp))
                    .padding(horizontal = 11.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (prefix != null) {
                    Text(
                        text = prefix,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
                trailingContent?.invoke()
            }
        }
    )
}

// ── Direction segmented control ───────────────────────────────────────────────

@Composable
private fun DirectionSegment(
    selected: TradeType,
    onSelect: (TradeType) -> Unit
) {
    val options = listOf(
        Triple(TradeType.LONG, "Long", SuccessGreen),
        Triple(TradeType.SHORT, "Short", DangerRed)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { (type, label, color) ->
            val isActive = selected == type
            val icon = if (type == TradeType.LONG) Icons.Default.TrendingUp else Icons.Default.TrendingDown
            val bgColor by animateColorAsState(
                targetValue = if (isActive) color else Color.Transparent,
                animationSpec = tween(150), label = "seg_bg"
            )
            val contentColor by animateColorAsState(
                targetValue = if (isActive) White else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(150), label = "seg_text"
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bgColor)
                    .hapticClickable(HapticStyle.Light) { onSelect(type) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(icon, null, tint = contentColor, modifier = Modifier.size(13.dp))
                    Text(
                        text = label,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                }
            }
        }
    }
}

// ── Trend segmented control ───────────────────────────────────────────────────

@Composable
private fun TrendSegment(
    selected: TrendDirection?,
    onSelect: (TrendDirection) -> Unit
) {
    data class TrendOpt(val dir: TrendDirection, val label: String, val icon: ImageVector, val color: Color)

    val options = listOf(
        TrendOpt(TrendDirection.UP, "Up", Icons.Default.ArrowUpward, SuccessGreen),
        TrendOpt(TrendDirection.SIDEWAYS, "Sideways", Icons.Default.ArrowForward, TrendAmber),
        TrendOpt(TrendDirection.DOWN, "Down", Icons.Default.ArrowDownward, DangerRed)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { opt ->
            val isActive = selected == opt.dir
            val bgColor by animateColorAsState(
                targetValue = if (isActive) opt.color else Color.Transparent,
                animationSpec = tween(150), label = "trend_bg"
            )
            val contentColor by animateColorAsState(
                targetValue = if (isActive) White else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(150), label = "trend_text"
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bgColor)
                    .hapticClickable(HapticStyle.Light) {
                        onSelect(opt.dir)
                    }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(opt.icon, null, tint = contentColor, modifier = Modifier.size(14.dp))
                    Text(
                        text = opt.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                }
            }
        }
    }
}

// ── Live Calc strip ───────────────────────────────────────────────────────────

@Composable
private fun LiveCalcStrip(live: LiveNumbers, currency: String) {
    val pnl = live.netPnl
    val color = @Composable { value: Double? ->
        when {
            value == null -> MaterialTheme.colorScheme.onSurfaceVariant
            value >= 0 -> SuccessGreen
            else -> DangerRed
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    pnl == null -> MaterialTheme.colorScheme.surfaceVariant
                    pnl >= 0 -> SuccessGreen.copy(alpha = 0.12f)
                    else -> DangerRed.copy(alpha = 0.12f)
                }
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CalcCell("P&L", pnl?.formatPnl(currency) ?: "—", color(pnl), Modifier.weight(1f))
        CalcCell(
            "RETURN",
            live.returnPercent?.let { "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.2f", it)}%" } ?: "—",
            color(live.returnPercent),
            Modifier.weight(1f)
        )
        CalcCell("RISK", live.risk?.formatMoney(currency) ?: "—", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
        // Once the trade is closed the result in R matters; before that, the planned ratio does.
        val r = live.resultR
        CalcCell(
            if (r != null) "RESULT" else "PLAN",
            when {
                r != null -> "${if (r >= 0) "+" else ""}${String.format(Locale.US, "%.1f", r)}R"
                live.plannedRewardRisk != null -> "1:${String.format(Locale.US, "%.1f", live.plannedRewardRisk)}"
                else -> "—"
            },
            if (r != null) color(r) else MaterialTheme.colorScheme.onSurface,
            Modifier.weight(1f)
        )
    }
}

@Composable
private fun CalcCell(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ── Date chip row ─────────────────────────────────────────────────────────────

@Composable
private fun DateChipRow(
    day: LocalDate,
    onToday: () -> Unit,
    onYesterday: () -> Unit,
    onPick: () -> Unit
) {
    val today = LocalDate.now()
    val selected = when (day) {
        today -> "today"
        today.minusDays(1) -> "yesterday"
        else -> "custom"
    }
    val customLabel = day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMM" else "d MMM yyyy", Locale.ENGLISH))
    val onSelect: (String) -> Unit = { key ->
        when (key) {
            "today" -> onToday()
            "yesterday" -> onYesterday()
            else -> onPick()
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf("today" to "Today", "yesterday" to "Yest.").forEach { (key, label) ->
            val isActive = selected == key
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isActive) PrimaryBlue else MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        1.5.dp,
                        if (isActive) PrimaryBlue else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        RoundedCornerShape(9.dp)
                    )
                    .hapticClickable(HapticStyle.Light) { onSelect(key) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isActive) White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Custom date chip — grows to fill remaining space
        val isCustom = selected == "custom"
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(9.dp))
                .background(if (isCustom) PrimaryBlue else MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    1.5.dp,
                    if (isCustom) PrimaryBlue else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                    RoundedCornerShape(9.dp)
                )
                .hapticClickable(HapticStyle.Light) { onSelect("custom") }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Default.CalendarMonth, null,
                tint = if (isCustom) White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = customLabel,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isCustom) White else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ── Mistake chips ─────────────────────────────────────────────────────────────

@Composable
private fun MistakeChipSet(
    selected: Set<String>,
    mistakes: List<String>,
    onToggle: (String) -> Unit
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        mistakes.forEach { mistake ->
            val isActive = selected.contains(mistake)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isActive) DangerRed.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        1.5.dp,
                        if (isActive) DangerRed else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        RoundedCornerShape(999.dp)
                    )
                    .hapticClickable(HapticStyle.Light) { onToggle(mistake) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (isActive) {
                    Icon(Icons.Default.Check, null, tint = DangerRed, modifier = Modifier.size(11.dp))
                }
                Text(
                    text = mistake,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isActive) DangerRed else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ── Notes textarea ────────────────────────────────────────────────────────────

@Composable
private fun NotesTextArea(value: String, onChange: (String) -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) PrimaryBlue else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
        animationSpec = tween(150), label = "notes_border"
    )

    BasicTextField(
        value = value,
        onValueChange = onChange,
        interactionSource = interactionSource,
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium
        ),
        cursorBrush = SolidColor(PrimaryBlue),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.5.dp, borderColor, RoundedCornerShape(10.dp))
                    .padding(10.dp)
                    .height(72.dp)
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = "What worked? What would you change?",
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        lineHeight = 20.sp
                    )
                }
                innerTextField()
            }
        }
    )
}

// ── Screenshot upload ─────────────────────────────────────────────────────────

@Composable
private fun ScreenshotUploadButton(uri: String?, onPick: () -> Unit, onClear: () -> Unit) {
    if (uri != null && uri.isNotEmpty()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(PrimaryBlue.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Image, null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Screenshot attached",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Kept privately on this phone",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Delete, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp))
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    width = 1.5.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(10.dp)
                )
                .hapticClickable(HapticStyle.Light) { onPick() }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Image, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp))
                Text(
                    text = "Add screenshot",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
