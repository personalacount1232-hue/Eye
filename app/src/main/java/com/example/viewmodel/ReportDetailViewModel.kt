package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.CivicDirectoryRepository
import com.example.data.repository.CivicRepository
import com.example.model.CivicDepartmentContact
import com.example.model.CivicReport
import com.example.model.FlagReason
import com.example.model.ReportComment
import com.example.model.ReportStatus
import com.example.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ReportDetailViewModel(
    private val repository: CivicRepository,
    private val directoryRepository: CivicDirectoryRepository,
    private val reportId: String,
    private val currentUserId: String
) : ViewModel() {

    val reportState: StateFlow<UiState<CivicReport?>> =
        repository.observeReport(reportId)
            .map<CivicReport?, UiState<CivicReport?>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w("DetailVM", "Error observing report", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load report"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val commentsState: StateFlow<UiState<List<ReportComment>>> =
        repository.observeComments(reportId)
            .map<List<ReportComment>, UiState<List<ReportComment>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w("DetailVM", "Error observing comments", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load comments"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val hasUpvoted: StateFlow<Boolean> =
        repository.observeUserUpvoted(reportId, currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(false)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    fun getSuggestedDepartments(report: CivicReport): List<CivicDepartmentContact> =
        directoryRepository.getSuggestedDepartments(report.categoryEnum)

    fun buildFormalEmailBody(
        report: CivicReport,
        department: CivicDepartmentContact,
        senderName: String
    ): String = directoryRepository.buildFormalEmailBody(report, department, senderName)

    fun toggleUpvote() {
        if (_isBusy.value) return
        val currentlyUpvoted = hasUpvoted.value
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.toggleUpvote(reportId, currentlyUpvoted)
            _isBusy.value = false
            result.onFailure {
                _actionMessage.value = it.localizedMessage ?: "Could not update vote"
            }
        }
    }

    fun addComment(body: String, parentCommentId: String? = null, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.addComment(reportId, body, parentCommentId)
            _isBusy.value = false
            result.fold(
                onSuccess = { onSuccess() },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to post comment" }
            )
        }
    }

    fun updateStatus(newStatus: ReportStatus) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updateReportStatus(reportId, newStatus)
            _isBusy.value = false
            result.fold(
                onSuccess = {
                    _actionMessage.value = if (newStatus == ReportStatus.RESOLVED) {
                        "Marked Resolved! (+25 Impact Score)"
                    } else {
                        "Status updated to ${newStatus.label}."
                    }
                },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Could not update status" }
            )
        }
    }

    fun flagReport(currentFlagCount: Long, reason: FlagReason, details: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.flagReport(reportId, currentFlagCount, reason, details)
            _isBusy.value = false
            result.fold(
                onSuccess = { _actionMessage.value = "Thank you. Report submitted for moderation review." },
                onFailure = { _actionMessage.value = it.localizedMessage ?: "Failed to flag report" }
            )
        }
    }

    fun clearMessage() {
        _actionMessage.value = null
    }
}
