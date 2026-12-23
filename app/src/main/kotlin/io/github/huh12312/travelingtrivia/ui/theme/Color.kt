package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// docs/DESIGN.md section 2. The colours come from the logo: light on a night sky, cyan and blue for what is there,
// orange for what matters now. ColorSchemeTest checks every pair of them that text or an outline is drawn in.

/** The app's normal look, whatever the system is set to. */
internal val NeonColors = darkColorScheme(
    primary = Color(0xFF35E0FF),
    onPrimary = Color(0xFF002530),
    primaryContainer = Color(0xFF073B4F),
    onPrimaryContainer = Color(0xFFC4F4FF),
    inversePrimary = Color(0xFF006880),
    secondary = Color(0xFFFFA62B),
    onSecondary = Color(0xFF261300),
    secondaryContainer = Color(0xFF4A2800),
    onSecondaryContainer = Color(0xFFFFDDB3),
    tertiary = Color(0xFF7DB2FF),
    onTertiary = Color(0xFF00214D),
    tertiaryContainer = Color(0xFF123A73),
    onTertiaryContainer = Color(0xFFD6E5FF),
    background = Color(0xFF050A14),
    onBackground = Color(0xFFE6F6FF),
    surface = Color(0xFF0A1424),
    onSurface = Color(0xFFE6F6FF),
    surfaceVariant = Color(0xFF12233A),
    onSurfaceVariant = Color(0xFFA8C3D8),
    surfaceTint = Color(0xFF35E0FF),
    inverseSurface = Color(0xFFD5EAF6),
    inverseOnSurface = Color(0xFF0A1826),
    error = Color(0xFFFF8A94),
    onError = Color(0xFF48000D),
    errorContainer = Color(0xFF4E0A18),
    onErrorContainer = Color(0xFFFFDADD),
    outline = Color(0xFF5A87A8),
    outlineVariant = Color(0xFF21405C),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF1E3654),
    surfaceDim = Color(0xFF050A14),
    surfaceContainerLowest = Color(0xFF03070F),
    surfaceContainerLow = Color(0xFF0A1424),
    surfaceContainer = Color(0xFF0E1B2E),
    surfaceContainerHigh = Color(0xFF12233A),
    surfaceContainerHighest = Color(0xFF182C46),
    primaryFixed = Color(0xFFC4F4FF),
    primaryFixedDim = Color(0xFF35E0FF),
    onPrimaryFixed = Color(0xFF002530),
    onPrimaryFixedVariant = Color(0xFF004E61),
    secondaryFixed = Color(0xFFFFDDB3),
    secondaryFixedDim = Color(0xFFFFA62B),
    onSecondaryFixed = Color(0xFF261300),
    onSecondaryFixedVariant = Color(0xFF6B3A00),
    tertiaryFixed = Color(0xFFD6E5FF),
    tertiaryFixedDim = Color(0xFF7DB2FF),
    onTertiaryFixed = Color(0xFF00214D),
    onTertiaryFixedVariant = Color(0xFF123A73),
)

/** For bright sunlight, or for eyes that prefer dark on light: the same accents, dark enough to be read as text on white. */
internal val DaylightColors = lightColorScheme(
    primary = Color(0xFF006880),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC2EEFA),
    onPrimaryContainer = Color(0xFF002C38),
    inversePrimary = Color(0xFF35E0FF),
    secondary = Color(0xFF9A4A00),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDDB8),
    onSecondaryContainer = Color(0xFF341700),
    tertiary = Color(0xFF1D55B8),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD8E4FF),
    onTertiaryContainer = Color(0xFF001A47),
    background = Color(0xFFEFF6FB),
    onBackground = Color(0xFF071523),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF071523),
    surfaceVariant = Color(0xFFDCE9F2),
    onSurfaceVariant = Color(0xFF3A5266),
    surfaceTint = Color(0xFF006880),
    inverseSurface = Color(0xFF12233A),
    inverseOnSurface = Color(0xFFE6F6FF),
    error = Color(0xFFB3142D),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDADD),
    onErrorContainer = Color(0xFF41000A),
    outline = Color(0xFF54738B),
    outlineVariant = Color(0xFFB5CBDA),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD0E0EB),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFE6F0F7),
    surfaceContainerHigh = Color(0xFFDCE9F2),
    surfaceContainerHighest = Color(0xFFD0E0EB),
    primaryFixed = Color(0xFFC4F4FF),
    primaryFixedDim = Color(0xFF35E0FF),
    onPrimaryFixed = Color(0xFF002530),
    onPrimaryFixedVariant = Color(0xFF004E61),
    secondaryFixed = Color(0xFFFFDDB3),
    secondaryFixedDim = Color(0xFFFFA62B),
    onSecondaryFixed = Color(0xFF261300),
    onSecondaryFixedVariant = Color(0xFF6B3A00),
    tertiaryFixed = Color(0xFFD6E5FF),
    tertiaryFixedDim = Color(0xFF7DB2FF),
    onTertiaryFixed = Color(0xFF00214D),
    onTertiaryFixedVariant = Color(0xFF123A73),
)

/** For players who have asked the system for more contrast: quiet text and every line step up, the accents stay. */
internal fun ColorScheme.moreContrast(dark: Boolean): ColorScheme = if (dark) {
    copy(
        background = Color(0xFF000000),
        surfaceDim = Color(0xFF000000),
        onBackground = Color(0xFFFFFFFF),
        onSurface = Color(0xFFFFFFFF),
        onSurfaceVariant = Color(0xFFDCEBF7),
        onPrimaryContainer = Color(0xFFFFFFFF),
        onSecondaryContainer = Color(0xFFFFFFFF),
        outline = Color(0xFFA8C3D8),
        outlineVariant = Color(0xFF5A87A8),
    )
} else {
    copy(
        primary = Color(0xFF004557),
        secondary = Color(0xFF6E3500),
        background = Color(0xFFFFFFFF),
        onBackground = Color(0xFF000000),
        onSurface = Color(0xFF000000),
        onSurfaceVariant = Color(0xFF1B3040),
        onPrimaryContainer = Color(0xFF000000),
        onSecondaryContainer = Color(0xFF000000),
        outline = Color(0xFF3A5266),
        outlineVariant = Color(0xFF54738B),
    )
}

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
    /** Whether light may spill over its edges. Not on a light ground, nor when the player asked for more contrast. */
    val glows: Boolean,
)

internal val DaylightTriviaColors = TriviaColors(
    success = Color(0xFF0B6B3A),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFC3F0D2),
    onSuccessContainer = Color(0xFF00391C),
    neutralTile = Color(0xFFE6F0F7),
    onNeutralTile = Color(0xFF3A5266),
    isDark = false,
    glows = false,
)

internal val NeonTriviaColors = TriviaColors(
    success = Color(0xFF5CE68A),
    onSuccess = Color(0xFF00301A),
    successContainer = Color(0xFF083722),
    onSuccessContainer = Color(0xFFC6F9D6),
    neutralTile = Color(0xFF0E1B2E),
    onNeutralTile = Color(0xFFA8C3D8),
    isDark = true,
    glows = true,
)

val LocalTriviaColors = staticCompositionLocalOf { NeonTriviaColors }
