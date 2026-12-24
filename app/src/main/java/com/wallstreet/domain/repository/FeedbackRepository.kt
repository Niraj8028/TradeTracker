package com.wallstreet.domain.repository

import com.wallstreet.core.result.Result
import com.wallstreet.domain.model.Feedback

interface FeedbackRepository {
    suspend fun submit(userId: String, userEmail: String?, feedback: Feedback): Result<Unit>
}
