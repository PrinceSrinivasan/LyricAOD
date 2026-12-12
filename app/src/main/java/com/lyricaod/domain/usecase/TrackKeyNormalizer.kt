package com.lyricaod.domain.usecase

import java.util.Locale

object TrackKeyNormalizer {

    private val whitespaceRegex = Regex("\\s+")
    private val bracketedNoiseRegex = Regex(
        "\\s*[(\\[](?:feat\\.|ft\\.|remaster(?:ed)?|live|deluxe|bonus|explicit|clean|radio edit|version|mono|stereo|official(?:\\s+music)?\\s*(?:video|audio|lyric(?:s)?\\s*video|visualizer)?|lyric(?:s)?\\s*(?:video)?|audio|visualizer)[)\\]]",
        RegexOption.IGNORE_CASE
    )
    private val dashNoiseRegex = Regex(
        "\\s+-\\s+(?:remaster(?:ed)?|live|radio edit|single version|album version|bonus track|topic).*$",
        RegexOption.IGNORE_CASE
    )
    private val punctuationRegex = Regex("[^\\p{L}\\p{N}\\s]")

    fun normalizeSegment(value: String): String {
        return value.trim()
            .replace(whitespaceRegex, " ")
            .lowercase(Locale.ROOT)
    }

    fun normalizeCacheKey(artist: String, title: String): String {
        return "${normalizeSegment(artist)}::${normalizeSegment(title)}"
    }

    fun cleanForSearch(value: String): String {
        return value.trim()
            .replace(bracketedNoiseRegex, "")
            .replace(dashNoiseRegex, "")
            .replace(whitespaceRegex, " ")
            .trim()
    }

    fun normalizeForMatch(value: String): String {
        return cleanForSearch(value)
            .lowercase(Locale.ROOT)
            .replace(punctuationRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()
    }
}
