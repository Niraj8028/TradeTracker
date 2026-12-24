package com.wallstreet.data.repository

import android.os.Build
import com.google.firebase.firestore.FirebaseFirestore
import com.wallstreet.BuildConfig
import com.wallstreet.core.result.Result
import com.wallstreet.data.model.FeedbackDto
import com.wallstreet.data.remote.FirebaseService
import com.wallstreet.domain.model.Feedback
import com.wallstreet.domain.repository.FeedbackRepository
import kotlinx.coroutines.tasks.await

class FeedbackRepositoryImpl(
    private val firestore: FirebaseFirestore
) : FeedbackRepository {

    private val feedbackCollection = firestore.collection(FirebaseService.Collections.FEEDBACK)

    override suspend fun submit(
        userId: String,
        userEmail: String?,
        feedback: Feedback
    ): Result<Unit> {
        return try {
            val dto = FeedbackDto(
                userId = userId,
                userEmail = userEmail,
                type = feedback.type.name,
                message = feedback.message,
                appVersion = BuildConfig.VERSION_NAME,
                androidSdkInt = Build.VERSION.SDK_INT,
                deviceModel = Build.MODEL,
            )
            feedbackCollection.add(dto).await()
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e.toString())
        }
    }
}
