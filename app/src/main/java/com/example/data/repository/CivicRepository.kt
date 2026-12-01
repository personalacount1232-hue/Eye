package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.model.CivicBadgeDefinition
import com.example.model.CivicReport
import com.example.model.FlagReason
import com.example.model.FlagStatus
import com.example.model.ModerationFlag
import com.example.model.ReportCategory
import com.example.model.ReportComment
import com.example.model.ReportSeverity
import com.example.model.ReportStatus
import com.example.model.UserPrivateContact
import com.example.model.UserProfile
import com.example.util.PrivacyRedactor
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CivicRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        val ALL_BADGES = listOf(
            CivicBadgeDefinition("First Responder", "Submitted your first civic report"),
            CivicBadgeDefinition("Privacy Guardian", "Redacted faces or plates on-device"),
            CivicBadgeDefinition("Cleanup Crew", "Helped verify or resolve a neighborhood issue"),
            CivicBadgeDefinition("Civic Hero", "Reached 100+ Community Impact Score")
        )
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    suspend fun checkIsAdmin(user: FirebaseUser?): Boolean {
        val u = user ?: return false
        if (u.email == "personalacount1232@gmail.com" && u.isEmailVerified) return true
        return try {
            db.collection("admins").document(u.uid).get().await().exists()
        } catch (_: Exception) {
            false
        }
    }

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        val userPath = "users/$uid"
        return try {
            val userRef = db.collection("users").document(uid)
            val snap = userRef.get().await()
            val displayName = (user.displayName?.takeIf { it.isNotBlank() } ?: "Civic Neighbor").take(50)
            val avatarUrl = user.photoUrl?.toString()?.take(500)
            if (!snap.exists()) {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to displayName,
                    "impactScore" to 0L,
                    "reportsCount" to 0L,
                    "resolvedCount" to 0L,
                    "verifiedCount" to 0L,
                    "phoneVerified" to false,
                    "badges" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (avatarUrl != null) payload["avatarUrl"] = avatarUrl
                userRef.set(payload).await()
            }

            val contactRef = userRef.collection("private").document("contact")
            val contactSnap = contactRef.get().await()
            if (!contactSnap.exists()) {
                val contactPayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                user.email?.takeIf { it.isNotBlank() }?.let { contactPayload["email"] = it.take(200) }
                contactRef.set(contactPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userPath)
            Result.failure(e)
        }
    }

    fun observePublicReports(): Flow<List<CivicReport>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("reports")
                .whereEqualTo("hiddenByModeration", false)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CivicReport::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.LIST, "reports")
                    throw error
                }
        )
    }

    fun observeReport(reportId: String): Flow<CivicReport?> = flow {
        val uid = requireUserId()
        val path = "reports/$reportId"
        emitAll(
            db.collection("reports").document(reportId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(CivicReport::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeComments(reportId: String): Flow<List<ReportComment>> = flow {
        val uid = requireUserId()
        val path = "reports/$reportId/comments"
        emitAll(
            db.collection("reports").document(reportId).collection("comments")
                .whereEqualTo("reportId", reportId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ReportComment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeUserUpvoted(reportId: String, userId: String): Flow<Boolean> = flow {
        val uid = requireUserId()
        val path = "reports/$reportId/upvotes/$userId"
        emitAll(
            db.collection("reports").document(reportId).collection("upvotes").document(userId)
                .snapshots()
                .map { it.exists() }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observePrivateContact(userId: String): Flow<UserPrivateContact?> = flow {
        val uid = requireUserId()
        val path = "users/$userId/private/contact"
        emitAll(
            db.collection("users").document(userId).collection("private").document("contact")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserPrivateContact::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeLeaderboard(): Flow<List<UserProfile>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users")
                .whereGreaterThanOrEqualTo("impactScore", 0L)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.impactScore }
                        .take(25)
                }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.LIST, "users")
                    throw error
                }
        )
    }

    fun observeFlags(isAdmin: Boolean): Flow<List<ModerationFlag>> = flow {
        val uid = requireUserId()
        val query = if (isAdmin) {
            db.collection("flags")
        } else {
            db.collection("flags").whereEqualTo("reporterId", uid)
        }
        emitAll(
            query.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ModerationFlag::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.LIST, "flags")
                    throw error
                }
        )
    }

    suspend fun submitReport(
        headline: String,
        description: String,
        category: ReportCategory,
        severity: ReportSeverity,
        latitude: Double,
        longitude: Double,
        locationLabel: String,
        anonymousPost: Boolean,
        photoBase64: String?,
        hadPrivacyRedaction: Boolean
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val trimmedHeadline = headline.trim()
        val trimmedDesc = description.trim().take(1000)
        val trimmedLabel = locationLabel.trim().ifBlank { "Neighborhood Area" }.take(140)

        if (trimmedHeadline.length !in 3..120) {
            return Result.failure(IllegalArgumentException("Headline must be between 3 and 120 characters."))
        }
        if (category == ReportCategory.CRIME &&
            PrivacyRedactor.containsDoxxingOrVigilantismPattern("$trimmedHeadline $trimmedDesc")
        ) {
            return Result.failure(
                IllegalArgumentException("For community safety, remove personal phone numbers, addresses, or plate numbers from Crime reports.")
            )
        }
        if (photoBase64 != null && photoBase64.length > 350_000) {
            return Result.failure(IllegalArgumentException("Compressed photo exceeds maximum upload limit."))
        }

        val shouldFuzz = category == ReportCategory.CRIME
        val (finalLat, finalLon) = if (shouldFuzz) {
            PrivacyRedactor.fuzzCoordinates(latitude, longitude)
        } else {
            latitude.coerceIn(-89.9, 89.9) to longitude.coerceIn(-179.9, 179.9)
        }

        val docRef = db.collection("reports").document()
        val authorDisplay = if (anonymousPost) {
            "Anonymous Neighbor"
        } else {
            (auth.currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "Civic Neighbor").take(60)
        }

        return try {
            val payload = mutableMapOf<String, Any>(
                "authorId" to uid,
                "authorDisplayName" to authorDisplay,
                "anonymousPost" to anonymousPost,
                "headline" to trimmedHeadline,
                "description" to trimmedDesc,
                "category" to category.wireValue,
                "severity" to severity.wireValue,
                "status" to ReportStatus.OPEN.wireValue,
                "latitude" to finalLat,
                "longitude" to finalLon,
                "locationFuzzed" to shouldFuzz,
                "locationLabel" to trimmedLabel,
                "upvoteCount" to 0L,
                "commentCount" to 0L,
                "flagCount" to 0L,
                "hiddenByModeration" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!photoBase64.isNullOrBlank()) {
                payload["photoBase64"] = photoBase64
            }

            docRef.set(payload).await()
            awardUserStats(
                userId = uid,
                scoreDelta = 20L,
                reportsDelta = 1L,
                newBadges = buildList {
                    add("First Responder")
                    if (hadPrivacyRedaction) add("Privacy Guardian")
                }
            )
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun toggleUpvote(reportId: String, currentlyUpvoted: Boolean): Result<Unit> {
        val path = "reports/$reportId"
        return try {
            val uid = requireUserId()
            require(reportId.isNotBlank()) { "Report ID required" }
            val reportRef = db.collection("reports").document(reportId)
            val upvoteRef = reportRef.collection("upvotes").document(uid)

            val batch = db.batch()
            if (currentlyUpvoted) {
                batch.delete(upvoteRef)
                batch.update(
                    reportRef,
                    mapOf(
                        "upvoteCount" to FieldValue.increment(-1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    upvoteRef,
                    mapOf(
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    reportRef,
                    mapOf(
                        "upvoteCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()

            if (!currentlyUpvoted) {
                awardUserStats(userId = uid, scoreDelta = 5L, verifiedDelta = 1L)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun addComment(
        reportId: String,
        body: String,
        parentCommentId: String? = null
    ): Result<Unit> {
        val trimmed = body.trim()
        if (trimmed.isEmpty() || trimmed.length > 500) {
            return Result.failure(IllegalArgumentException("Comment must be 1 to 500 characters."))
        }
        val path = "reports/$reportId/comments"
        return try {
            val uid = requireUserId()
            val reportRef = db.collection("reports").document(reportId)
            val commentRef = reportRef.collection("comments").document()
            val authorName = (auth.currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "Civic Neighbor").take(60)

            val payload = mutableMapOf<String, Any>(
                "reportId" to reportId,
                "authorId" to uid,
                "authorName" to authorName,
                "body" to trimmed,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (!parentCommentId.isNullOrBlank()) {
                payload["parentCommentId"] = parentCommentId
            }

            val batch = db.batch()
            batch.set(commentRef, payload)
            batch.update(
                reportRef,
                mapOf(
                    "commentCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            awardUserStats(userId = uid, scoreDelta = 5L)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateReportStatus(reportId: String, newStatus: ReportStatus): Result<Unit> {
        val path = "reports/$reportId"
        return try {
            val uid = requireUserId()
            db.collection("reports").document(reportId)
                .update(
                    mapOf(
                        "status" to newStatus.wireValue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            if (newStatus == ReportStatus.RESOLVED) {
                awardUserStats(
                    userId = uid,
                    scoreDelta = 25L,
                    resolvedDelta = 1L,
                    newBadges = listOf("Cleanup Crew")
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun flagReport(
        reportId: String,
        currentFlagCount: Long,
        reason: FlagReason,
        details: String
    ): Result<Unit> {
        val flagRef = db.collection("flags").document()
        return try {
            val uid = requireUserId()
            val trimmedDetails = details.trim().take(500)
            val newFlagCount = currentFlagCount + 1L
            val autoHide = newFlagCount >= 3L

            val batch = db.batch()
            batch.set(
                flagRef,
                mapOf(
                    "reportId" to reportId,
                    "reporterId" to uid,
                    "reason" to reason.wireValue,
                    "details" to trimmedDetails,
                    "status" to FlagStatus.PENDING.wireValue,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("reports").document(reportId),
                mapOf(
                    "flagCount" to FieldValue.increment(1L),
                    "hiddenByModeration" to autoHide,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, flagRef.path)
            Result.failure(e)
        }
    }

    suspend fun reviewFlag(flagId: String, reportId: String, removeReport: Boolean): Result<Unit> {
        val flagRef = db.collection("flags").document(flagId)
        return try {
            requireUserId()
            val nextStatus = if (removeReport) FlagStatus.REVIEWED_REMOVED else FlagStatus.REVIEWED_KEPT
            val batch = db.batch()
            batch.update(
                flagRef,
                mapOf(
                    "status" to nextStatus.wireValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("reports").document(reportId),
                mapOf(
                    "hiddenByModeration" to removeReport,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, flagRef.path)
            Result.failure(e)
        }
    }

    suspend fun updatePhoneAndCity(phoneNumber: String, preferredCity: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanPhone = phoneNumber.trim().take(30)
        val cleanCity = preferredCity.trim().take(100)
        val contactRef = db.collection("users").document(uid).collection("private").document("contact")
        val userRef = db.collection("users").document(uid)
        return try {
            val contactUpdates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanPhone.isNotBlank()) contactUpdates["phoneNumber"] = cleanPhone
            if (cleanCity.isNotBlank()) contactUpdates["preferredCity"] = cleanCity

            contactRef.update(contactUpdates).await()
            if (cleanPhone.length >= 7) {
                userRef.update(
                    mapOf(
                        "phoneVerified" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, contactRef.path)
            Result.failure(e)
        }
    }

    private suspend fun awardUserStats(
        userId: String,
        scoreDelta: Long = 0L,
        reportsDelta: Long = 0L,
        resolvedDelta: Long = 0L,
        verifiedDelta: Long = 0L,
        newBadges: List<String> = emptyList()
    ) {
        try {
            val userRef = db.collection("users").document(userId)
            val snap = userRef.get().await()
            if (!snap.exists()) return
            val existingScore = snap.getLong("impactScore") ?: 0L
            val existingBadges = (snap.get("badges") as? List<*>)
                ?.filterIsInstance<String>()
                ?.toMutableSet()
                ?: mutableSetOf()
            existingBadges.addAll(newBadges)
            val projectedScore = existingScore + scoreDelta
            if (projectedScore >= 100L) {
                existingBadges.add("Civic Hero")
            }

            val updates = mutableMapOf<String, Any>(
                "badges" to existingBadges.take(20),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (scoreDelta != 0L) updates["impactScore"] = FieldValue.increment(scoreDelta)
            if (reportsDelta != 0L) updates["reportsCount"] = FieldValue.increment(reportsDelta)
            if (resolvedDelta != 0L) updates["resolvedCount"] = FieldValue.increment(resolvedDelta)
            if (verifiedDelta != 0L) updates["verifiedCount"] = FieldValue.increment(verifiedDelta)

            userRef.update(updates).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId")
        }
    }

    private fun handleStreamError(
        error: Throwable,
        uid: String,
        opType: OperationType,
        path: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, opType, path)
        }
    }
}
