package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.domain.model.FocusTimerSnapshot
import com.example.domain.model.ShieldPreferences
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CloudSyncRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        auth = Firebase.auth
    )

    private fun requireUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user access." }
        return uid
    }

    fun observePreferences(userId: String): Flow<CloudPreferencesDoc?> {
        require(userId.isNotBlank()) { "User ID must not be blank." }
        return db.collection("users")
            .document(userId)
            .collection("profile")
            .document("preferences")
            .snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(
                        CloudPreferencesDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else {
                    null
                }
            }
    }

    fun observeSessions(userId: String): Flow<List<CloudStudySessionDoc>> {
        require(userId.isNotBlank()) { "User ID must not be blank." }
        return db.collection("users")
            .document(userId)
            .collection("sessions")
            .orderBy("dateMillis", Query.Direction.DESCENDING)
            .snapshots()
            .map { querySnapshot ->
                querySnapshot.toObjects(
                    CloudStudySessionDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
    }

    suspend fun syncPreferences(userId: String, prefs: ShieldPreferences): Result<Unit> {
        val docPath = "users/$userId/profile/preferences"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users")
                .document(uid)
                .collection("profile")
                .document("preferences")

            val existingSnap = docRef.get().await()
            val blockedTopicsList = prefs.blockedTopics.map { it.name }.sorted().take(12)
            val customBlockList = prefs.customBlockKeywords.map { it.take(40) }.sorted().take(100)
            val customAllowList = prefs.customAllowKeywords.map { it.take(40) }.sorted().take(100)
            val whitelistedPkgs = prefs.whitelistedPackages.map { it.take(120) }.sorted().take(250)
            val whitelistedDoms = prefs.whitelistedDomains.map { it.take(120) }.sorted().take(250)
            val blockedDoms = prefs.blockedDomains.map { it.take(120) }.sorted().take(250)
            val safeSubject = prefs.selectedSubjectTag.trim().ifEmpty { "Deep Work" }.take(40)

            if (!existingSnap.exists()) {
                val createPayload = mapOf(
                    "userId" to uid,
                    "blockYouTubeShorts" to prefs.blockYouTubeShorts,
                    "blockYouTubeVideos" to prefs.blockYouTubeVideos,
                    "blockInstagramReels" to prefs.blockInstagramReels,
                    "blockFacebookReels" to prefs.blockFacebookReels,
                    "keywordFilterEnabled" to prefs.keywordFilterEnabled,
                    "blockAllShortsWhenFilterOff" to prefs.blockAllShortsWhenFilterOff,
                    "blockedTopics" to blockedTopicsList,
                    "customBlockKeywords" to customBlockList,
                    "customAllowKeywords" to customAllowList,
                    "strictShieldEnabled" to prefs.strictShieldEnabled,
                    "whitelistedPackages" to whitelistedPkgs,
                    "whitelistedDomains" to whitelistedDoms,
                    "blockedDomains" to blockedDoms,
                    "pomodoroFocusMinutes" to prefs.pomodoroFocusMinutes.coerceIn(5, 120).toLong(),
                    "pomodoroShortBreakMinutes" to prefs.pomodoroShortBreakMinutes.coerceIn(1, 30).toLong(),
                    "pomodoroLongBreakMinutes" to prefs.pomodoroLongBreakMinutes.coerceIn(5, 60).toLong(),
                    "selectedSubjectTag" to safeSubject,
                    "shortsBlockedCount" to prefs.shortsBlockedCount.coerceAtLeast(0).toLong(),
                    "darkThemeEnabled" to prefs.darkThemeEnabled,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf(
                    "blockYouTubeShorts" to prefs.blockYouTubeShorts,
                    "blockYouTubeVideos" to prefs.blockYouTubeVideos,
                    "blockInstagramReels" to prefs.blockInstagramReels,
                    "blockFacebookReels" to prefs.blockFacebookReels,
                    "keywordFilterEnabled" to prefs.keywordFilterEnabled,
                    "blockAllShortsWhenFilterOff" to prefs.blockAllShortsWhenFilterOff,
                    "blockedTopics" to blockedTopicsList,
                    "customBlockKeywords" to customBlockList,
                    "customAllowKeywords" to customAllowList,
                    "strictShieldEnabled" to prefs.strictShieldEnabled,
                    "whitelistedPackages" to whitelistedPkgs,
                    "whitelistedDomains" to whitelistedDoms,
                    "blockedDomains" to blockedDoms,
                    "pomodoroFocusMinutes" to prefs.pomodoroFocusMinutes.coerceIn(5, 120).toLong(),
                    "pomodoroShortBreakMinutes" to prefs.pomodoroShortBreakMinutes.coerceIn(1, 30).toLong(),
                    "pomodoroLongBreakMinutes" to prefs.pomodoroLongBreakMinutes.coerceIn(5, 60).toLong(),
                    "selectedSubjectTag" to safeSubject,
                    "shortsBlockedCount" to prefs.shortsBlockedCount.coerceAtLeast(0).toLong(),
                    "darkThemeEnabled" to prefs.darkThemeEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertSession(
        userId: String,
        docId: String,
        dateMillis: Long,
        durationMinutes: Int,
        modeType: String,
        subjectTag: String,
        completed: Boolean,
        platform: String = "ANDROID"
    ): Result<Unit> {
        val safeDocId = sanitizeDocId(docId)
        val docPath = "users/$userId/sessions/$safeDocId"
        return try {
            val uid = requireUserId(userId)
            val safeDuration = durationMinutes.coerceIn(1, 1440).toLong()
            val safeDate = dateMillis.coerceAtLeast(1L)
            val safeMode = if (modeType == "STOPWATCH") "STOPWATCH" else "POMODORO"
            val safeSubject = subjectTag.trim().ifEmpty { "Deep Work" }.take(40)
            val safePlatform = if (platform == "DESKTOP") "DESKTOP" else "ANDROID"

            val docRef = db.collection("users")
                .document(uid)
                .collection("sessions")
                .document(safeDocId)

            val existing = docRef.get().await()
            if (!existing.exists()) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "dateMillis" to safeDate,
                        "durationMinutes" to safeDuration,
                        "modeType" to safeMode,
                        "subjectTag" to safeSubject,
                        "completed" to completed,
                        "platform" to safePlatform,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "durationMinutes" to safeDuration,
                        "subjectTag" to safeSubject,
                        "completed" to completed,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteSession(userId: String, docId: String): Result<Unit> {
        val safeDocId = sanitizeDocId(docId)
        val docPath = "users/$userId/sessions/$safeDocId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users")
                .document(uid)
                .collection("sessions")
                .document(safeDocId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncActiveTimer(userId: String, snapshot: FocusTimerSnapshot): Result<Unit> {
        val docPath = "users/$userId/runtime/activeTimer"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users")
                .document(uid)
                .collection("runtime")
                .document("activeTimer")

            val safeSubject = snapshot.subjectTag.trim().ifEmpty { "Deep Work" }.take(40)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "mode" to snapshot.mode.name,
                        "phase" to snapshot.phase.name,
                        "runState" to snapshot.runState.name,
                        "remainingSeconds" to snapshot.remainingSeconds.coerceIn(0L, 86400L),
                        "elapsedSeconds" to snapshot.elapsedSeconds.coerceIn(0L, 86400L),
                        "subjectTag" to safeSubject,
                        "strictShieldEnabled" to snapshot.strictShieldEnabled,
                        "platform" to "ANDROID",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "mode" to snapshot.mode.name,
                        "phase" to snapshot.phase.name,
                        "runState" to snapshot.runState.name,
                        "remainingSeconds" to snapshot.remainingSeconds.coerceIn(0L, 86400L),
                        "elapsedSeconds" to snapshot.elapsedSeconds.coerceIn(0L, 86400L),
                        "subjectTag" to safeSubject,
                        "strictShieldEnabled" to snapshot.strictShieldEnabled,
                        "platform" to "ANDROID",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private fun sanitizeDocId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        return cleaned.ifEmpty { "doc_${System.currentTimeMillis()}" }
    }
}
