package io.github.huh12312.travelingtrivia.ui.theme

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.huh12312.travelingtrivia.data.Appearance

/**
 * Corners are cut at 45 degrees, in three sizes: 8dp for what sits inside things, 14dp for what is pressed, 20dp for what holds
 * the rest. Things that hold content are cut like the banner in the logo: two opposite corners, the other two left square.
 */
private val SmallCut = 8.dp
private val MediumCut = 14.dp
private val LargeCut = 20.dp

private fun banner(cut: Dp) = CutCornerShape(topStart = cut, topEnd = 0.dp, bottomEnd = cut, bottomStart = 0.dp)

internal val TriviaShapes = Shapes(
    extraSmall = CutCornerShape(SmallCut),
    small = CutCornerShape(SmallCut),
    medium = banner(LargeCut),
    large = banner(LargeCut),
    extraLarge = banner(LargeCut),
)

/** Answer tiles, and the tiles on Home. */
val TileShape = banner(MediumCut)

/** Buttons: all four corners alike, so the ends come to a blunt point. */
val ButtonShape = CutCornerShape(MediumCut)

/** Chips, small labels and players: a button in miniature. */
val TagShape = CutCornerShape(SmallCut)

/** Where the window falls in the compact / medium / expanded breakpoints (docs/DESIGN.md section 4). */
@Immutable
data class WindowLayout(val width: WindowWidthSizeClass, val height: WindowHeightSizeClass) {
    /** 840dp and up: two-pane layouts. */
    val expanded: Boolean get() = width == WindowWidthSizeClass.Expanded

    /** 600dp and up: larger type, wider tiles. */
    val wide: Boolean get() = width != WindowWidthSizeClass.Compact

    /** A phone on its side: little height, so stack less and scroll more. */
    val short: Boolean get() = height == WindowHeightSizeClass.Compact

    /** Answer tiles go 2x2 on tablets and in landscape. */
    val tileGrid: Boolean get() = wide || short

    companion object {
        fun of(sizeClass: WindowSizeClass) = WindowLayout(sizeClass.widthSizeClass, sizeClass.heightSizeClass)
    }
}

val LocalWindowLayout = staticCompositionLocalOf {
    WindowLayout(WindowWidthSizeClass.Compact, WindowHeightSizeClass.Medium)
}

/** True when the player has turned system animations off; screens then use short cross-fades only. */
val LocalReducedMotion = staticCompositionLocalOf { false }

object Trivia {
    val colors: TriviaColors
        @Composable @ReadOnlyComposable get() = LocalTriviaColors.current
    val layout: WindowLayout
        @Composable @ReadOnlyComposable get() = LocalWindowLayout.current
    val reducedMotion: Boolean
        @Composable @ReadOnlyComposable get() = LocalReducedMotion.current
}

@Composable
fun Appearance.isDark(): Boolean = when (this) {
    Appearance.NEON -> true
    Appearance.LIGHT -> false
    Appearance.SYSTEM -> isSystemInDarkTheme()
}

/** Whether the system's contrast setting (Android 14 and later) is at medium or above. */
private fun wantsContrast(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        (context.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).contrast >= 0.5f

@Composable
fun TravelingTriviaTheme(
    layout: WindowLayout = LocalWindowLayout.current,
    appearance: Appearance = Appearance.NEON,
    content: @Composable () -> Unit,
) {
    val darkTheme = appearance.isDark()
    val context = LocalContext.current
    fun animationsOff() = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var reducedMotion by remember(context) { mutableStateOf(animationsOff()) }
    var moreContrast by remember(context) { mutableStateOf(wantsContrast(context)) }
    // The player can only change these outside the app.
    LifecycleResumeEffect(context) {
        reducedMotion = animationsOff()
        moreContrast = wantsContrast(context)
        onPauseOrDispose { }
    }
    val colors = remember(darkTheme, moreContrast) {
        val scheme = if (darkTheme) NeonColors else DaylightColors
        val extra = if (darkTheme) NeonTriviaColors else DaylightTriviaColors
        if (moreContrast) scheme.moreContrast(darkTheme) to extra.copy(glows = false, onNeutralTile = scheme.moreContrast(darkTheme).onSurfaceVariant) else scheme to extra
    }
    CompositionLocalProvider(
        LocalTriviaColors provides colors.second,
        LocalWindowLayout provides layout,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = colors.first,
            typography = TriviaTypography,
            shapes = TriviaShapes,
            content = content,
        )
    }
}
