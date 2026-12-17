package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.AnchorPreferencesRepository
import com.example.data.repository.InstalledAppsRepository
import com.example.domain.model.BlockedTopic
import com.example.domain.model.InstalledAppInfo
import com.example.domain.model.PermissionChecklistState
import com.example.domain.model.ShieldPreferences
import com.example.service.PermissionChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AppFilterMode(val label: String) {
    ALL("All"),
    ALLOWED("Allowed"),
    SUGGESTED("Study")
}

data class ShieldUiState(
    val preferences: ShieldPreferences = ShieldPreferences(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = true,
    val searchQuery: String = "",
    val filterMode: AppFilterMode = AppFilterMode.ALL,
    val permissions: PermissionChecklistState = PermissionChecklistState()
) {
    val filteredApps: List<InstalledAppInfo>
        get() = installedApps.filter { app ->
            val matchesQuery = searchQuery.isBlank() ||
                app.appName.contains(searchQuery, ignoreCase = true) ||
                app.packageName.contains(searchQuery, ignoreCase = true)
            val matchesFilter = when (filterMode) {
                AppFilterMode.ALL -> true
                AppFilterMode.ALLOWED -> app.isWhitelisted
                AppFilterMode.SUGGESTED -> app.isSuggestedStudyApp
            }
            matchesQuery && matchesFilter
        }
}

@HiltViewModel
class ShieldViewModel @Inject constructor(
    private val preferencesRepository: AnchorPreferencesRepository,
    private val installedAppsRepository: InstalledAppsRepository,
    private val permissionChecker: PermissionChecker
) : ViewModel() {

    private val searchQueryFlow = MutableStateFlow("")
    private val filterModeFlow = MutableStateFlow(AppFilterMode.ALL)
    private val installedAppsFlow = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val isLoadingAppsFlow = MutableStateFlow(true)
    private val permissionsFlow = MutableStateFlow(permissionChecker.getChecklistState())

    val uiState: StateFlow<ShieldUiState> = combine(
        preferencesRepository.preferencesFlow,
        installedAppsFlow,
        isLoadingAppsFlow,
        searchQueryFlow,
        filterModeFlow,
        permissionsFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        ShieldUiState(
            preferences = values[0] as ShieldPreferences,
            installedApps = values[1] as List<InstalledAppInfo>,
            isLoadingApps = values[2] as Boolean,
            searchQuery = values[3] as String,
            filterMode = values[4] as AppFilterMode,
            permissions = values[5] as PermissionChecklistState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ShieldUiState(permissions = permissionChecker.getChecklistState())
    )

    init {
        viewModelScope.launch {
            preferencesRepository.preferencesFlow
                .map { it.whitelistedPackages }
                .distinctUntilChanged()
                .collect { whitelisted ->
                    val apps = installedAppsRepository.loadLaunchableApps(whitelisted)
                    installedAppsFlow.value = apps
                    isLoadingAppsFlow.value = false
                }
        }
    }

    fun refreshPermissions() {
        permissionsFlow.value = permissionChecker.getChecklistState()
    }

    fun setBlockYouTubeShorts(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBlockYouTubeShorts(enabled) }
    }

    fun setBlockYouTubeVideos(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBlockYouTubeVideos(enabled) }
    }

    fun setBlockInstagramReels(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBlockInstagramReels(enabled) }
    }

    fun setBlockFacebookReels(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBlockFacebookReels(enabled) }
    }

    fun setKeywordFilterEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setKeywordFilterEnabled(enabled) }
    }

    fun setBlockAllShortsWhenFilterOff(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBlockAllShortsWhenFilterOff(enabled) }
    }

    fun toggleBlockedTopic(topic: BlockedTopic) {
        viewModelScope.launch { preferencesRepository.toggleBlockedTopic(topic) }
    }

    fun addCustomAllowKeyword(keyword: String) {
        viewModelScope.launch { preferencesRepository.addCustomAllowKeyword(keyword) }
    }

    fun removeCustomAllowKeyword(keyword: String) {
        viewModelScope.launch { preferencesRepository.removeCustomAllowKeyword(keyword) }
    }

    fun addCustomBlockKeyword(keyword: String) {
        viewModelScope.launch { preferencesRepository.addCustomBlockKeyword(keyword) }
    }

    fun removeCustomBlockKeyword(keyword: String) {
        viewModelScope.launch { preferencesRepository.removeCustomBlockKeyword(keyword) }
    }

    fun addBlockedDomain(url: String) {
        viewModelScope.launch { preferencesRepository.addBlockedDomain(url) }
    }

    fun removeBlockedDomain(domain: String) {
        viewModelScope.launch { preferencesRepository.removeBlockedDomain(domain) }
    }

    fun addWhitelistedDomain(url: String) {
        viewModelScope.launch { preferencesRepository.addWhitelistedDomain(url) }
    }

    fun removeWhitelistedDomain(domain: String) {
        viewModelScope.launch { preferencesRepository.removeWhitelistedDomain(domain) }
    }

    fun toggleAppWhitelist(packageName: String) {
        viewModelScope.launch { preferencesRepository.toggleWhitelistedPackage(packageName) }
    }

    fun updateSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    fun setFilterMode(mode: AppFilterMode) {
        filterModeFlow.value = mode
    }
}
