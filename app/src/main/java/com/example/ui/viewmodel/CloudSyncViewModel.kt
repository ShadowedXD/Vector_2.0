package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.AnchorPreferencesRepository
import com.example.data.remote.CloudSyncRepository
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.data.repository.StudySessionRepository
import com.example.domain.model.ShieldPreferences
import com.example.service.FocusSessionManager
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

sealed interface CloudSyncUiState {
    data object Syncing : CloudSyncUiState
    data class Synced(val sessionCount: Int) : CloudSyncUiState
    data class Error(val message: String) : CloudSyncUiState
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CloudSyncEntryPoint {
    fun cloudSyncRepository(): CloudSyncRepository
    fun preferencesRepository(): AnchorPreferencesRepository
    fun studySessionRepository(): StudySessionRepository
    fun focusSessionManager(): FocusSessionManager
}

@OptIn(FlowPreview::class)
class CloudSyncViewModel(
    private val currentUserId: String,
    private val cloudSyncRepository: CloudSyncRepository,
    private val preferencesRepository: AnchorPreferencesRepository,
    private val studySessionRepository: StudySessionRepository,
    private val focusSessionManager: FocusSessionManager
) : ViewModel() {

    private val isApplyingRemotePrefs = AtomicBoolean(false)
    private val lastSyncedRemoteSignature = MutableStateFlow<Int?>(null)

    val syncState: StateFlow<CloudSyncUiState> = combine(
        cloudSyncRepository.observePreferences(currentUserId),
        cloudSyncRepository.observeSessions(currentUserId)
    ) { remotePrefs, remoteSessions ->
        if (remotePrefs == null) {
            val localPrefs = preferencesRepository.preferencesFlow.first()
            cloudSyncRepository.syncPreferences(currentUserId, localPrefs)
        } else {
            val domainPrefs = remotePrefs.toDomainPreferences()
            val sig = syncSignature(domainPrefs)
            if (lastSyncedRemoteSignature.value != sig) {
                lastSyncedRemoteSignature.value = sig
                isApplyingRemotePrefs.set(true)
                try {
                    preferencesRepository.applyCloudPreferences(domainPrefs)
                } finally {
                    isApplyingRemotePrefs.set(false)
                }
            }
        }
        studySessionRepository.mergeRemoteSessions(remoteSessions)
        CloudSyncUiState.Synced(sessionCount = remoteSessions.size) as CloudSyncUiState
    }.catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        handleFirestoreError(rootError, OperationType.LIST, "users/$currentUserId")
        Log.w(TAG, "Cloud sync stream error", rootError)
        emit(CloudSyncUiState.Error(rootError.message ?: "Cloud sync unavailable"))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CloudSyncUiState.Syncing
    )

    init {
        viewModelScope.launch {
            studySessionRepository.syncUnsyncedLocalSessions(currentUserId)
        }

        // Push local preference edits up to Firestore (debounced, skipping remote-echo updates)
        viewModelScope.launch {
            preferencesRepository.preferencesFlow
                .debounce(400L)
                .collect { prefs ->
                    if (isApplyingRemotePrefs.get()) return@collect
                    val sig = syncSignature(prefs)
                    if (lastSyncedRemoteSignature.value == sig) return@collect
                    lastSyncedRemoteSignature.value = sig
                    cloudSyncRepository.syncPreferences(currentUserId, prefs)
                }
        }

        // Push timer runState/mode/phase/subject changes up to Firestore
        viewModelScope.launch {
            focusSessionManager.timerSnapshot
                .distinctUntilChangedBy { snap ->
                    listOf(
                        snap.mode,
                        snap.phase,
                        snap.runState,
                        snap.subjectTag,
                        snap.strictShieldEnabled
                    )
                }
                .collect { snapshot ->
                    cloudSyncRepository.syncActiveTimer(currentUserId, snapshot)
                }
        }
    }

    private fun syncSignature(prefs: ShieldPreferences): Int {
        return listOf(
            prefs.blockYouTubeShorts,
            prefs.blockYouTubeVideos,
            prefs.blockInstagramReels,
            prefs.blockFacebookReels,
            prefs.keywordFilterEnabled,
            prefs.blockAllShortsWhenFilterOff,
            prefs.blockedTopics,
            prefs.customBlockKeywords,
            prefs.customAllowKeywords,
            prefs.strictShieldEnabled,
            prefs.whitelistedPackages,
            prefs.whitelistedDomains,
            prefs.blockedDomains,
            prefs.pomodoroFocusMinutes,
            prefs.pomodoroShortBreakMinutes,
            prefs.pomodoroLongBreakMinutes,
            prefs.selectedSubjectTag,
            prefs.darkThemeEnabled
        ).hashCode()
    }

    private companion object {
        const val TAG = "CloudSyncVM"
    }
}
