package com.wallstreet.data.model

import com.google.firebase.firestore.DocumentId

data class FeedbackDto(
    @DocumentId
    val id: String = "",
    val userId: String = "",
    val userEmail: String? = null,
    val type: String = "",
    val message: String = "",
    val appVersion: String = "",
    val androidSdkInt: Int = 0,
    val deviceModel: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)
