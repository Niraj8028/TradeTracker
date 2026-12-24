package com.wallstreet.domain.repository

import com.wallstreet.core.result.Result
import com.wallstreet.domain.model.ReviewNotes
import kotlinx.coroutines.flow.Flow

/** Written reviews, by period key. Kept on the phone so they work offline, and copied to the account. */
interface ReviewNotesRepository {
    fun observeNotes(userId: String): Flow<Map<String, ReviewNotes>>

    /** Always saved on the phone; an error only means the account copy couldn't be updated. */
    suspend fun saveNotes(userId: String, periodKey: String, notes: ReviewNotes): Result<Unit>

    /** Adds reviews written on another phone. Never overwrites one that is already here. */
    suspend fun restoreMissing(userId: String)

    suspend fun clearLocalData(userId: String)
}
