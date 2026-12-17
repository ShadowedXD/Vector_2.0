package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.StudySessionEntity
import com.example.data.preferences.AnchorPreferencesRepository
import com.example.data.repository.StudySessionRepository
import com.example.domain.model.AnalyticsSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AnalyticsUiState(
    val summary: AnalyticsSummary = AnalyticsSummary(),
    val sessions: List<StudySessionEntity> = emptyList(),
    val selectedSubjectFilter: String? = null,
    val shortsBlockedCount: Int = 0
) {
    val availableSubjects: List<String>
        get() = sessions.map { it.subjectTag }.distinct().sorted()

    val filteredSessions: List<StudySessionEntity>
        get() = if (selectedSubjectFilter == null) {
            sessions
        } else {
            sessions.filter { it.subjectTag == selectedSubjectFilter }
        }
}

@HiltViewModel
class AnalyticsViewModel @Inject constructor(
    private val studySessionRepository: StudySessionRepository,
    preferencesRepository: AnchorPreferencesRepository
) : ViewModel() {

    private val subjectFilterFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<AnalyticsUiState> = combine(
        studySessionRepository.allSessions,
        preferencesRepository.preferencesFlow,
        subjectFilterFlow
    ) { sessions, prefs, filter ->
        AnalyticsUiState(
            summary = studySessionRepository.computeSummary(sessions),
            sessions = sessions,
            selectedSubjectFilter = filter,
            shortsBlockedCount = prefs.shortsBlockedCount
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AnalyticsUiState()
    )

    fun setSubjectFilter(subject: String?) {
        subjectFilterFlow.value = if (subjectFilterFlow.value == subject) null else subject
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            studySessionRepository.deleteSession(sessionId)
        }
    }
}
