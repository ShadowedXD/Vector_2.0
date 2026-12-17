package com.example.service

import com.example.domain.model.ContentFilterDecision
import com.example.domain.model.ContentFilterOutcome
import com.example.domain.model.ShieldPreferences

/**
 * Title & description blocklist evaluator for YouTube videos, YouTube Shorts,
 * Instagram Reels, and Facebook Reels.
 *
 * Anything matching a user-blocked keyword or enabled blocked topic in the visible
 * title or description is blocked; all other content plays normally unless
 * unconditional short-form blocking is explicitly enabled.
 */
object ContentFilterEngine {

    private val NON_ALNUM_REGEX = Regex("[^a-z0-9#+\\s]+")
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun evaluate(
        platformName: String,
        isShortFormFeed: Boolean,
        titleAndDescriptionTexts: List<String>,
        prefs: ShieldPreferences
    ): ContentFilterDecision {
        // Optional full short-form blocker when keyword filtering is switched off
        if (!prefs.keywordFilterEnabled) {
            return if (isShortFormFeed && prefs.blockAllShortsWhenFilterOff) {
                ContentFilterDecision(
                    outcome = ContentFilterOutcome.BLOCK_UNCONDITIONAL,
                    platformName = platformName,
                    matchedReason = "Short-form feeds blocked"
                )
            } else {
                ContentFilterDecision(
                    outcome = ContentFilterOutcome.ALLOW_NO_BLOCKED_MATCH,
                    platformName = platformName
                )
            }
        }

        val combinedRaw = titleAndDescriptionTexts
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()
            .joinToString(" • ")

        if (combinedRaw.isBlank()) {
            return ContentFilterDecision(
                outcome = ContentFilterOutcome.ALLOW_NO_BLOCKED_MATCH,
                platformName = platformName
            )
        }

        val normalizedText = normalizeForMatching(combinedRaw)
        val tokens = normalizedText.split(' ').filter { it.isNotEmpty() }.toSet()

        // 1. Check user custom allow exceptions first (e.g. "tutorial", "lecture")
        val allowException = findMatchedKeyword(
            normalizedText = normalizedText,
            tokens = tokens,
            keywords = prefs.customAllowKeywords,
            allowSubstringMatch = false
        )
        if (allowException != null) {
            return ContentFilterDecision(
                outcome = ContentFilterOutcome.ALLOW_EXCEPTION_MATCH,
                platformName = platformName,
                matchedReason = "Allowed exception: \"$allowException\"",
                extractedTitle = combinedRaw.take(100)
            )
        }

        // 2. Check custom blocked keywords (supports word or substring inclusion in title/description)
        val blockedKeyword = findMatchedKeyword(
            normalizedText = normalizedText,
            tokens = tokens,
            keywords = prefs.customBlockKeywords,
            allowSubstringMatch = true
        )
        if (blockedKeyword != null) {
            return ContentFilterDecision(
                outcome = ContentFilterOutcome.BLOCK_KEYWORD,
                platformName = platformName,
                matchedReason = "Blocked \"$blockedKeyword\" in title/description",
                extractedTitle = combinedRaw.take(100)
            )
        }

        // 3. Check enabled BlockedTopic categories
        for (topic in prefs.blockedTopics) {
            val matchedTopicWord = findMatchedKeyword(
                normalizedText = normalizedText,
                tokens = tokens,
                keywords = topic.keywords,
                allowSubstringMatch = false
            )
            if (matchedTopicWord != null) {
                return ContentFilterDecision(
                    outcome = ContentFilterOutcome.BLOCK_TOPIC,
                    platformName = platformName,
                    matchedReason = "${topic.displayName}: \"$matchedTopicWord\"",
                    extractedTitle = combinedRaw.take(100)
                )
            }
        }

        // 4. Nothing blocked appeared in the title or description -> allow playback
        return ContentFilterDecision(
            outcome = ContentFilterOutcome.ALLOW_NO_BLOCKED_MATCH,
            platformName = platformName,
            extractedTitle = combinedRaw.take(100)
        )
    }

    private fun findMatchedKeyword(
        normalizedText: String,
        tokens: Set<String>,
        keywords: Set<String>,
        allowSubstringMatch: Boolean
    ): String? {
        for (rawKeyword in keywords) {
            val clean = normalizeForMatching(rawKeyword).trim()
            if (clean.isEmpty()) continue
            if (clean.contains(' ')) {
                if (" $normalizedText ".contains(" $clean ")) {
                    return rawKeyword.trim()
                }
            } else {
                if (tokens.contains(clean) || tokens.contains("#$clean")) {
                    return rawKeyword.trim()
                }
                if (allowSubstringMatch && clean.length >= 3 && normalizedText.contains(clean)) {
                    return rawKeyword.trim()
                }
            }
        }
        return null
    }

    private fun normalizeForMatching(input: String): String {
        return input
            .lowercase()
            .replace(NON_ALNUM_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }
}
