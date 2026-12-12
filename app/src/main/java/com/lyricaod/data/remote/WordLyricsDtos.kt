package com.lyricaod.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class BetterLyricsResponseDto(
    val ttml: String? = null,
    val score: Double? = null
)

@Serializable
data class LyricsPlusResponseDto(
    val type: String? = null,
    val metadata: LyricsPlusMetadataDto? = null,
    val lyrics: List<LyricsPlusLineDto>? = null
)

@Serializable
data class LyricsPlusMetadataDto(
    val source: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val songWriters: List<String>? = null
)

@Serializable
data class LyricsPlusLineDto(
    val time: Long = 0L,
    val duration: Long = 0L,
    val text: String = "",
    val syllabus: List<LyricsPlusSyllableDto>? = null
)

@Serializable
data class LyricsPlusSyllableDto(
    val time: Long = 0L,
    val duration: Long = 0L,
    val text: String = ""
)
