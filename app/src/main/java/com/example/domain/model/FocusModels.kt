package com.example.domain.model

import android.graphics.drawable.Drawable

enum class TimerMode(val displayName: String, val dbValue: String) {
    POMODORO("Pomodoro", "POMODORO"),
    STOPWATCH("Stopwatch", "STOPWATCH")
}

enum class PomodoroPhase(val displayName: String) {
    FOCUS("Focus"),
    SHORT_BREAK("Short Break"),
    LONG_BREAK("Long Break")
}

enum class TimerRunState {
    IDLE,
    RUNNING,
    PAUSED
}

enum class BlockedTopic(
    val displayName: String,
    val description: String,
    val keywords: Set<String>
) {
    GAMING(
        displayName = "Gaming",
        description = "Gameplay, esports, streams, playthroughs",
        keywords = setOf(
            "gaming", "gameplay", "gamer", "walkthrough", "playthrough", "speedrun",
            "minecraft", "fortnite", "valorant", "pubg", "bgmi", "gta", "roblox",
            "free fire", "call of duty", "warzone", "esports", "twitch", "ps5", "xbox"
        )
    ),
    PRANKS_MEMES(
        displayName = "Pranks & Memes",
        description = "Pranks, memes, funny fails, viral challenges",
        keywords = setOf(
            "prank", "pranks", "meme", "memes", "funny", "comedy", "skit", "fails",
            "try not to laugh", "challenge", "roast", "trolling", "shitpost", "viral"
        )
    ),
    DRAMA_GOSSIP(
        displayName = "Drama & Reaction",
        description = "Celebrity gossip, drama, reaction videos",
        keywords = setOf(
            "drama", "gossip", "celebrity", "reaction", "reacts", "reacting",
            "exposed", "beef", "controversy", "rumor", "paparazzi", "tea"
        )
    ),
    MOVIES_TRAILERS(
        displayName = "Entertainment & Clips",
        description = "Movie clips, trailers, edits, anime edits",
        keywords = setOf(
            "trailer", "movie clip", "tv show", "edit", "amv", "spoiler",
            "netflix", "celebrities", "kpop", "concert", "music video", "official video"
        )
    ),
    SPORTS_HIGHLIGHTS(
        displayName = "Sports Highlights",
        description = "Match highlights, goals, sports clips",
        keywords = setOf(
            "highlights", "goal", "goals", "match", "ipl", "nba", "nfl",
            "fifa", "champions league", "ufc", "cricket", "football", "soccer"
        )
    ),
    SHOPPING_VLOGS(
        displayName = "Vlogs & Hauls",
        description = "Lifestyle vlogs, unboxings, shopping hauls",
        keywords = setOf(
            "vlog", "vlogs", "daily vlog", "haul", "shopping", "unboxing",
            "asmr", "mukbang", "get ready with me", "grwm", "outfit"
        )
    );

    companion object {
        val DEFAULT_BLOCKED: Set<BlockedTopic> = setOf(
            GAMING,
            PRANKS_MEMES,
            DRAMA_GOSSIP
        )
    }
}

enum class ContentFilterOutcome {
    PASS_NON_VIDEO,
    ALLOW_NO_BLOCKED_MATCH,
    ALLOW_EXCEPTION_MATCH,
    BLOCK_KEYWORD,
    BLOCK_TOPIC,
    BLOCK_UNCONDITIONAL
}

data class ContentFilterDecision(
    val outcome: ContentFilterOutcome,
    val platformName: String,
    val matchedReason: String? = null,
    val extractedTitle: String? = null
) {
    val shouldBlock: Boolean
        get() = outcome == ContentFilterOutcome.BLOCK_KEYWORD ||
            outcome == ContentFilterOutcome.BLOCK_TOPIC ||
            outcome == ContentFilterOutcome.BLOCK_UNCONDITIONAL
}

data class FocusTimerSnapshot(
    val mode: TimerMode = TimerMode.POMODORO,
    val phase: PomodoroPhase = PomodoroPhase.FOCUS,
    val runState: TimerRunState = TimerRunState.IDLE,
    val remainingSeconds: Long = 25 * 60L,
    val totalPhaseSeconds: Long = 25 * 60L,
    val elapsedSeconds: Long = 0L,
    val completedPomodorosInCycle: Int = 0,
    val subjectTag: String = "Deep Work",
    val strictShieldEnabled: Boolean = true,
    val sessionStartedAtMillis: Long = 0L,
    val temporaryBypassUntilMillis: Long = 0L
) {
    val isBlockingEnforced: Boolean
        get() = runState == TimerRunState.RUNNING &&
            strictShieldEnabled &&
            (mode == TimerMode.STOPWATCH || phase == PomodoroPhase.FOCUS) &&
            System.currentTimeMillis() >= temporaryBypassUntilMillis

    val progressFraction: Float
        get() = when {
            mode == TimerMode.STOPWATCH -> ((elapsedSeconds % 60L) / 60f)
            totalPhaseSeconds <= 0L -> 0f
            else -> ((totalPhaseSeconds - remainingSeconds).toFloat() / totalPhaseSeconds.toFloat()).coerceIn(0f, 1f)
        }
}

data class ShieldPreferences(
    val blockYouTubeShorts: Boolean = true,
    val blockYouTubeVideos: Boolean = true,
    val blockInstagramReels: Boolean = true,
    val blockFacebookReels: Boolean = true,
    val keywordFilterEnabled: Boolean = true,
    val blockAllShortsWhenFilterOff: Boolean = false,
    val blockedTopics: Set<BlockedTopic> = BlockedTopic.DEFAULT_BLOCKED,
    val customBlockKeywords: Set<String> = emptySet(),
    val customAllowKeywords: Set<String> = setOf("tutorial", "lecture", "course", "study"),
    val strictShieldEnabled: Boolean = true,
    val whitelistedPackages: Set<String> = emptySet(),
    val whitelistedDomains: Set<String> = DEFAULT_WHITELISTED_DOMAINS,
    val blockedDomains: Set<String> = DEFAULT_BLOCKED_DOMAINS,
    val pomodoroFocusMinutes: Int = 25,
    val pomodoroShortBreakMinutes: Int = 5,
    val pomodoroLongBreakMinutes: Int = 15,
    val selectedSubjectTag: String = "Deep Work",
    val onboardingDismissed: Boolean = false,
    val shortsBlockedCount: Int = 0,
    val darkThemeEnabled: Boolean = true
) {
    companion object {
        val DEFAULT_WHITELISTED_DOMAINS = setOf(
            "docs.google.com",
            "notion.so",
            "github.com",
            "scholar.google.com",
            "khanacademy.org"
        )
        val DEFAULT_BLOCKED_DOMAINS = setOf(
            "tiktok.com",
            "twitch.tv"
        )
    }
}

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val icon: Drawable?,
    val isWhitelisted: Boolean,
    val isSuggestedStudyApp: Boolean
)

data class DailyFocusMetric(
    val dayLabel: String,
    val dateKey: String,
    val minutes: Int,
    val isToday: Boolean
)

data class SubjectBreakdown(
    val subject: String,
    val minutes: Int,
    val fraction: Float
)

data class AnalyticsSummary(
    val currentStreakDays: Int = 0,
    val totalMinutes: Int = 0,
    val completedSessionsCount: Int = 0,
    val todayMinutes: Int = 0,
    val weeklyMetrics: List<DailyFocusMetric> = emptyList(),
    val subjectBreakdown: List<SubjectBreakdown> = emptyList()
)

data class PermissionChecklistState(
    val accessibilityGranted: Boolean = false,
    val usageStatsGranted: Boolean = false,
    val overlayGranted: Boolean = false,
    val notificationsGranted: Boolean = false
) {
    val allGranted: Boolean
        get() = accessibilityGranted && usageStatsGranted && overlayGranted && notificationsGranted

    val grantedCount: Int
        get() = listOf(accessibilityGranted, usageStatsGranted, overlayGranted, notificationsGranted).count { it }
}

data class BlockedFeedAlert(
    val platformName: String,
    val reason: String = "Blocked keyword matched",
    val timestampMillis: Long = System.currentTimeMillis()
)
