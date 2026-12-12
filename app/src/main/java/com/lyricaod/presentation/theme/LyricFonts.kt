package com.lyricaod.presentation.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.lyricaod.R
import com.lyricaod.domain.model.LyricFont

data class ResolvedLyricTypography(
    val fontFamily: FontFamily,
    val activeWeight: FontWeight,
    val adjacentWeight: FontWeight
)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
object LyricFonts {

    val GoogleSansFontFamily: FontFamily = FontFamily(
        Font(R.font.google_sans_regular, FontWeight.Normal),
        Font(R.font.google_sans_medium, FontWeight.Medium),
        Font(R.font.google_sans_semibold, FontWeight.SemiBold),
        Font(R.font.google_sans_bold, FontWeight.Bold)
    )

    fun resolve(font: LyricFont): ResolvedLyricTypography {
        return when (font) {
            LyricFont.INTER_MEDIUM -> variableExtraBoldFont(R.font.lyric_inter)
            LyricFont.MONTSERRAT -> variableExtraBoldFont(R.font.lyric_montserrat)
            LyricFont.FRAUNCES -> variableExtraBoldFont(
                resId = R.font.lyric_fraunces,
                FontVariation.Setting("opsz", 72f)
            )

            LyricFont.ARCHIVO_BLACK -> nativeExtraBoldFont(R.font.lyric_archivo_black)
            LyricFont.CAPRASIMO -> nativeExtraBoldFont(R.font.lyric_caprasimo)
            LyricFont.BODONI_MODA -> nativeExtraBoldFont(R.font.lyric_bodoni_moda)
            LyricFont.CORMORANT_GARAMOND -> nativeExtraBoldFont(R.font.lyric_cormorant_garamond)
            LyricFont.PIRATA_ONE -> nativeExtraBoldFont(R.font.lyric_pirata_one)
            LyricFont.SPACE_GROTESK -> nativeExtraBoldFont(R.font.lyric_space_grotesk)
            LyricFont.BRICOLAGE_GROTESQUE -> nativeExtraBoldFont(R.font.lyric_bricolage_grotesque)
            LyricFont.SYNE -> nativeExtraBoldFont(R.font.lyric_syne)
            LyricFont.ANTON -> nativeExtraBoldFont(R.font.lyric_anton)
            LyricFont.PLAYFAIR -> nativeExtraBoldFont(R.font.lyric_playfair)
            LyricFont.RALEWAY -> nativeExtraBoldFont(R.font.lyric_raleway)
            LyricFont.LORA -> nativeExtraBoldFont(R.font.lyric_lora)
            LyricFont.SPECIAL_GOTHIC_EXPANDED_ONE -> nativeExtraBoldFont(R.font.lyric_special_gothic_expanded_one)
            LyricFont.BBH_BARTLE -> nativeExtraBoldFont(R.font.lyric_bbh_bartle)

            // Single-weight light/script faces synthesized to 800 ExtraBold via Android Typeface weight mapping.
            LyricFont.LUGRASIMO -> syntheticExtraBoldFont(R.font.lyric_lugrasimo)
            LyricFont.KRONA_ONE -> syntheticExtraBoldFont(R.font.lyric_krona_one)
            LyricFont.RACING_SANS_ONE -> syntheticExtraBoldFont(R.font.lyric_racing_sans_one)
        }
    }

    private fun variableExtraBoldFont(
        resId: Int,
        vararg extraSettings: FontVariation.Setting
    ): ResolvedLyricTypography = ResolvedLyricTypography(
        fontFamily = FontFamily(
            Font(
                resId = resId,
                weight = FontWeight.ExtraBold,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(800),
                    *extraSettings
                )
            )
        ),
        activeWeight = FontWeight.ExtraBold,
        adjacentWeight = FontWeight.ExtraBold
    )

    private fun nativeExtraBoldFont(resId: Int): ResolvedLyricTypography = ResolvedLyricTypography(
        fontFamily = FontFamily(Font(resId, FontWeight.ExtraBold)),
        activeWeight = FontWeight.ExtraBold,
        adjacentWeight = FontWeight.ExtraBold
    )

    private fun syntheticExtraBoldFont(resId: Int): ResolvedLyricTypography = ResolvedLyricTypography(
        fontFamily = FontFamily(Font(resId, FontWeight.Normal)),
        activeWeight = FontWeight.ExtraBold,
        adjacentWeight = FontWeight.ExtraBold
    )
}
