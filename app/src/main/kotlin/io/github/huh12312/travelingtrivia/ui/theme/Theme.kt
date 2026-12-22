package io.github.huh12312.travelingtrivia.ui.theme

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Tiles 20dp, cards 24dp, sheets 28dp, chips 12dp; buttons keep Material's pill default. */
internal val TriviaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val TileShape = RoundedCornerShape(20.dp)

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
fun TravelingTriviaTheme(
    layout: WindowLayout = LocalWindowLayout.current,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    fun animationsOff() = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var reducedMotion by remember(context) { mutableStateOf(animationsOff()) }
    // The player can only change it outside the app.
    LifecycleResumeEffect(context) {
        reducedMotion = animationsOff()
        onPauseOrDispose { }
    }
    CompositionLocalProvider(
        LocalTriviaColors provides if (darkTheme) DarkTriviaColors else LightTriviaColors,
        LocalWindowLayout provides layout,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = TriviaTypography,
            shapes = TriviaShapes,
            content = content,
        )
    }
}
