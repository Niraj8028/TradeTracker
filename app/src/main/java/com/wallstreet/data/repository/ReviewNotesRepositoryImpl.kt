package com.wallstreet.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.wallstreet.core.preferences.dataStore
import com.wallstreet.core.result.Result
import com.wallstreet.data.remote.FirebaseService
import com.wallstreet.domain.model.ReviewNotes
import com.wallstreet.domain.repository.ReviewNotesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber

class ReviewNotesRepositoryImpl(
    private val context: Context,
    private val firestore: FirebaseFirestore,
) : ReviewNotesRepository {

    @Serializable
    private data class StoredNotes(
        val wentWell: String = "",
        val toChange: String = "",
        val focus: String = "",
        val keptFocus: Boolean? = null,
    )

    private val json = Json { ignoreUnknownKeys = true }

    /** Keyed per account, so two people sharing a phone never read each other's notes. */
    private fun key(userId: String) = stringPreferencesKey("review_notes_$userId")

    private fun userDoc(userId: String) =
        firestore.collection(FirebaseService.Collections.USERS).document(userId)

    override fun observeNotes(userId: String): Flow<Map<String, ReviewNotes>> =
        context.dataStore.data
            .map { prefs -> prefs[key(userId)] }
            .distinctUntilChanged()
            .map { stored -> decode(stored).mapValues { (_, notes) -> notes.toDomain() } }

    override suspend fun saveNotes(userId: String, periodKey: String, notes: ReviewNotes): Result<Unit> {
        context.dataStore.edit { prefs ->
            prefs[key(userId)] = encode(decode(prefs[key(userId)]) + (periodKey to notes.toStored()))
        }
        return try {
            // Not awaited: offline this would only finish once the phone reconnects. Firestore
            // keeps the write queued on disk until then.
            userDoc(userId).set(mapOf(FIELD_REVIEWS to mapOf(periodKey to notes.toMap())), SetOptions.merge())
                .addOnFailureListener { Timber.w(it, "Review not copied to the account") }
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e.message ?: "Review saved on this phone only", e)
        }
    }

    override suspend fun restoreMissing(userId: String) {
        if (userId.isBlank()) return
        try {
            val remote = userDoc(userId).get().await().get(FIELD_REVIEWS) as? Map<*, *> ?: return
            val found = remote.entries.mapNotNull { (periodKey, value) ->
                val fields = value as? Map<*, *> ?: return@mapNotNull null
                (periodKey as? String)?.let { it to fields.toStored() }
            }.toMap()
            context.dataStore.edit { prefs ->
                val local = decode(prefs[key(userId)])
                if (found.keys.any { it !in local }) prefs[key(userId)] = encode(found + local)
            }
        } catch (e: Exception) {
            Timber.w(e, "Couldn't restore reviews")
        }
    }

    override suspend fun clearLocalData(userId: String) {
        context.dataStore.edit { it.remove(key(userId)) }
    }

    private fun encode(notes: Map<String, StoredNotes>): String = json.encodeToString(notes)

    private fun decode(stored: String?): Map<String, StoredNotes> = try {
        if (stored.isNullOrBlank()) emptyMap() else json.decodeFromString(stored)
    } catch (e: Exception) {
        Timber.w(e, "Stored reviews are unreadable")
        emptyMap()
    }

    private fun StoredNotes.toDomain() = ReviewNotes(wentWell, toChange, focus, keptFocus)
    private fun ReviewNotes.toStored() = StoredNotes(wentWell, toChange, focus, keptFocus)

    private fun ReviewNotes.toMap(): Map<String, Any?> = mapOf(
        "wentWell" to wentWell,
        "toChange" to toChange,
        "focus" to focus,
        "keptFocus" to keptFocus,
    )

    private fun Map<*, *>.toStored() = StoredNotes(
        wentWell = this["wentWell"] as? String ?: "",
        toChange = this["toChange"] as? String ?: "",
        focus = this["focus"] as? String ?: "",
        keptFocus = this["keptFocus"] as? Boolean,
    )

    private companion object {
        const val FIELD_REVIEWS = "reviews"
    }
}
