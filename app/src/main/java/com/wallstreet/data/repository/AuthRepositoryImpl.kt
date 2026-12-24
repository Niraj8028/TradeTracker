package com.wallstreet.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import com.wallstreet.core.constants.AppConstants
import com.wallstreet.core.result.AuthState
import com.wallstreet.core.result.Result
import com.wallstreet.data.mapper.toDomain
import com.wallstreet.data.model.UserDto
import com.wallstreet.data.remote.FirebaseService
import com.wallstreet.data.sync.SyncScheduler
import com.wallstreet.domain.model.User
import com.wallstreet.domain.repository.AuthRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import timber.log.Timber

class AuthRepositoryImpl(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val syncScheduler: SyncScheduler
) : AuthRepository {

    override suspend fun signInWithEmail(email: String, password: String): Result<User> {
        return try {
            val result = auth.signInWithEmailAndPassword(email, password).await()
            val firebaseUser = result.user!!

            // Unverified accounts cannot sign in — the caller routes this to the OTP screen.
            if (!firebaseUser.isEmailVerified) {
                auth.signOut()
                return Result.Error("EMAIL_NOT_VERIFIED")
            }

            Result.Success(firebaseUser.toUserModel())
        } catch (e: Exception) {
            Result.Error(e.friendlyMessage(), e)
        }
    }

    override suspend fun signInWithGoogle(idToken: String): Result<User> = try {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val result = auth.signInWithCredential(credential).await()
        val user = result.user!!.toUserModel()
        // Only seed the Firestore profile for a brand-new account — a returning user may
        // have edited their name/photo, so don't overwrite it on every sign-in. This is
        // best-effort: a transient read/write failure here must not fail an otherwise
        // successful sign-in (auth already succeeded and the session is live).
        try {
            val docRef = firestore.collection(AppConstants.COLLECTION_USERS).document(user.id)
            if (!docRef.get().await().exists()) {
                saveUserToFirestore(user)
            }
        } catch (e: Exception) {
            Timber.w(e, "Could not seed Google user profile; continuing sign-in")
        }
        Result.Success(user)
    } catch (e: Exception) {
        Result.Error(e.friendlyMessage(), e)
    }

    override suspend fun signUp(fullName: String, email: String, password: String): Result<User> =
        try {
            //1 create account
            val result = auth.createUserWithEmailAndPassword(email, password).await()
            val firebaseUser = result.user!!
            firebaseUser.updateProfile(userProfileChangeRequest { displayName = fullName }).await()
            val user = User(id = firebaseUser.uid, name = fullName, email = email)
            //save User to fire store
            verifyEmail(firebaseUser)

            saveUserToFirestore(user)
            Result.Success(user)
        } catch (e: Exception) {
            Result.Error(e.friendlyMessage(), e)
        }

    private suspend fun verifyEmail(firebaseUser: FirebaseUser) {
        firebaseUser.sendEmailVerification().await()
    }


    override suspend fun verifyEmail(): Result<Boolean> = try {
        auth.currentUser?.reload()?.await()
        val isVerified = auth.currentUser?.isEmailVerified ?: false
        Result.Success(isVerified)
    } catch (e: Exception) {
        Timber.e(e, e.friendlyMessage())
        Result.Error(e.friendlyMessage(), e)

    }

    override suspend fun resendVerificationEmail(): Result<Unit> = try {
        auth.currentUser?.sendEmailVerification()?.await()
        Result.Success(Unit)
    } catch (e: Exception) {
        Result.Error(e.friendlyMessage(), e)
    }

    override suspend fun signOut() {
        syncScheduler.cancelSync(auth.currentUser?.uid ?: "")
        auth.signOut()
    }


    override suspend fun sendPasswordResetEmail(email: String): Result<Unit> = try {
        auth.sendPasswordResetEmail(email).await()
        Result.Success(Unit)
    } catch (e: Exception) {
        Result.Error(e.friendlyMessage(), e)
    }


    override fun getCurrentUser(): User? = auth.currentUser?.toUserModel()


    private suspend fun saveUserToFirestore(user: User) {
        firestore.collection(AppConstants.COLLECTION_USERS)
            .document(user.id)
            .set(
                mapOf(
                    "id" to user.id, "name" to user.name,
                    "email" to user.email, "photoUrl" to user.photoUrl
                )
            )
            .await()
    }

    private fun FirebaseUser.toUserModel() = User(
        id = uid,
        name = displayName ?: "Trader",
        email = email ?: "",
        photoUrl = photoUrl?.toString()
    )

    private fun Exception.friendlyMessage(): String = when {
        message?.contains("email address is already in use") == true ->
            "ERROR_EMAIL_ALREADY_IN_USE"

        message?.contains("password is invalid") == true ->
            "ERROR_INVALID_PASSWORD"

        message?.contains("no user record") == true ->
            "ERROR_USER_NOT_FOUND"

        message?.contains("network") == true ->
            "ERROR_NETWORK_CONNECTION"

        else -> message ?: "ERROR_UNKNOWN"
    }


    // TODO user this reactive method in navigation
    override fun observeAuthState(): Flow<AuthState> = callbackFlow {
        trySend(AuthState.Loading)

        val listener = FirebaseAuth.AuthStateListener { auth ->
            val firebaseUser = auth.currentUser;
            if (firebaseUser != null) {
                firestore.collection(FirebaseService.Collections.USERS)
                    .document(firebaseUser.uid)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            trySend(AuthState.UnAuthenticated)
                            return@addSnapshotListener
                        }

                        val user = snapshot?.toObject(UserDto::class.java)?.toDomain()
                        if (user != null) {
                            trySend(AuthState.Authenticated(user))
                        } else {
                            trySend(AuthState.UnAuthenticated)
                        }
                    }
            } else {
                trySend(AuthState.UnAuthenticated)
            }
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    /**
     * Removes everything the account owns, then the account itself. The login check comes first:
     * Firebase refuses to delete an account whose sign-in is a few minutes old, and finding that
     * out after the data is gone would leave an empty account behind.
     */
    override suspend fun deleteAccount(): Result<Boolean> {
        return try {
            val currentUser = auth.currentUser ?: return Result.Error("User not logged in ")

            // Both timestamps come from the server, so a wrong device clock can't break this.
            val token = currentUser.getIdToken(true).await()
            if (token.issuedAtTimestamp - token.authTimestamp > RECENT_LOGIN_SECONDS) {
                return Result.Error(RECENT_LOGIN_MESSAGE)
            }

            val uid = currentUser.uid
            // An unverified sign-up never got into the app, so it owns nothing (and the security
            // rules may not even let it look).
            if (currentUser.isEmailVerified) {
                deleteOwnedDocuments(FirebaseService.Collections.TRADES, uid)
                deleteOwnedDocuments(FirebaseService.Collections.STRATEGIES, uid)
            }
            firestore.collection(AppConstants.COLLECTION_USERS).document(uid).delete().await()
            currentUser.delete().await()
            Result.Success(true)
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            Result.Error(RECENT_LOGIN_MESSAGE, e)
        } catch (e: Exception) {
            Result.Error(e.friendlyMessage(), e)
        }
    }

    private suspend fun deleteOwnedDocuments(collection: String, userId: String) {
        val documents = firestore.collection(collection)
            .whereEqualTo("userId", userId)
            .get()
            .await()
            .documents
        documents.chunked(MAX_BATCH_WRITES).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { batch.delete(it.reference) }
            batch.commit().await()
        }
    }

    private companion object {
        const val RECENT_LOGIN_SECONDS = 4 * 60L
        const val MAX_BATCH_WRITES = 450
        const val RECENT_LOGIN_MESSAGE =
            "For your security, log out and sign in again, then delete your account within a few minutes. Nothing has been deleted yet."
    }
}
