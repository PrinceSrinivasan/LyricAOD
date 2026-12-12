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
            LyricFont.INTER_MEDIUM -> variableBoldFont(R.font.lyric_inter)
            LyricFont.MONTSERRAT -> variableBoldFont(R.font.lyric_montserrat)

            LyricFont.ARCHIVO_BLACK -> nativeBoldFont(R.font.lyric_archivo_black)
            LyricFont.CAPRASIMO -> nativeBoldFont(R.font.lyric_caprasimo)
            LyricFont.BODONI_MODA -> nativeBoldFont(R.font.lyric_bodoni_moda)
            LyricFont.CORMORANT_GARAMOND -> nativeBoldFont(R.font.lyric_cormorant_garamond)
            LyricFont.PIRATA_ONE -> nativeBoldFont(R.font.lyric_pirata_one)
            LyricFont.SPACE_GROTESK -> nativeBoldFont(R.font.lyric_space_grotesk)
            LyricFont.BRICOLAGE_GROTESQUE -> nativeBoldFont(R.font.lyric_bricolage_grotesque)
            LyricFont.SYNE -> nativeBoldFont(R.font.lyric_syne)
            LyricFont.ANTON -> nativeBoldFont(R.font.lyric_anton)
            LyricFont.FRAUNCES -> nativeBoldFont(R.font.lyric_fraunces)
            LyricFont.PLAYFAIR -> nativeBoldFont(R.font.lyric_playfair)
            LyricFont.RALEWAY -> nativeBoldFont(R.font.lyric_raleway)
            LyricFont.LORA -> nativeBoldFont(R.font.lyric_lora)
            LyricFont.SPECIAL_GOTHIC_EXPANDED_ONE -> nativeBoldFont(R.font.lyric_special_gothic_expanded_one)
            LyricFont.BBH_BARTLE -> nativeBoldFont(R.font.lyric_bbh_bartle)

            // Thin single-weight fonts synthesized to Bold via Android Typeface weight mapping.
            LyricFont.LUGRASIMO -> syntheticBoldFont(R.font.lyric_lugrasimo)
            LyricFont.KRONA_ONE -> syntheticBoldFont(R.font.lyric_krona_one)
            LyricFont.RACING_SANS_ONE -> syntheticBoldFont(R.font.lyric_racing_sans_one)
        }
    }

    private fun variableBoldFont(resId: Int): ResolvedLyricTypography = ResolvedLyricTypography(
        fontFamily = FontFamily(
            Font(
                resId = resId,
                weight = FontWeight.Bold,
                variationSettings = FontVariation.Settings(FontVariation.weight(700))
            )
        ),
        activeWeight = FontWeight.Bold,
        adjacentWeight = FontWeight.Bold
    )

    private fun nativeBoldFont(resId: Int): ResolvedLyricTypography = ResolvedLyricTypography(
        fontFamily = FontFamily(Font(resId, FontWeight.Bold)),
        activeWeight = FontWeight.Bold,
        adjacentWeight = FontWeight.Bold
    )

    private fun syntheticBoldFont(resId: Int): ResolvedLyricTypography = ResolvedLyricTypography(
        fontFamily = FontFamily(Font(resId, FontWeight.Normal)),
        activeWeight = FontWeight.Bold,
        adjacentWeight = FontWeight.Bold
    )
}
