package com.wallstreet.presentation.review

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallstreet.core.util.HapticStyle
import com.wallstreet.core.util.formatMoney
import com.wallstreet.core.util.formatPnl
import com.wallstreet.core.util.hapticClickable
import com.wallstreet.domain.analytics.PeriodReview
import com.wallstreet.domain.analytics.ReviewPoint
import com.wallstreet.domain.analytics.ReviewShareText
import com.wallstreet.domain.analytics.ReviewSpan
import com.wallstreet.domain.model.Trade
import com.wallstreet.presentation.analytics.components.AnalysisCard
import com.wallstreet.presentation.analytics.components.CardDivider
import com.wallstreet.presentation.analytics.components.GroupBars
import com.wallstreet.presentation.analytics.components.MiniStat
import com.wallstreet.presentation.analytics.components.resultColor
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.ui.theme.PrimaryBlue
import com.wallstreet.ui.theme.SuccessGreen
import com.wallstreet.ui.theme.WarningOrange
import com.wallstreet.ui.theme.White
import org.koin.androidx.compose.koinViewModel
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ReviewScreen(
    onBack: () -> Unit,
    onOpenTrade: (String) -> Unit,
    viewModel: ReviewViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // Typing is saved as it goes; these catch the last words when the trader leaves right away.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.saveNow() }
    DisposableEffect(viewModel) { onDispose { viewModel.saveNow() } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground)
            }
            Text(
                text = "Review",
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            state?.takeIf { it.review.metrics.hasTrades }?.let { ShareMenu(it) }
        }
        val current = state
        if (current == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            ReviewContent(current, viewModel, onBack, onOpenTrade)
        }
    }
}

@Composable
private fun ReviewContent(
    state: ReviewUiState,
    viewModel: ReviewViewModel,
    onBack: () -> Unit,
    onOpenTrade: (String) -> Unit,
) {
    val review = state.review
    val span = review.period.span
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SpanSwitch(span, viewModel::onSpan)
        PeriodBar(
            title = ReviewShareText.title(review.period),
            word = span.word,
            canGoForward = state.canGoForward,
            onPrevious = viewModel::onPrevious,
            onNext = viewModel::onNext,
        )

        if (state.lastFocus.isNotEmpty()) {
            AnalysisCard(title = "You set out to", subtitle = "Your focus from the ${span.word} before") {
                Text(
                    text = "“${state.lastFocus}”",
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice("I did it", state.notes.keptFocus == true) { viewModel.onKeptFocus(true) }
                    Choice("Not yet", state.notes.keptFocus == false) { viewModel.onKeptFocus(false) }
                }
            }
        }

        if (!review.metrics.hasTrades) {
            AnalysisCard(title = "No closed trades") {
                Text(
                    text = if (review.metrics.openCount > 0) {
                        "Every trade from this ${span.word} is still open. Close one to see how the ${span.word} went."
                    } else {
                        "There's nothing to look back on for this ${span.word}. Use the arrows to open another one."
                    },
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            ResultCard(review)
            if (review.points.isNotEmpty()) StoodOutCard(review.points)
            BestAndWorst(review, onOpenTrade)
        }

        WriteCard(state, viewModel)

        if (state.pastFocuses.isNotEmpty()) PastFocusCard(state.pastFocuses)

        Button(
            onClick = { viewModel.saveNow(); onBack() },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text("Done", color = White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SpanSwitch(selected: ReviewSpan, onSelect: (ReviewSpan) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ReviewSpan.entries.forEach { span ->
            val isSelected = span == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) PrimaryBlue else Color.Transparent)
                    .selectable(selected = isSelected, role = Role.Tab) { onSelect(span) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (span == ReviewSpan.WEEK) "Week" else "Month",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) White else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PeriodBar(title: String, word: String, canGoForward: Boolean, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous $word", tint = MaterialTheme.colorScheme.onBackground)
        }
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onNext, enabled = canGoForward) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next $word",
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = if (canGoForward) 1f else 0.25f),
            )
        }
    }
}

@Composable
private fun ResultCard(review: PeriodReview) {
    val currency = LocalCurrencySymbol.current
    val metrics = review.metrics
    AnalysisCard(title = "Result") {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = metrics.netPnl.formatPnl(currency),
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                color = resultColor(metrics.netPnl),
            )
            review.previous?.let { before ->
                val change = metrics.netPnl - before.netPnl
                Text(
                    text = when {
                        abs(change) < 0.005 -> "The same as the ${review.period.span.word} before"
                        change > 0 -> "${change.formatMoney(currency)} better than the ${review.period.span.word} before"
                        else -> "${change.formatMoney(currency)} worse than the ${review.period.span.word} before"
                    },
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("Trades", "${metrics.closedCount}", Modifier.weight(1f))
            MiniStat("Won", "${metrics.winRate.roundToInt()}%", Modifier.weight(1f))
            val r = metrics.expectancyR
            if (r != null) {
                MiniStat("Per trade", String.format(Locale.US, "%+.2fR", r), Modifier.weight(1f))
            } else {
                MiniStat("Per trade", metrics.expectancy.formatPnl(currency), Modifier.weight(1f))
            }
        }
        review.plan?.let { plan ->
            Text(
                text = "Stayed inside your limits on ${plan.cleanDays} of ${plan.tradingDays} trading " +
                    if (plan.tradingDays == 1) "day" else "days",
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (review.breakdown.size > 1) {
            CardDivider()
            GroupBars(review.breakdown)
        }
    }
}

@Composable
private fun StoodOutCard(points: List<ReviewPoint>) {
    AnalysisCard(title = "What stood out") {
        points.forEach { point ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    imageVector = if (point.isGood) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = if (point.isGood) "Went well" else "To work on",
                    tint = if (point.isGood) SuccessGreen else WarningOrange,
                    modifier = Modifier.padding(top = 1.dp).size(18.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = point.title,
                        fontSize = 13.5.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = point.detail,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun BestAndWorst(review: PeriodReview, onOpenTrade: (String) -> Unit) {
    val best = review.metrics.bestTrade
    val worst = review.metrics.worstTrade
    if (review.metrics.closedCount < 2 || (best == null && worst == null)) return
    AnalysisCard(title = "Look at these again", subtitle = "Open them and compare what you did") {
        best?.let { TradeLine("Best trade", it, onOpenTrade) }
        worst?.let { TradeLine("Worst trade", it, onOpenTrade) }
    }
}

@Composable
private fun TradeLine(label: String, trade: Trade, onOpen: (String) -> Unit) {
    val currency = LocalCurrencySymbol.current
    val pnl = trade.profitLoss ?: 0.0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
            .hapticClickable(HapticStyle.Light) { onOpen(trade.id) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = trade.symbol,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(pnl.formatPnl(currency), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = resultColor(pnl))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WriteCard(state: ReviewUiState, viewModel: ReviewViewModel) {
    val word = state.review.period.span.word
    val key = state.review.period.key
    val wentWell = rememberNoteText(key, state.notes.wentWell)
    val toChange = rememberNoteText(key, state.notes.toChange)
    val focus = rememberNoteText(key, state.notes.focus)

    AnalysisCard(title = "Write it down", subtitle = "Saved as you type") {
        NoteField("What went well?", wentWell, ReviewViewModel.MAX_LENGTH, viewModel::onWentWell)
        NoteField("What would you do differently?", toChange, ReviewViewModel.MAX_LENGTH, viewModel::onToChange)
        NoteField("One thing to focus on next $word", focus, ReviewViewModel.MAX_FOCUS, viewModel::onFocus, minLines = 1)
        val ideas = state.review.points.mapNotNull { it.suggestedFocus }.distinct()
        if (ideas.isNotEmpty() && focus.text.isBlank()) {
            Text("Or pick one", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ideas.forEach { idea ->
                Choice(idea, selected = false) {
                    focus.type(idea)
                    viewModel.onFocus(idea)
                }
            }
        }
    }
}

/**
 * What a text field shows. The saved copy comes back through several flows, a moment after each
 * keystroke; feeding that straight into the field makes the cursor jump while typing fast.
 */
private class NoteText(initial: String) {
    var text by mutableStateOf(initial)
        private set
    private var touched = false

    fun type(value: String) {
        touched = true
        text = value
    }

    /** Text that arrives late, such as reviews restored from the account. */
    fun load(value: String) {
        if (!touched) text = value
    }
}

@Composable
private fun rememberNoteText(periodKey: String, saved: String): NoteText {
    val note = remember(periodKey) { NoteText(saved) }
    LaunchedEffect(note, saved) { note.load(saved) }
    return note
}

@Composable
private fun NoteField(label: String, note: NoteText, maxLength: Int, onChange: (String) -> Unit, minLines: Int = 2) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        OutlinedTextField(
            value = note.text,
            onValueChange = {
                note.type(it.take(maxLength))
                onChange(note.text)
            },
            minLines = minLines,
            maxLines = 6,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (selected) White else PrimaryBlue,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) PrimaryBlue else PrimaryBlue.copy(alpha = 0.10f))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
private fun PastFocusCard(past: List<PastFocus>) {
    AnalysisCard(title = "Earlier focus points") {
        past.forEach { item ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = ReviewShareText.title(item.period) + when (item.kept) {
                        true -> " · did it"
                        false -> " · not yet"
                        null -> ""
                    },
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(item.text, fontSize = 13.5.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun ShareMenu(state: ReviewUiState) {
    val context = LocalContext.current
    val currency = LocalCurrencySymbol.current
    var open by remember { mutableStateOf(false) }

    fun share(showMoney: Boolean) {
        open = false
        val text = ReviewShareText.of(state.review, state.notes.focus, currency, showMoney)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, "Share review"))
    }

    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.Share, "Share this review", tint = MaterialTheme.colorScheme.onBackground)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Share with amounts") }, onClick = { share(showMoney = true) })
            DropdownMenuItem(text = { Text("Share without amounts") }, onClick = { share(showMoney = false) })
        }
    }
}
