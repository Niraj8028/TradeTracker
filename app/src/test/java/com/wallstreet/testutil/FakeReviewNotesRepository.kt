package com.wallstreet.testutil

import com.wallstreet.core.result.Result
import com.wallstreet.domain.model.ReviewNotes
import com.wallstreet.domain.repository.ReviewNotesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakeReviewNotesRepository(initial: Map<String, ReviewNotes> = emptyMap()) : ReviewNotesRepository {
    val notes = MutableStateFlow(initial)
    var saves = 0

    override fun observeNotes(userId: String): Flow<Map<String, ReviewNotes>> = notes
    override suspend fun saveNotes(userId: String, periodKey: String, notes: ReviewNotes): Result<Unit> {
        saves++
        this.notes.update { it + (periodKey to notes) }
        return Result.Success(Unit)
    }
    override suspend fun restoreMissing(userId: String) = Unit
    override suspend fun clearLocalData(userId: String) { notes.value = emptyMap() }
}
