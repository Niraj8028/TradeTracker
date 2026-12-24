package com.wallstreet.domain.usecase.feedback

/** Pure validation rule for a feedback submission's free-text message. */
object FeedbackValidation {
    private const val MIN_LENGTH = 10

    /** `null` when [message] is acceptable, otherwise a user-facing error string. */
    fun validate(message: String): String? {
        val trimmed = message.trim()
        return when {
            trimmed.isEmpty() -> "Tell us a bit more before submitting"
            trimmed.length < MIN_LENGTH -> "A few more details would help ($MIN_LENGTH characters minimum)"
            else -> null
        }
    }
}
