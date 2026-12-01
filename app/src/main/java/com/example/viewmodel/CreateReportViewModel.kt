package com.example.viewmodel

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PendingDraftDao
import com.example.data.local.PendingDraftEntity
import com.example.data.repository.CivicRepository
import com.example.model.RedactionBox
import com.example.model.ReportCategory
import com.example.model.ReportSeverity
import com.example.util.ConnectivityObserver
import com.example.util.PrivacyRedactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class CreateReportUiState(
    val sourceBitmap: Bitmap? = null,
    val redactionBoxes: List<RedactionBox> = emptyList(),
    val isScanningPrivacy: Boolean = false,
    val headline: String = "",
    val description: String = "",
    val category: ReportCategory = ReportCategory.SANITATION,
    val severity: ReportSeverity = ReportSeverity.MEDIUM,
    val latitude: Double = 37.7749,
    val longitude: Double = -122.4194,
    val locationLabel: String = "Current Neighborhood",
    val hasGpsFix: Boolean = false,
    val anonymousPost: Boolean = false,
    val crimeSafetyConfirmed: Boolean = false,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val completedReportId: String? = null,
    val savedOffline: Boolean = false
)

class CreateReportViewModel(
    private val repository: CivicRepository,
    private val draftDao: PendingDraftDao,
    private val connectivityObserver: ConnectivityObserver,
    private val currentUserId: String
) : ViewModel() {

    private val _uiState = MutableStateFlow(CreateReportUiState())
    val uiState: StateFlow<CreateReportUiState> = _uiState.asStateFlow()

    fun setCapturedBitmap(bitmap: Bitmap) {
        _uiState.update {
            it.copy(
                sourceBitmap = bitmap,
                redactionBoxes = emptyList(),
                isScanningPrivacy = true,
                errorMessage = null
            )
        }
        viewModelScope.launch {
            val detected = PrivacyRedactor.detectSensitiveRegions(bitmap)
            _uiState.update {
                it.copy(
                    redactionBoxes = detected,
                    isScanningPrivacy = false
                )
            }
        }
    }

    fun toggleRedactionBox(id: String) {
        _uiState.update { state ->
            state.copy(
                redactionBoxes = state.redactionBoxes.map { box ->
                    if (box.id == id) box.copy(enabled = !box.enabled) else box
                }
            )
        }
    }

    fun addManualRedactionBox(normX: Float, normY: Float) {
        val halfW = 0.09f
        val halfH = 0.06f
        val box = RedactionBox(
            id = "manual_${UUID.randomUUID().toString().take(6)}",
            leftNorm = (normX - halfW).coerceIn(0f, 0.85f),
            topNorm = (normY - halfH).coerceIn(0f, 0.88f),
            rightNorm = (normX + halfW).coerceIn(0.15f, 1f),
            bottomNorm = (normY + halfH).coerceIn(0.12f, 1f),
            label = "Manual Blur",
            enabled = true
        )
        _uiState.update { it.copy(redactionBoxes = it.redactionBoxes + box) }
    }

    fun clearLastManualBox() {
        _uiState.update { state ->
            val lastManual = state.redactionBoxes.lastOrNull { it.label == "Manual Blur" }
            if (lastManual != null) {
                state.copy(redactionBoxes = state.redactionBoxes - lastManual)
            } else {
                state
            }
        }
    }

    fun updateHeadline(value: String) {
        _uiState.update { it.copy(headline = value.take(120), errorMessage = null) }
    }

    fun updateDescription(value: String) {
        _uiState.update { it.copy(description = value.take(1000), errorMessage = null) }
    }

    fun updateCategory(category: ReportCategory) {
        _uiState.update {
            it.copy(
                category = category,
                crimeSafetyConfirmed = if (category != ReportCategory.CRIME) false else it.crimeSafetyConfirmed,
                errorMessage = null
            )
        }
    }

    fun updateSeverity(severity: ReportSeverity) {
        _uiState.update { it.copy(severity = severity) }
    }

    fun updateLocation(lat: Double, lon: Double, label: String, isGpsFix: Boolean = true) {
        _uiState.update {
            it.copy(
                latitude = lat,
                longitude = lon,
                locationLabel = label.take(140),
                hasGpsFix = isGpsFix
            )
        }
    }

    fun updateLocationLabel(label: String) {
        _uiState.update { it.copy(locationLabel = label.take(140)) }
    }

    fun toggleAnonymous(anonymous: Boolean) {
        _uiState.update { it.copy(anonymousPost = anonymous) }
    }

    fun setCrimeSafetyConfirmed(confirmed: Boolean) {
        _uiState.update { it.copy(crimeSafetyConfirmed = confirmed, errorMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun resetCompletion() {
        _uiState.value = CreateReportUiState()
    }

    fun submit(forceOfflineDraft: Boolean = false) {
        val s = _uiState.value
        val trimmedHeadline = s.headline.trim()
        if (trimmedHeadline.length < 3) {
            _uiState.update { it.copy(errorMessage = "Please enter a headline (at least 3 characters).") }
            return
        }
        if (s.category == ReportCategory.CRIME && !s.crimeSafetyConfirmed) {
            _uiState.update {
                it.copy(errorMessage = "Please confirm the non-emergency & anti-vigilantism safety notice before submitting a Crime report.")
            }
            return
        }
        if (s.category == ReportCategory.CRIME &&
            PrivacyRedactor.containsDoxxingOrVigilantismPattern("$trimmedHeadline ${s.description}")
        ) {
            _uiState.update {
                it.copy(errorMessage = "Remove phone numbers, home addresses, or license plate text to prevent doxxing.")
            }
            return
        }

        _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }

        viewModelScope.launch {
            val photoBase64 = s.sourceBitmap?.let { bmp ->
                val redacted = PrivacyRedactor.renderRedactedBitmap(bmp, s.redactionBoxes)
                PrivacyRedactor.encodeToBase64Jpeg(redacted)
            }
            val hadRedaction = s.redactionBoxes.any { it.enabled }

            val shouldQueueOffline = forceOfflineDraft || !connectivityObserver.isCurrentlyOnline()
            if (shouldQueueOffline) {
                draftDao.insertDraft(
                    PendingDraftEntity(
                        authorId = currentUserId,
                        headline = trimmedHeadline,
                        description = s.description.trim(),
                        categoryWire = s.category.wireValue,
                        severityWire = s.severity.wireValue,
                        latitude = s.latitude,
                        longitude = s.longitude,
                        locationLabel = s.locationLabel.ifBlank { "Neighborhood Area" },
                        anonymousPost = s.anonymousPost,
                        photoBase64 = photoBase64
                    )
                )
                _uiState.update { it.copy(isSubmitting = false, savedOffline = true) }
                return@launch
            }

            val result = repository.submitReport(
                headline = trimmedHeadline,
                description = s.description,
                category = s.category,
                severity = s.severity,
                latitude = s.latitude,
                longitude = s.longitude,
                locationLabel = s.locationLabel,
                anonymousPost = s.anonymousPost,
                photoBase64 = photoBase64,
                hadPrivacyRedaction = hadRedaction
            )

            result.fold(
                onSuccess = { id ->
                    _uiState.update { it.copy(isSubmitting = false, completedReportId = id) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = err.localizedMessage ?: "Failed to publish report."
                        )
                    }
                }
            )
        }
    }
}
