package com.example.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.example.domain.model.BlockedTopic
import com.example.domain.model.ShieldPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AnchorPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {

    private object Keys {
        val BLOCK_YOUTUBE_SHORTS = booleanPreferencesKey("block_youtube_shorts")
        val BLOCK_YOUTUBE_VIDEOS = booleanPreferencesKey("block_youtube_videos")
        val BLOCK_INSTAGRAM_REELS = booleanPreferencesKey("block_instagram_reels")
        val BLOCK_FACEBOOK_REELS = booleanPreferencesKey("block_facebook_reels")
        val KEYWORD_FILTER_ENABLED = booleanPreferencesKey("keyword_filter_enabled")
        val BLOCK_ALL_SHORTS_WHEN_FILTER_OFF = booleanPreferencesKey("block_all_shorts_when_filter_off")
        val BLOCKED_TOPICS = stringSetPreferencesKey("blocked_topics")
        val CUSTOM_BLOCK_KEYWORDS = stringSetPreferencesKey("custom_block_keywords_v2")
        val CUSTOM_ALLOW_KEYWORDS = stringSetPreferencesKey("custom_allow_keywords_v2")
        val STRICT_SHIELD_ENABLED = booleanPreferencesKey("strict_shield_enabled")
        val WHITELISTED_PACKAGES = stringSetPreferencesKey("whitelisted_packages")
        val WHITELISTED_DOMAINS = stringSetPreferencesKey("whitelisted_domains")
        val BLOCKED_DOMAINS = stringSetPreferencesKey("blocked_domains")
        val POMODORO_FOCUS_MINUTES = intPreferencesKey("pomodoro_focus_minutes")
        val POMODORO_SHORT_BREAK_MINUTES = intPreferencesKey("pomodoro_short_break_minutes")
        val POMODORO_LONG_BREAK_MINUTES = intPreferencesKey("pomodoro_long_break_minutes")
        val SELECTED_SUBJECT_TAG = stringPreferencesKey("selected_subject_tag")
        val ONBOARDING_DISMISSED = booleanPreferencesKey("onboarding_dismissed")
        val SHORTS_BLOCKED_COUNT = intPreferencesKey("shorts_blocked_count")
        val DARK_THEME_ENABLED = booleanPreferencesKey("dark_theme_enabled")
    }

    val preferencesFlow: Flow<ShieldPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val storedTopics = prefs[Keys.BLOCKED_TOPICS]
            val parsedTopics = if (storedTopics == null) {
                BlockedTopic.DEFAULT_BLOCKED
            } else {
                storedTopics.mapNotNull { name ->
                    runCatching { BlockedTopic.valueOf(name) }.getOrNull()
                }.toSet()
            }

            ShieldPreferences(
                blockYouTubeShorts = prefs[Keys.BLOCK_YOUTUBE_SHORTS] ?: true,
                blockYouTubeVideos = prefs[Keys.BLOCK_YOUTUBE_VIDEOS] ?: true,
                blockInstagramReels = prefs[Keys.BLOCK_INSTAGRAM_REELS] ?: true,
                blockFacebookReels = prefs[Keys.BLOCK_FACEBOOK_REELS] ?: true,
                keywordFilterEnabled = prefs[Keys.KEYWORD_FILTER_ENABLED] ?: true,
                blockAllShortsWhenFilterOff = prefs[Keys.BLOCK_ALL_SHORTS_WHEN_FILTER_OFF] ?: false,
                blockedTopics = parsedTopics,
                customBlockKeywords = prefs[Keys.CUSTOM_BLOCK_KEYWORDS] ?: emptySet(),
                customAllowKeywords = prefs[Keys.CUSTOM_ALLOW_KEYWORDS]
                    ?: setOf("tutorial", "lecture", "course", "study"),
                strictShieldEnabled = prefs[Keys.STRICT_SHIELD_ENABLED] ?: true,
                whitelistedPackages = prefs[Keys.WHITELISTED_PACKAGES] ?: DEFAULT_STUDY_PACKAGES,
                whitelistedDomains = prefs[Keys.WHITELISTED_DOMAINS] ?: ShieldPreferences.DEFAULT_WHITELISTED_DOMAINS,
                blockedDomains = prefs[Keys.BLOCKED_DOMAINS] ?: ShieldPreferences.DEFAULT_BLOCKED_DOMAINS,
                pomodoroFocusMinutes = (prefs[Keys.POMODORO_FOCUS_MINUTES] ?: 25).coerceIn(5, 120),
                pomodoroShortBreakMinutes = (prefs[Keys.POMODORO_SHORT_BREAK_MINUTES] ?: 5).coerceIn(1, 30),
                pomodoroLongBreakMinutes = (prefs[Keys.POMODORO_LONG_BREAK_MINUTES] ?: 15).coerceIn(5, 60),
                selectedSubjectTag = prefs[Keys.SELECTED_SUBJECT_TAG] ?: "Deep Work",
                onboardingDismissed = prefs[Keys.ONBOARDING_DISMISSED] ?: false,
                shortsBlockedCount = prefs[Keys.SHORTS_BLOCKED_COUNT] ?: 0,
                darkThemeEnabled = prefs[Keys.DARK_THEME_ENABLED] ?: true
            )
        }

    suspend fun setBlockYouTubeShorts(enabled: Boolean) {
        dataStore.edit { it[Keys.BLOCK_YOUTUBE_SHORTS] = enabled }
    }

    suspend fun setBlockYouTubeVideos(enabled: Boolean) {
        dataStore.edit { it[Keys.BLOCK_YOUTUBE_VIDEOS] = enabled }
    }

    suspend fun setBlockInstagramReels(enabled: Boolean) {
        dataStore.edit { it[Keys.BLOCK_INSTAGRAM_REELS] = enabled }
    }

    suspend fun setBlockFacebookReels(enabled: Boolean) {
        dataStore.edit { it[Keys.BLOCK_FACEBOOK_REELS] = enabled }
    }

    suspend fun setKeywordFilterEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.KEYWORD_FILTER_ENABLED] = enabled }
    }

    suspend fun setBlockAllShortsWhenFilterOff(enabled: Boolean) {
        dataStore.edit { it[Keys.BLOCK_ALL_SHORTS_WHEN_FILTER_OFF] = enabled }
    }

    suspend fun toggleBlockedTopic(topic: BlockedTopic) {
        dataStore.edit { prefs ->
            val currentNames = prefs[Keys.BLOCKED_TOPICS]
                ?: BlockedTopic.DEFAULT_BLOCKED.map { it.name }.toSet()
            val updated = currentNames.toMutableSet()
            if (updated.contains(topic.name)) {
                updated.remove(topic.name)
            } else {
                updated.add(topic.name)
            }
            prefs[Keys.BLOCKED_TOPICS] = updated
        }
    }

    suspend fun addCustomBlockKeyword(keyword: String) {
        val normalized = keyword.trim().lowercase()
        if (normalized.isEmpty()) return
        dataStore.edit { prefs ->
            val current = (prefs[Keys.CUSTOM_BLOCK_KEYWORDS] ?: emptySet()).toMutableSet()
            current.add(normalized)
            prefs[Keys.CUSTOM_BLOCK_KEYWORDS] = current
        }
    }

    suspend fun removeCustomBlockKeyword(keyword: String) {
        dataStore.edit { prefs ->
            val current = (prefs[Keys.CUSTOM_BLOCK_KEYWORDS] ?: emptySet()).toMutableSet()
            current.remove(keyword)
            prefs[Keys.CUSTOM_BLOCK_KEYWORDS] = current
        }
    }

    suspend fun addCustomAllowKeyword(keyword: String) {
        val normalized = keyword.trim().lowercase()
        if (normalized.isEmpty()) return
        dataStore.edit { prefs ->
            val current = (prefs[Keys.CUSTOM_ALLOW_KEYWORDS]
                ?: setOf("tutorial", "lecture", "course", "study")).toMutableSet()
            current.add(normalized)
            prefs[Keys.CUSTOM_ALLOW_KEYWORDS] = current
        }
    }

    suspend fun removeCustomAllowKeyword(keyword: String) {
        dataStore.edit { prefs ->
            val current = (prefs[Keys.CUSTOM_ALLOW_KEYWORDS]
                ?: setOf("tutorial", "lecture", "course", "study")).toMutableSet()
            current.remove(keyword)
            prefs[Keys.CUSTOM_ALLOW_KEYWORDS] = current
        }
    }

    suspend fun setStrictShieldEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.STRICT_SHIELD_ENABLED] = enabled }
    }

    suspend fun toggleWhitelistedPackage(packageName: String) {
        dataStore.edit { prefs ->
            val current = (prefs[Keys.WHITELISTED_PACKAGES] ?: DEFAULT_STUDY_PACKAGES).toMutableSet()
            if (current.contains(packageName)) {
                current.remove(packageName)
            } else {
                current.add(packageName)
            }
            prefs[Keys.WHITELISTED_PACKAGES] = current
        }
    }

    suspend fun updatePomodoroDurations(focusMinutes: Int, shortBreakMinutes: Int, longBreakMinutes: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.POMODORO_FOCUS_MINUTES] = focusMinutes.coerceIn(5, 120)
            prefs[Keys.POMODORO_SHORT_BREAK_MINUTES] = shortBreakMinutes.coerceIn(1, 30)
            prefs[Keys.POMODORO_LONG_BREAK_MINUTES] = longBreakMinutes.coerceIn(5, 60)
        }
    }

    suspend fun setSelectedSubjectTag(tag: String) {
        dataStore.edit { it[Keys.SELECTED_SUBJECT_TAG] = tag }
    }

    suspend fun setOnboardingDismissed(dismissed: Boolean) {
        dataStore.edit { it[Keys.ONBOARDING_DISMISSED] = dismissed }
    }

    suspend fun incrementShortsBlockedCount() {
        dataStore.edit { prefs ->
            prefs[Keys.SHORTS_BLOCKED_COUNT] = (prefs[Keys.SHORTS_BLOCKED_COUNT] ?: 0) + 1
        }
    }

    suspend fun setDarkThemeEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.DARK_THEME_ENABLED] = enabled }
    }

    suspend fun addBlockedDomain(rawUrl: String) {
        val domain = normalizeDomain(rawUrl) ?: return
        dataStore.edit { prefs ->
            val current = (prefs[Keys.BLOCKED_DOMAINS] ?: ShieldPreferences.DEFAULT_BLOCKED_DOMAINS).toMutableSet()
            current.add(domain)
            prefs[Keys.BLOCKED_DOMAINS] = current
        }
    }

    suspend fun removeBlockedDomain(domain: String) {
        dataStore.edit { prefs ->
            val current = (prefs[Keys.BLOCKED_DOMAINS] ?: ShieldPreferences.DEFAULT_BLOCKED_DOMAINS).toMutableSet()
            current.remove(domain)
            prefs[Keys.BLOCKED_DOMAINS] = current
        }
    }

    suspend fun addWhitelistedDomain(rawUrl: String) {
        val domain = normalizeDomain(rawUrl) ?: return
        dataStore.edit { prefs ->
            val current = (prefs[Keys.WHITELISTED_DOMAINS] ?: ShieldPreferences.DEFAULT_WHITELISTED_DOMAINS).toMutableSet()
            current.add(domain)
            prefs[Keys.WHITELISTED_DOMAINS] = current
        }
    }

    suspend fun removeWhitelistedDomain(domain: String) {
        dataStore.edit { prefs ->
            val current = (prefs[Keys.WHITELISTED_DOMAINS] ?: ShieldPreferences.DEFAULT_WHITELISTED_DOMAINS).toMutableSet()
            current.remove(domain)
            prefs[Keys.WHITELISTED_DOMAINS] = current
        }
    }

    suspend fun applyCloudPreferences(remote: ShieldPreferences) {
        dataStore.edit { prefs ->
            prefs[Keys.BLOCK_YOUTUBE_SHORTS] = remote.blockYouTubeShorts
            prefs[Keys.BLOCK_YOUTUBE_VIDEOS] = remote.blockYouTubeVideos
            prefs[Keys.BLOCK_INSTAGRAM_REELS] = remote.blockInstagramReels
            prefs[Keys.BLOCK_FACEBOOK_REELS] = remote.blockFacebookReels
            prefs[Keys.KEYWORD_FILTER_ENABLED] = remote.keywordFilterEnabled
            prefs[Keys.BLOCK_ALL_SHORTS_WHEN_FILTER_OFF] = remote.blockAllShortsWhenFilterOff
            prefs[Keys.BLOCKED_TOPICS] = remote.blockedTopics.map { it.name }.toSet()
            prefs[Keys.CUSTOM_BLOCK_KEYWORDS] = remote.customBlockKeywords
            prefs[Keys.CUSTOM_ALLOW_KEYWORDS] = remote.customAllowKeywords
            prefs[Keys.STRICT_SHIELD_ENABLED] = remote.strictShieldEnabled
            prefs[Keys.WHITELISTED_PACKAGES] = remote.whitelistedPackages
            prefs[Keys.WHITELISTED_DOMAINS] = remote.whitelistedDomains
            prefs[Keys.BLOCKED_DOMAINS] = remote.blockedDomains
            prefs[Keys.POMODORO_FOCUS_MINUTES] = remote.pomodoroFocusMinutes.coerceIn(5, 120)
            prefs[Keys.POMODORO_SHORT_BREAK_MINUTES] = remote.pomodoroShortBreakMinutes.coerceIn(1, 30)
            prefs[Keys.POMODORO_LONG_BREAK_MINUTES] = remote.pomodoroLongBreakMinutes.coerceIn(5, 60)
            prefs[Keys.SELECTED_SUBJECT_TAG] = remote.selectedSubjectTag.ifBlank { "Deep Work" }.take(40)
            val currentCount = prefs[Keys.SHORTS_BLOCKED_COUNT] ?: 0
            prefs[Keys.SHORTS_BLOCKED_COUNT] = maxOf(currentCount, remote.shortsBlockedCount)
            prefs[Keys.DARK_THEME_ENABLED] = remote.darkThemeEnabled
        }
    }

    private fun normalizeDomain(raw: String): String? {
        val cleaned = raw.trim()
            .lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .substringBefore('/')
            .substringBefore('?')
            .trim()
        return if (cleaned.length in 3..120 && cleaned.contains('.')) cleaned else null
    }

    companion object {
        val DEFAULT_STUDY_PACKAGES = setOf(
            "com.google.android.calculator",
            "com.android.calculator2",
            "com.google.android.deskclock",
            "com.google.android.calendar",
            "notion.id",
            "com.adobe.reader",
            "com.google.android.apps.docs",
            "com.ichi2.anki",
            "com.android.settings"
        )
    }
}
