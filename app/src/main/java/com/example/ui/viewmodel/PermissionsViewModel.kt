package com.example.ui.viewmodel

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.AnchorPreferencesRepository
import com.example.domain.model.PermissionChecklistState
import com.example.service.PermissionChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PermissionsUiState(
    val checklist: PermissionChecklistState = PermissionChecklistState(),
    val onboardingDismissed: Boolean = false
)

@HiltViewModel
class PermissionsViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val preferencesRepository: AnchorPreferencesRepository
) : ViewModel() {

    private val checklistFlow = MutableStateFlow(permissionChecker.getChecklistState())

    val uiState: StateFlow<PermissionsUiState> = combine(
        checklistFlow,
        preferencesRepository.preferencesFlow
    ) { checklist, prefs ->
        PermissionsUiState(
            checklist = checklist,
            onboardingDismissed = prefs.onboardingDismissed
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PermissionsUiState(checklist = permissionChecker.getChecklistState())
    )

    fun refresh() {
        checklistFlow.value = permissionChecker.getChecklistState()
    }

    fun dismissOnboarding() {
        viewModelScope.launch {
            preferencesRepository.setOnboardingDismissed(true)
        }
    }

    fun accessibilityIntent(): Intent = permissionChecker.createAccessibilitySettingsIntent()
    fun usageAccessIntent(): Intent = permissionChecker.createUsageAccessSettingsIntent()
    fun overlayIntent(): Intent = permissionChecker.createOverlaySettingsIntent()
}
