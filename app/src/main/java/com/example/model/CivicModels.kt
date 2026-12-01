package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ReportCategory(val wireValue: String, val label: String) {
    SANITATION("sanitation", "Sanitation"),
    INFRASTRUCTURE("infrastructure", "Infrastructure"),
    LIGHTING("lighting", "Streetlight"),
    GRAFFITI("graffiti", "Graffiti"),
    CRIME("crime", "Crime & Safety"),
    OTHER("other", "Other");

    companion object {
        fun fromWire(raw: String?): ReportCategory =
            entries.firstOrNull { it.wireValue == raw } ?: OTHER
    }
}

enum class ReportSeverity(val wireValue: String, val label: String) {
    LOW("low", "Low"),
    MEDIUM("medium", "Medium"),
    HIGH("high", "High");

    companion object {
        fun fromWire(raw: String?): ReportSeverity =
            entries.firstOrNull { it.wireValue == raw } ?: MEDIUM
    }
}

enum class ReportStatus(val wireValue: String, val label: String) {
    OPEN("open", "Needs Action"),
    IN_PROGRESS("in_progress", "In Progress"),
    RESOLVED("resolved", "Resolved");

    companion object {
        fun fromWire(raw: String?): ReportStatus =
            entries.firstOrNull { it.wireValue == raw } ?: OPEN
    }
}

enum class FlagReason(val wireValue: String, val label: String) {
    SPAM("spam", "Spam or Duplicate"),
    DOXXING_PII("doxxing_pii", "Doxxing / Personal Info"),
    VIGILANTISM("vigilantism", "Vigilantism / Accusation"),
    GRAPHIC_CONTENT("graphic_content", "Graphic or Unsafe Content"),
    MISINFORMATION("misinformation", "False or Misleading");

    companion object {
        fun fromWire(raw: String?): FlagReason =
            entries.firstOrNull { it.wireValue == raw } ?: SPAM
    }
}

enum class FlagStatus(val wireValue: String, val label: String) {
    PENDING("pending", "Pending Review"),
    REVIEWED_KEPT("reviewed_kept", "Kept"),
    REVIEWED_REMOVED("reviewed_removed", "Removed");

    companion object {
        fun fromWire(raw: String?): FlagStatus =
            entries.firstOrNull { it.wireValue == raw } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val avatarUrl: String? = null,
    val impactScore: Long = 0L,
    val reportsCount: Long = 0L,
    val resolvedCount: Long = 0L,
    val verifiedCount: Long = 0L,
    val phoneVerified: Boolean = false,
    val badges: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserPrivateContact(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String? = null,
    val phoneNumber: String? = null,
    val preferredCity: String? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CivicReport(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorDisplayName: String = "",
    val anonymousPost: Boolean = false,
    val headline: String = "",
    val description: String = "",
    val category: String = ReportCategory.OTHER.wireValue,
    val severity: String = ReportSeverity.MEDIUM.wireValue,
    val status: String = ReportStatus.OPEN.wireValue,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val locationFuzzed: Boolean = false,
    val locationLabel: String = "",
    val photoBase64: String? = null,
    val upvoteCount: Long = 0L,
    val commentCount: Long = 0L,
    val flagCount: Long = 0L,
    val hiddenByModeration: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val categoryEnum: ReportCategory get() = ReportCategory.fromWire(category)
    val severityEnum: ReportSeverity get() = ReportSeverity.fromWire(severity)
    val statusEnum: ReportStatus get() = ReportStatus.fromWire(status)
}

@Keep
@IgnoreExtraProperties
data class ReportComment(
    @DocumentId val id: String = "",
    val reportId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val parentCommentId: String? = null,
    val body: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ModerationFlag(
    @DocumentId val id: String = "",
    val reportId: String = "",
    val reporterId: String = "",
    val reason: String = FlagReason.SPAM.wireValue,
    val details: String = "",
    val status: String = FlagStatus.PENDING.wireValue,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val reasonEnum: FlagReason get() = FlagReason.fromWire(reason)
    val statusEnum: FlagStatus get() = FlagStatus.fromWire(status)
}

data class RedactionBox(
    val id: String,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float,
    val label: String,
    val enabled: Boolean = true
)

data class CivicDepartmentContact(
    val id: String,
    val departmentName: String,
    val jurisdiction: String,
    val email: String,
    val phone: String,
    val categories: List<ReportCategory>,
    val escalationNote: String
)

data class CivicBadgeDefinition(
    val title: String,
    val subtitle: String
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class DistanceFilter(val label: String, val maxMiles: Double?) {
    ALL("Citywide", null),
    ONE_MILE("Within 1 mi", 1.0),
    FIVE_MILES("Within 5 mi", 5.0)
}

data class FeedFilterState(
    val category: ReportCategory? = null,
    val status: ReportStatus? = null,
    val distanceFilter: DistanceFilter = DistanceFilter.ALL,
    val searchQuery: String = "",
    val showMapView: Boolean = false
)
