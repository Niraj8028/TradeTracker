package com.wallstreet.domain.model

/** What the trader wrote when closing a week or a month. */
data class ReviewNotes(
    val wentWell: String = "",
    val toChange: String = "",
    /** The one thing to work on next. Shown on the Journal screen until the next review. */
    val focus: String = "",
    /** Whether the previous review's focus was kept; `null` while unanswered. */
    val keptFocus: Boolean? = null,
) {
    val isEmpty: Boolean
        get() = wentWell.isBlank() && toChange.isBlank() && focus.isBlank() && keptFocus == null
}
