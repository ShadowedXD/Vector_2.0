package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.AnchorPreferencesRepository
import com.example.domain.model.BlockedFeedAlert
import com.example.domain.model.FocusTimerSnapshot
import com.example.domain.model.PermissionChecklistState
import com.example.domain.model.ShieldPreferences
import com.example.domain.model.TimerMode
import com.example.service.FocusSessionManager
import com.example.service.FocusTimerService
import com.example.service.PermissionChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FocusUiState(
    val timer: FocusTimerSnapshot = FocusTimerSnapshot(),
    val preferences: ShieldPreferences = ShieldPreferences(),
    val permissions: PermissionChecklistState = PermissionChecklistState()
)

@HiltViewModel
class FocusViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val focusSessionManager: FocusSessionManager,
    private val preferencesRepository: AnchorPreferencesRepository,
    private val permissionChecker: PermissionChecker
) : ViewModel() {

    private val permissionsFlow = MutableStateFlow(permissionChecker.getChecklistState())

    val blockedFeedAlerts: SharedFlow<BlockedFeedAlert> = focusSessionManager.blockedFeedAlerts

    val uiState: StateFlow<FocusUiState> = combine(
        focusSessionManager.timerSnapshot,
        preferencesRepository.preferencesFlow,
        permissionsFlow
    ) { timer, prefs, perms ->
        FocusUiState(
            timer = timer,
            preferences = prefs,
            permissions = perms
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FocusUiState(permissions = permissionChecker.getChecklistState())
    )

    fun refreshPermissions() {
        permissionsFlow.value = permissionChecker.getChecklistState()
    }

    fun selectMode(mode: TimerMode) {
        focusSessionManager.selectMode(mode)
    }

    fun startFocus() {
        FocusTimerService.dispatchAction(context, FocusTimerService.ACTION_START)
    }

    fun pauseFocus() {
        FocusTimerService.dispatchAction(context, FocusTimerService.ACTION_PAUSE)
    }

    fun resumeFocus() {
        FocusTimerService.dispatchAction(context, FocusTimerService.ACTION_RESUME)
    }

    fun finishAndSave() {
        FocusTimerService.dispatchAction(context, FocusTimerService.ACTION_STOP_AND_SAVE)
    }

    fun resetTimer() {
        FocusTimerService.dispatchAction(context, FocusTimerService.ACTION_RESET)
    }

    fun skipBreak() {
        FocusTimerService.dispatchAction(context, FocusTimerService.ACTION_SKIP_BREAK)
    }

    fun selectSubject(tag: String) {
        viewModelScope.launch {
            preferencesRepository.setSelectedSubjectTag(tag)
        }
    }

    fun toggleStrictShield(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setStrictShieldEnabled(enabled)
        }
    }

    fun updatePomodoroDurations(focusMin: Int, shortBreakMin: Int, longBreakMin: Int) {
        viewModelScope.launch {
            preferencesRepository.updatePomodoroDurations(focusMin, shortBreakMin, longBreakMin)
        }
    }

    fun toggleDarkTheme(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDarkThemeEnabled(enabled)
        }
    }
}
