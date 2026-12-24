package com.wallstreet.domain.usecase.feedback

import com.wallstreet.core.result.Result
import com.wallstreet.domain.model.Feedback
import com.wallstreet.domain.repository.FeedbackRepository

class SubmitFeedbackUseCase(private val feedbackRepository: FeedbackRepository) {
    suspend operator fun invoke(
        userId: String,
        userEmail: String?,
        feedback: Feedback
    ): Result<Unit> = feedbackRepository.submit(userId, userEmail, feedback)
}
