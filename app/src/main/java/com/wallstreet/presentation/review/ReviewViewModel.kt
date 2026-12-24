package com.wallstreet.presentation.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wallstreet.core.preferences.CurrencyPreferences
import com.wallstreet.domain.analytics.PeriodReview
import com.wallstreet.domain.analytics.ReviewPeriod
import com.wallstreet.domain.analytics.ReviewPrompt
import com.wallstreet.domain.analytics.ReviewSpan
import com.wallstreet.domain.model.ReviewNotes
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.repository.AuthRepository
import com.wallstreet.domain.repository.ReviewNotesRepository
import com.wallstreet.domain.repository.TradeRepository
import com.wallstreet.domain.repository.TradingPlanRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** One earlier commitment and whether it was kept, for the list at the bottom. */
data class PastFocus(val period: ReviewPeriod, val text: String, val kept: Boolean?)

data class ReviewUiState(
    val review: PeriodReview,
    val notes: ReviewNotes,
    /** What the trader set out to do in this period, written in the review before it. */
    val lastFocus: String,
    val pastFocuses: List<PastFocus>,
    /** False on the week or month we are in: there is nothing after it yet. */
    val canGoForward: Boolean,
)

class ReviewViewModel(
    authRepository: AuthRepository,
    private val tradeRepository: TradeRepository,
    private val tradingPlanRepository: TradingPlanRepository,
    private val notesRepository: ReviewNotesRepository,
    currencyPreferences: CurrencyPreferences,
    computeDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private data class Draft(val key: String, val notes: ReviewNotes, val unsaved: Boolean)

    private val userId = authRepository.getCurrentUser()?.id
    private val today: LocalDate = LocalDate.now()

    private val period = MutableStateFlow<ReviewPeriod?>(null)

    /** What is being typed. It wins over the stored copy, which may lag a moment behind. */
    private val draft = MutableStateFlow<Draft?>(null)
    private var autosave: Job? = null

    init {
        userId?.let { id ->
            viewModelScope.launch {
                val trades = tradeRepository.getAllTrades(id).first()
                val notes = notesRepository.observeNotes(id).first()
                period.value = firstPeriod(trades, notes)
            }
        }
    }

    val uiState: StateFlow<ReviewUiState?> = userId?.let { id ->
        val reviews = combine(
            tradeRepository.getAllTrades(id),
            tradingPlanRepository.observePlan(id),
            currencyPreferences.currencySymbol,
            period.filterNotNull(),
        ) { trades, plan, currency, chosen -> PeriodReview.of(trades, chosen, plan, currency) }
            .flowOn(computeDispatcher)

        combine(reviews, notesRepository.observeNotes(id), draft) { review, saved, typing ->
            val chosen = review.period
            ReviewUiState(
                review = review,
                notes = typing?.takeIf { it.key == chosen.key }?.notes ?: saved[chosen.key] ?: ReviewNotes(),
                lastFocus = saved[chosen.previous().key]?.focus.orEmpty().trim(),
                pastFocuses = pastFocuses(chosen, saved),
                canGoForward = today !in chosen && chosen.end < today,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    } ?: MutableStateFlow(null)

    /** The week that is waiting for a review, or the latest one with trades in it. */
    private fun firstPeriod(trades: List<Trade>, notes: Map<String, ReviewNotes>): ReviewPeriod {
        (ReviewPrompt.of(trades, notes, today) as? ReviewPrompt.Due)?.let { return it.period }
        val current = ReviewPeriod.of(ReviewSpan.WEEK, today)
        fun hasResults(p: ReviewPeriod) = p.tradesFrom(trades).any { it.profitLoss != null }
        return if (!hasResults(current) && hasResults(current.previous())) current.previous() else current
    }

    private fun pastFocuses(chosen: ReviewPeriod, saved: Map<String, ReviewNotes>): List<PastFocus> {
        // The focus written in one review is for the next period, and that one's review says if it was kept.
        return generateSequence(chosen.previous().previous()) { it.previous() }.take(LOOK_BACK).mapNotNull { p ->
            val text = saved[p.key]?.focus?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            PastFocus(p.next(), text, saved[p.next().key]?.keptFocus)
        }.take(MAX_PAST).toList()
    }

    fun onSpan(span: ReviewSpan) {
        val current = period.value ?: return
        if (current.span == span) return
        goTo(ReviewPeriod.of(span, if (today in current) today else current.end))
    }

    fun onPrevious() { period.value?.let { goTo(it.previous()) } }

    fun onNext() { period.value?.let { if (it.end < today) goTo(it.next()) } }

    private fun goTo(target: ReviewPeriod) {
        saveNow()
        // A week that ends next month would otherwise open a month that hasn't started.
        period.value = if (target.start > today) ReviewPeriod.of(target.span, today) else target
    }

    fun onWentWell(text: String) = edit { copy(wentWell = text.take(MAX_LENGTH)) }
    fun onToChange(text: String) = edit { copy(toChange = text.take(MAX_LENGTH)) }
    fun onFocus(text: String) = edit { copy(focus = text.take(MAX_FOCUS)) }
    fun onKeptFocus(kept: Boolean) = edit { copy(keptFocus = kept.takeIf { it != keptFocus }) }

    private fun edit(change: ReviewNotes.() -> ReviewNotes) {
        val state = uiState.value ?: return
        val key = state.review.period.key
        // Start from the draft itself: the screen state may still be one keystroke behind.
        val base = draft.value?.takeIf { it.key == key }?.notes ?: state.notes
        draft.value = Draft(key, base.change(), unsaved = true)
        autosave?.cancel()
        autosave = viewModelScope.launch {
            delay(AUTOSAVE_MS)
            saveNow()
        }
    }

    /** Safe to call at any time, also while leaving the screen: a save that began always finishes. */
    fun saveNow() {
        val id = userId ?: return
        val pending = draft.value?.takeIf { it.unsaved } ?: return
        draft.value = pending.copy(unsaved = false)
        viewModelScope.launch {
            withContext(NonCancellable) { notesRepository.saveNotes(id, pending.key, pending.notes) }
        }
    }

    companion object {
        const val MAX_LENGTH = 600
        const val MAX_FOCUS = 160
        private const val AUTOSAVE_MS = 700L
        private const val LOOK_BACK = 26
        private const val MAX_PAST = 5
    }
}
