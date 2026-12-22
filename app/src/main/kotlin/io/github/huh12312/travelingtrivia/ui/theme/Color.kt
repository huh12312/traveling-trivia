package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// docs/DESIGN.md section 2. Roles the table does not list (containers, surface steps) are derived
// from the same paper-and-ink neutrals and the indigo/amber accents.

internal val LightColors = lightColorScheme(
    primary = Color(0xFF3F3CBB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3E1FF),
    onPrimaryContainer = Color(0xFF15126B),
    inversePrimary = Color(0xFFB9B6FF),
    secondary = Color(0xFFF2A900),
    onSecondary = Color(0xFF1F1400),
    secondaryContainer = Color(0xFFFFE6A6),
    onSecondaryContainer = Color(0xFF2B1D00),
    tertiary = Color(0xFF1B7F4B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCDEFD9),
    onTertiaryContainer = Color(0xFF00391C),
    background = Color(0xFFFBF8F3),
    onBackground = Color(0xFF1C1B22),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1B22),
    surfaceVariant = Color(0xFFEFE9E0),
    onSurfaceVariant = Color(0xFF55525F),
    surfaceTint = Color(0xFF3F3CBB),
    inverseSurface = Color(0xFF312F38),
    inverseOnSurface = Color(0xFFF4F0F7),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF6F6B7A),
    outlineVariant = Color(0xFFD8D2C8),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE6E0D6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF6F2EA),
    surfaceContainerHigh = Color(0xFFEFE9E0),
    surfaceContainerHighest = Color(0xFFE8E1D6),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFB9B6FF),
    onPrimary = Color(0xFF1A1766),
    primaryContainer = Color(0xFF34318F),
    onPrimaryContainer = Color(0xFFE3E1FF),
    inversePrimary = Color(0xFF3F3CBB),
    secondary = Color(0xFFFFC54D),
    onSecondary = Color(0xFF2B1D00),
    secondaryContainer = Color(0xFF5C4300),
    onSecondaryContainer = Color(0xFFFFE6A6),
    tertiary = Color(0xFF5FD696),
    onTertiary = Color(0xFF00391C),
    tertiaryContainer = Color(0xFF0E5230),
    onTertiaryContainer = Color(0xFFCDEFD9),
    background = Color(0xFF14131A),
    onBackground = Color(0xFFE7E4EE),
    surface = Color(0xFF1E1D26),
    onSurface = Color(0xFFE7E4EE),
    surfaceVariant = Color(0xFF2B2A36),
    onSurfaceVariant = Color(0xFFC5C2D0),
    surfaceTint = Color(0xFFB9B6FF),
    inverseSurface = Color(0xFFE7E4EE),
    inverseOnSurface = Color(0xFF312F38),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    outline = Color(0xFF938F9E),
    outlineVariant = Color(0xFF45434F),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF3A3946),
    surfaceDim = Color(0xFF14131A),
    surfaceContainerLowest = Color(0xFF0F0E14),
    surfaceContainerLow = Color(0xFF1E1D26),
    surfaceContainer = Color(0xFF232230),
    surfaceContainerHigh = Color(0xFF2B2A36),
    surfaceContainerHighest = Color(0xFF353441),
)

/** Colours the design uses that Material's scheme has no slot for. */
@Immutable
data class TriviaColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    /** Neutral fill for tiles that are neither chosen nor correct once the answer is revealed. */
    val neutralTile: Color,
    val onNeutralTile: Color,
    val isDark: Boolean,
)

internal val LightTriviaColors = TriviaColors(
    success = Color(0xFF1B7F4B),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFCDEFD9),
    onSuccessContainer = Color(0xFF00391C),
    neutralTile = Color(0xFFEFE9E0),
    onNeutralTile = Color(0xFF55525F),
    isDark = false,
)

internal val DarkTriviaColors = TriviaColors(
    success = Color(0xFF5FD696),
    onSuccess = Color(0xFF00391C),
    successContainer = Color(0xFF0E5230),
    onSuccessContainer = Color(0xFFCDEFD9),
    neutralTile = Color(0xFF2B2A36),
    onNeutralTile = Color(0xFFC5C2D0),
    isDark = true,
)

val LocalTriviaColors = staticCompositionLocalOf { LightTriviaColors }
