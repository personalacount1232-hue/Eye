package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.CivicRepository
import com.example.model.ModerationFlag
import com.example.model.UiState
import com.example.model.UserPrivateContact
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProfileModerationViewModel(
    private val repository: CivicRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    val userProfileState: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId)
            .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(UiState.Error((firestoreError ?: error).localizedMessage ?: "Failed to load profile"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val privateContact: StateFlow<UserPrivateContact?> =
        repository.observePrivateContact(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(null)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val leaderboardState: StateFlow<UiState<List<UserProfile>>> =
        repository.observeLeaderboard()
            .map<List<UserProfile>, UiState<List<UserProfile>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(UiState.Error((firestoreError ?: error).localizedMessage ?: "Failed to load leaderboard"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val flagsState: StateFlow<UiState<List<ModerationFlag>>> =
        _isAdmin.flatMapLatest { admin ->
            repository.observeFlags(admin)
                .map<List<ModerationFlag>, UiState<List<ModerationFlag>>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w("ProfileVM", "Flags observe failed", firestoreError ?: error)
                    emit(UiState.Error((firestoreError ?: error).localizedMessage ?: "Failed to load moderation queue"))
                }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    init {
        viewModelScope.launch {
            val user = Firebase.auth.currentUser
            if (user != null) {
                repository.ensureUserProfile(user)
                _isAdmin.value = repository.checkIsAdmin(user)
            }
        }
    }

    fun saveVerificationAndCity(phoneNumber: String, preferredCity: String) {
        viewModelScope.launch {
            val result = repository.updatePhoneAndCity(phoneNumber, preferredCity)
            result.fold(
                onSuccess = { _feedbackMessage.value = "Contact & city preferences saved." },
                onFailure = { _feedbackMessage.value = it.localizedMessage ?: "Could not save contact info" }
            )
        }
    }

    fun resolveFlag(flagId: String, reportId: String, removeReport: Boolean) {
        viewModelScope.launch {
            val result = repository.reviewFlag(flagId, reportId, removeReport)
            result.fold(
                onSuccess = {
                    _feedbackMessage.value = if (removeReport) {
                        "Report hidden from public feed."
                    } else {
                        "Flag dismissed; report kept visible."
                    }
                },
                onFailure = { _feedbackMessage.value = it.localizedMessage ?: "Moderation update failed" }
            )
        }
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }
}
