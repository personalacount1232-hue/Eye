package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PendingDraftDao
import com.example.data.local.PendingDraftEntity
import com.example.data.repository.CivicRepository
import com.example.model.CivicReport
import com.example.model.DistanceFilter
import com.example.model.FeedFilterState
import com.example.model.ReportCategory
import com.example.model.ReportSeverity
import com.example.model.ReportStatus
import com.example.model.UiState
import com.example.util.ConnectivityObserver
import com.example.util.PrivacyRedactor
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class FeedViewModel(
    private val repository: CivicRepository,
    private val draftDao: PendingDraftDao,
    connectivityObserver: ConnectivityObserver,
    private val currentUserId: String
) : ViewModel() {

    private val _filters = MutableStateFlow(FeedFilterState())
    val filters: StateFlow<FeedFilterState> = _filters.asStateFlow()

    private val _userCoordinates = MutableStateFlow<Pair<Double, Double>?>(null)
    val userCoordinates: StateFlow<Pair<Double, Double>?> = _userCoordinates.asStateFlow()

    private val _isSyncingDrafts = MutableStateFlow(false)
    val isSyncingDrafts: StateFlow<Boolean> = _isSyncingDrafts.asStateFlow()

    private val _statusBannerMessage = MutableStateFlow<String?>(null)
    val statusBannerMessage: StateFlow<String?> = _statusBannerMessage.asStateFlow()

    val isOnline: StateFlow<Boolean> = connectivityObserver.observeOnline()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val pendingDrafts: StateFlow<List<PendingDraftEntity>> = draftDao.observeDraftsForUser(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val rawReportsState: StateFlow<UiState<List<CivicReport>>> =
        repository.observePublicReports()
            .map<List<CivicReport>, UiState<List<CivicReport>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w("FeedVM", "Error observing reports", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load civic feed"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val filteredReportsState: StateFlow<UiState<List<CivicReport>>> =
        combine(rawReportsState, _filters, _userCoordinates) { raw, f, coords ->
            when (raw) {
                is UiState.Loading -> UiState.Loading
                is UiState.Error -> raw
                is UiState.Success -> {
                    val query = f.searchQuery.trim().lowercase()
                    val list = raw.data.filter { report ->
                        val matchCategory = f.category == null || report.categoryEnum == f.category
                        val matchStatus = f.status == null || report.statusEnum == f.status
                        val matchQuery = query.isEmpty() ||
                            report.headline.lowercase().contains(query) ||
                            report.description.lowercase().contains(query) ||
                            report.locationLabel.lowercase().contains(query)
                        val maxMiles = f.distanceFilter.maxMiles
                        val matchDistance = if (maxMiles == null || coords == null) {
                            true
                        } else {
                            PrivacyRedactor.distanceMiles(
                                coords.first,
                                coords.second,
                                report.latitude,
                                report.longitude
                            ) <= maxMiles
                        }
                        matchCategory && matchStatus && matchQuery && matchDistance
                    }
                    UiState.Success(list)
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    init {
        viewModelScope.launch {
            isOnline.collect { online ->
                if (online) {
                    syncPendingDraftsInternal()
                }
            }
        }
    }

    fun updateUserCoordinates(lat: Double, lon: Double) {
        _userCoordinates.value = lat to lon
    }

    fun setCategoryFilter(category: ReportCategory?) {
        _filters.update { it.copy(category = if (it.category == category) null else category) }
    }

    fun setStatusFilter(status: ReportStatus?) {
        _filters.update { it.copy(status = if (it.status == status) null else status) }
    }

    fun setDistanceFilter(distance: DistanceFilter) {
        _filters.update { it.copy(distanceFilter = distance) }
    }

    fun setSearchQuery(query: String) {
        _filters.update { it.copy(searchQuery = query) }
    }

    fun toggleMapView(showMap: Boolean) {
        _filters.update { it.copy(showMapView = showMap) }
    }

    fun clearBannerMessage() {
        _statusBannerMessage.value = null
    }

    fun syncPendingDrafts() {
        viewModelScope.launch {
            syncPendingDraftsInternal()
        }
    }

    private suspend fun syncPendingDraftsInternal() {
        if (_isSyncingDrafts.value) return
        val drafts = draftDao.getDraftsForUserOnce(currentUserId)
        if (drafts.isEmpty()) return

        _isSyncingDrafts.value = true
        var syncedCount = 0
        for (draft in drafts) {
            val result = repository.submitReport(
                headline = draft.headline,
                description = draft.description,
                category = ReportCategory.fromWire(draft.categoryWire),
                severity = ReportSeverity.fromWire(draft.severityWire),
                latitude = draft.latitude,
                longitude = draft.longitude,
                locationLabel = draft.locationLabel,
                anonymousPost = draft.anonymousPost,
                photoBase64 = draft.photoBase64,
                hadPrivacyRedaction = !draft.photoBase64.isNullOrBlank()
            )
            if (result.isSuccess) {
                draftDao.deleteDraftById(draft.localId)
                syncedCount++
            } else {
                draftDao.updateSyncError(draft.localId, result.exceptionOrNull()?.localizedMessage)
            }
        }
        _isSyncingDrafts.value = false
        if (syncedCount > 0) {
            _statusBannerMessage.value = "Synced $syncedCount offline report(s) to the community feed."
        }
    }
}
