package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.test.Test
import kotlin.test.assertTrue

class ColorSchemeTest {
    private val schemes = listOf(
        Triple("neon", NeonColors, NeonTriviaColors),
        Triple("light", DaylightColors, DaylightTriviaColors),
        Triple("neon, more contrast", NeonColors.moreContrast(dark = true), NeonTriviaColors),
        Triple("light, more contrast", DaylightColors.moreContrast(dark = false), DaylightTriviaColors),
    )

    private fun contrast(a: Color, b: Color) = PaletteMath.contrast(a.toArgb() and 0xFFFFFF, b.toArgb() and 0xFFFFFF)

    private fun surfaces(c: ColorScheme) =
        listOf(c.background, c.surface, c.surfaceContainerLow, c.surfaceContainer, c.surfaceContainerHigh, c.surfaceContainerHighest)

    @Test
    fun `text reads on every surface`() {
        for ((name, c, t) in schemes) {
            val inks = mapOf("text" to c.onSurface, "quiet text" to c.onSurfaceVariant, "primary" to c.primary, "secondary" to c.secondary, "tertiary" to c.tertiary, "error" to c.error, "success" to t.success)
            for ((what, ink) in inks) for (ground in surfaces(c)) {
                assertTrue(contrast(ink, ground) >= 4.5, "$name: $what on $ground is ${contrast(ink, ground)}")
            }
        }
    }

    @Test
    fun `text reads on every filled area`() {
        for ((name, c, t) in schemes) {
            val pairs = mapOf(
                "primary" to (c.onPrimary to c.primary), "primaryContainer" to (c.onPrimaryContainer to c.primaryContainer),
                "secondary" to (c.onSecondary to c.secondary), "secondaryContainer" to (c.onSecondaryContainer to c.secondaryContainer),
                "tertiary" to (c.onTertiary to c.tertiary), "tertiaryContainer" to (c.onTertiaryContainer to c.tertiaryContainer),
                "error" to (c.onError to c.error), "errorContainer" to (c.onErrorContainer to c.errorContainer),
                "inverseSurface" to (c.inverseOnSurface to c.inverseSurface), "snackbar action" to (c.inversePrimary to c.inverseSurface),
                "success" to (t.onSuccess to t.success), "successContainer" to (t.onSuccessContainer to t.successContainer),
                "neutral tile" to (t.onNeutralTile to t.neutralTile),
                // Rows and cards on a container also carry quiet text and the primary colour's icons.
                "primary on its container" to (c.primary to c.primaryContainer), "quiet on primaryContainer" to (c.onSurfaceVariant to c.primaryContainer),
            )
            for ((what, pair) in pairs) assertTrue(contrast(pair.first, pair.second) >= 4.5, "$name: $what is ${contrast(pair.first, pair.second)}")
        }
    }

    @Test
    fun `outlines of things to press can be seen`() {
        for ((name, c, _) in schemes) for (ground in surfaces(c)) {
            assertTrue(contrast(c.outline, ground) >= 3.0, "$name: outline on $ground is ${contrast(c.outline, ground)}")
        }
    }

    @Test
    fun `more contrast is more contrast`() {
        for ((plain, more) in listOf(schemes[0] to schemes[2], schemes[1] to schemes[3])) {
            for (ink in listOf(ColorScheme::onSurface, ColorScheme::onSurfaceVariant, ColorScheme::outline, ColorScheme::outlineVariant)) {
                assertTrue(contrast(ink.get(more.second), more.second.surface) > contrast(ink.get(plain.second), plain.second.surface), "${more.first}: ${ink.name}")
            }
            assertTrue(contrast(more.second.onSurfaceVariant, more.second.surface) >= 7.0, more.first)
            assertTrue(contrast(more.second.outlineVariant, more.second.surface) >= 3.0, more.first)
        }
    }
}
