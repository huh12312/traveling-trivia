package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Castle
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SportsScore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/** One theme's look: an original palette and a generic icon, never franchise artwork. */
@Immutable
data class ThemePalette(
    /** The theme's main colour; always takes white text. */
    val primary: Color,
    /** The lighter of the palette's two supporting colours: icons and trims drawn on [primary]. */
    val highlight: Color,
    /** The other supporting colour. */
    val support: Color,
    /** Null for generated themes, which show [initial] instead. */
    val icon: ImageVector?,
    /** An optional small second glyph drawn at the icon's top corner (the star beside the crescent). */
    val accentIcon: ImageVector? = null,
    val initial: String,
)

/**
 * Palettes for every installed theme, keyed by pack id. Packs in [curated] get their hand-picked look;
 * every other pack gets a hue from the hash rule, stepping away from hues already in use.
 */
@Immutable
class ThemePalettes private constructor(private val byId: Map<String, ThemePalette>) {
    operator fun get(packId: String, name: String = packId): ThemePalette =
        byId[packId] ?: generated(packId, name, PaletteMath.baseHue(packId))

    companion object {
        /** The three colours in the order the design table lists them. */
        private data class Curated(
            val primary: Long,
            val second: Long,
            val third: Long,
            val icon: ImageVector,
            val accentIcon: ImageVector? = null,
        )

        /** docs/DESIGN.md section 2, "Bundled themes". Keyed by pack id; adding a row is all a new bundled theme needs. */
        private val curated: Map<String, Curated> = mapOf(
            "harry-potter" to Curated(0xFF1E2A4A, 0xFFD9A441, 0xFFEBDDB8, Icons.Rounded.AutoFixHigh),
            "sailor-moon" to Curated(0xFFC73A7C, 0xFF1B1F5E, 0xFFFFE9A8, Icons.Rounded.Bedtime, Icons.Rounded.Star),
            "lord-of-the-rings" to Curated(0xFF4F6B3A, 0xFF2E3436, 0xFFD9953F, Icons.Rounded.Landscape),
            "pokemon" to Curated(0xFF2A7D3C, 0xFFF6C945, 0xFF1F7A99, Icons.Rounded.Pets),
            "disney" to Curated(0xFF5B3FA8, 0xFF1D1B4C, 0xFFF4D58D, Icons.Rounded.AutoAwesome),
            "cars" to Curated(0xFF3A3F47, 0xFFD9412B, 0xFFF4C542, Icons.Rounded.SportsScore),
            "shrek" to Curated(0xFF5F7318, 0xFF3A2E1E, 0xFFE9D97A, Icons.Rounded.Castle),
            "frozen" to Curated(0xFF1F6CA6, 0xFF14284B, 0xFFDDF1FA, Icons.Rounded.AcUnit),
            "pixar" to Curated(0xFF0E7C86, 0xFF17324A, 0xFFFFD166, Icons.Rounded.SmartToy),
            "mario" to Curated(0xFFB52B2B, 0xFF5A3A22, 0xFFF7C948, Icons.Rounded.SportsEsports),
            "zelda" to Curated(0xFF8A5A1C, 0xFF1F3A2E, 0xFFBFE3D0, Icons.Rounded.Shield),
        )

        val Empty = ThemePalettes(emptyMap())

        /** [packs] is every installed theme as (id, name). */
        fun of(packs: List<Pair<String, String>>): ThemePalettes {
            val result = HashMap<String, ThemePalette>()
            val takenHues = ArrayList<Int>()
            for ((id, name) in packs) {
                val c = curated[id] ?: continue
                val (highlight, support) = listOf(c.second, c.third)
                    .sortedByDescending { PaletteMath.luminance((it and 0xFFFFFF).toInt()) }
                result[id] = ThemePalette(Color(c.primary), Color(highlight), Color(support), c.icon, c.accentIcon, initialOf(name))
                takenHues += PaletteMath.hueOf((c.primary and 0xFFFFFF).toInt())
            }
            val others = packs.filter { it.first !in result }
            val hues = PaletteMath.assignHues(others.map { it.first }, takenHues)
            for ((id, name) in others) result[id] = generated(id, name, hues.getValue(id))
            return ThemePalettes(result)
        }

        private fun generated(id: String, name: String, hue: Int): ThemePalette {
            val g = PaletteMath.paletteFor(hue)
            return ThemePalette(
                primary = Color(0xFF000000 or g.primary.toLong()),
                highlight = Color(0xFF000000 or g.accent.toLong()),
                support = Color(0xFF000000 or g.dark.toLong()),
                icon = null,
                accentIcon = null,
                initial = initialOf(name.ifBlank { id }),
            )
        }

        private fun initialOf(name: String): String =
            name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
    }
}

val LocalThemePalettes = staticCompositionLocalOf { ThemePalettes.Empty }
