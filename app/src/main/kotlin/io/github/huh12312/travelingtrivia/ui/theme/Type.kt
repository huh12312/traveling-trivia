package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.huh12312.travelingtrivia.R

// Both fonts are bundled variable fonts (SIL OFL 1.1, see /licenses), so no Play services are needed.

private fun oxanium(weight: FontWeight) = Font(
    R.font.oxanium,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

private fun atkinson(weight: FontWeight) = Font(
    R.font.atkinson_hyperlegible_next,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** Display text and numerals. */
val Oxanium = FontFamily(oxanium(FontWeight.Medium), oxanium(FontWeight.SemiBold), oxanium(FontWeight.Bold))

/** Questions and body text. */
val Atkinson = FontFamily(
    atkinson(FontWeight.Normal),
    atkinson(FontWeight.Medium),
    atkinson(FontWeight.SemiBold),
    atkinson(FontWeight.Bold),
)

private const val TABULAR = "tnum"

/** Digits of one width, for a number that changes while it is on screen. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = TABULAR)

private fun display(size: Int, line: Int) = TextStyle(
    fontFamily = Oxanium, fontWeight = FontWeight.SemiBold, fontSize = size.sp, lineHeight = line.sp,
)

private fun body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = Atkinson, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp,
)

internal val TriviaTypography = Typography(
    displayLarge = display(57, 64),
    displayMedium = display(45, 52),
    displaySmall = display(36, 44),
    headlineLarge = display(32, 40),
    headlineMedium = display(28, 36),
    headlineSmall = display(24, 32),
    titleLarge = display(22, 28),
    titleMedium = display(18, 24),
    titleSmall = display(15, 20),
    bodyLarge = body(16, 24),
    bodyMedium = body(14, 20),
    bodySmall = body(12, 16),
    labelLarge = body(15, 20, FontWeight.SemiBold),
    labelMedium = body(13, 16, FontWeight.SemiBold),
    labelSmall = body(11, 16, FontWeight.SemiBold),
)

/** The sizes docs/DESIGN.md section 3 calls out by name. */
object TriviaType {
    /** Question text: 22/28sp, 28/36sp from 600dp width, 18sp beyond 140 characters. */
    fun question(wide: Boolean, length: Int): TextStyle = when {
        length > 140 -> body(18, 26, FontWeight.Medium)
        wide -> body(28, 36, FontWeight.Medium)
        else -> body(22, 28, FontWeight.Medium)
    }

    val answer = body(18, 24, FontWeight.SemiBold)
    val timerNumeral = display(20, 24).copy(fontFeatureSettings = TABULAR)
    val scoreRow = body(16, 22, FontWeight.SemiBold)
    val scoreNumber = display(16, 22).copy(fontFeatureSettings = TABULAR)
    val pointsDelta = display(28, 34).copy(fontFeatureSettings = TABULAR)
    val winner = display(45, 52)
    val roomCode = display(57, 64).copy(letterSpacing = 6.sp)
    val bigNumber = display(36, 44).copy(fontFeatureSettings = TABULAR)
    val badgeLetter = display(18, 20)

    /** The label over a group of things, set in capitals. */
    val sectionLabel = display(13, 18).copy(letterSpacing = 0.08.em, fontFeatureSettings = TABULAR)
}
