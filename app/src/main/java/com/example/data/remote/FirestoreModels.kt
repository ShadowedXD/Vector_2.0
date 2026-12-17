package com.example.data.remote

import androidx.annotation.Keep
import com.example.domain.model.BlockedTopic
import com.example.domain.model.ShieldPreferences
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudPreferencesDoc(
    val userId: String = "",
    val blockYouTubeShorts: Boolean = true,
    val blockYouTubeVideos: Boolean = true,
    val blockInstagramReels: Boolean = true,
    val blockFacebookReels: Boolean = true,
    val keywordFilterEnabled: Boolean = true,
    val blockAllShortsWhenFilterOff: Boolean = false,
    val blockedTopics: List<String> = BlockedTopic.DEFAULT_BLOCKED.map { it.name },
    val customBlockKeywords: List<String> = emptyList(),
    val customAllowKeywords: List<String> = listOf("tutorial", "lecture", "course", "study"),
    val strictShieldEnabled: Boolean = true,
    val whitelistedPackages: List<String> = emptyList(),
    val whitelistedDomains: List<String> = ShieldPreferences.DEFAULT_WHITELISTED_DOMAINS.toList(),
    val blockedDomains: List<String> = ShieldPreferences.DEFAULT_BLOCKED_DOMAINS.toList(),
    val pomodoroFocusMinutes: Long = 25L,
    val pomodoroShortBreakMinutes: Long = 5L,
    val pomodoroLongBreakMinutes: Long = 15L,
    val selectedSubjectTag: String = "Deep Work",
    val shortsBlockedCount: Long = 0L,
    val darkThemeEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomainPreferences(): ShieldPreferences {
        val parsedTopics = blockedTopics.mapNotNull { raw ->
            enumValues<BlockedTopic>().firstOrNull { it.name == raw }
        }.toSet()

        return ShieldPreferences(
            blockYouTubeShorts = blockYouTubeShorts,
            blockYouTubeVideos = blockYouTubeVideos,
            blockInstagramReels = blockInstagramReels,
            blockFacebookReels = blockFacebookReels,
            keywordFilterEnabled = keywordFilterEnabled,
            blockAllShortsWhenFilterOff = blockAllShortsWhenFilterOff,
            blockedTopics = parsedTopics,
            customBlockKeywords = customBlockKeywords.toSet(),
            customAllowKeywords = customAllowKeywords.toSet(),
            strictShieldEnabled = strictShieldEnabled,
            whitelistedPackages = whitelistedPackages.toSet(),
            whitelistedDomains = whitelistedDomains.toSet(),
            blockedDomains = blockedDomains.toSet(),
            pomodoroFocusMinutes = pomodoroFocusMinutes.toInt().coerceIn(5, 120),
            pomodoroShortBreakMinutes = pomodoroShortBreakMinutes.toInt().coerceIn(1, 30),
            pomodoroLongBreakMinutes = pomodoroLongBreakMinutes.toInt().coerceIn(5, 60),
            selectedSubjectTag = selectedSubjectTag.ifBlank { "Deep Work" }.take(40),
            shortsBlockedCount = shortsBlockedCount.toInt().coerceAtLeast(0),
            darkThemeEnabled = darkThemeEnabled
        )
    }
}

@Keep
@IgnoreExtraProperties
data class CloudStudySessionDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateMillis: Long = 0L,
    val durationMinutes: Long = 0L,
    val modeType: String = "POMODORO",
    val subjectTag: String = "Deep Work",
    val completed: Boolean = true,
    val platform: String = "ANDROID",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudActiveTimerDoc(
    val userId: String = "",
    val mode: String = "POMODORO",
    val phase: String = "FOCUS",
    val runState: String = "IDLE",
    val remainingSeconds: Long = 1500L,
    val elapsedSeconds: Long = 0L,
    val subjectTag: String = "Deep Work",
    val strictShieldEnabled: Boolean = true,
    val platform: String = "ANDROID",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
