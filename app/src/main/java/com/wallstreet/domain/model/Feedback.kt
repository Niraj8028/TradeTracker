package com.wallstreet.domain.model

enum class FeedbackType { BUG, FEATURE }

data class Feedback(
    val type: FeedbackType,
    val message: String,
)
