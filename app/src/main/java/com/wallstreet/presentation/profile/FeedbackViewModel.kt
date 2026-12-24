package com.wallstreet.presentation.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wallstreet.core.result.Result
import com.wallstreet.domain.analytics.AnalyticsManager
import com.wallstreet.domain.model.Feedback
import com.wallstreet.domain.model.FeedbackType
import com.wallstreet.domain.usecase.auth.GetCurrentUserUseCase
import com.wallstreet.domain.usecase.feedback.FeedbackValidation
import com.wallstreet.domain.usecase.feedback.SubmitFeedbackUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface FeedbackActionState {
    data object Idle : FeedbackActionState
    data object Loading : FeedbackActionState
    data object Success : FeedbackActionState
    data class Error(val message: String) : FeedbackActionState
    data class ValidationError(val message: String) : FeedbackActionState
}

class FeedbackViewModel(
    private val getCurrentUserUseCase: GetCurrentUserUseCase,
    private val submitFeedbackUseCase: SubmitFeedbackUseCase,
    private val analyticsManager: AnalyticsManager,
) : ViewModel() {

    private val _actionState = MutableStateFlow<FeedbackActionState>(FeedbackActionState.Idle)
    val actionState: StateFlow<FeedbackActionState> = _actionState.asStateFlow()

    fun submit(type: FeedbackType, message: String) {
        val validationError = FeedbackValidation.validate(message)
        if (validationError != null) {
            _actionState.value = FeedbackActionState.ValidationError(validationError)
            return
        }

        val user = getCurrentUserUseCase() ?: return

        viewModelScope.launch {
            _actionState.value = FeedbackActionState.Loading
            val result = submitFeedbackUseCase(
                userId = user.id,
                userEmail = user.email,
                feedback = Feedback(type = type, message = message.trim())
            )
            _actionState.value = when (result) {
                is Result.Success -> {
                    analyticsManager.logEvent(
                        "feedback_submitted",
                        mapOf("type" to type.name.lowercase())
                    )
                    FeedbackActionState.Success
                }
                is Result.Error -> FeedbackActionState.Error(result.message)
                Result.Loading -> FeedbackActionState.Loading
            }
        }
    }

    fun resetState() {
        _actionState.value = FeedbackActionState.Idle
    }
}
