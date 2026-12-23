package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BusinessCenter
import androidx.compose.material.icons.rounded.Castle
import androidx.compose.material.icons.rounded.Cyclone
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SportsScore
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector

/** One theme's look: an original palette and a generic icon, never franchise artwork. */
@Immutable
data class ThemePalette(
    /** The theme's colour on dark surfaces: its icon and its outline. */
    val neon: Color,
    /** The theme's colour on light surfaces; always takes white text. */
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
) {
    /** What [neon] encloses. */
    val unlit: Color = opaque(PaletteMath.unlit(neon.toArgb() and 0xFFFFFF))
}

/**
 * Palettes for every installed theme, keyed by pack id. Packs in [curated] get their hand-picked look;
 * every other pack gets a hue from the hash rule, stepping away from hues already in use.
 */
@Immutable
class ThemePalettes private constructor(private val byId: Map<String, ThemePalette>) {
    operator fun get(packId: String, name: String = packId): ThemePalette =
        byId[packId] ?: generated(packId, name, PaletteMath.baseHue(packId))

    companion object {
        /** The colours in the order the design table lists them. */
        private data class Curated(
            val neon: Long,
            val primary: Long,
            val second: Long,
            val third: Long,
            val icon: ImageVector,
            val accentIcon: ImageVector? = null,
        )

        /** docs/DESIGN.md section 2, "Bundled themes". Keyed by pack id; adding a row is all a new bundled theme needs. */
        private val curated: Map<String, Curated> = mapOf(
            "harry-potter" to Curated(0xFFFEDB74, 0xFF1E2A4A, 0xFFD9A441, 0xFFEBDDB8, Icons.Rounded.AutoFixHigh),
            "sailor-moon" to Curated(0xFFFFA8D0, 0xFFC73A7C, 0xFF1B1F5E, 0xFFFFE9A8, Icons.Rounded.Bedtime, Icons.Rounded.Star),
            "lord-of-the-rings" to Curated(0xFF71AB57, 0xFF4F6B3A, 0xFF2E3436, 0xFFD9953F, Icons.Rounded.Landscape),
            "pokemon" to Curated(0xFF35BB6E, 0xFF2A7D3C, 0xFFF6C945, 0xFF1F7A99, Icons.Rounded.Pets),
            "disney" to Curated(0xFF9F99FE, 0xFF5B3FA8, 0xFF1D1B4C, 0xFFF4D58D, Icons.Rounded.AutoAwesome),
            "cars" to Curated(0xFFFB6106, 0xFF3A3F47, 0xFFD9412B, 0xFFF4C542, Icons.Rounded.SportsScore),
            "shrek" to Curated(0xFFADC806, 0xFF5F7318, 0xFF3A2E1E, 0xFFE9D97A, Icons.Rounded.Castle),
            "frozen" to Curated(0xFF09BBCF, 0xFF1F6CA6, 0xFF14284B, 0xFFDDF1FA, Icons.Rounded.AcUnit),
            "pixar" to Curated(0xFF33E9D9, 0xFF0E7C86, 0xFF17324A, 0xFFFFD166, Icons.Rounded.SmartToy),
            "mario" to Curated(0xFFFF9083, 0xFFB52B2B, 0xFF5A3A22, 0xFFF7C948, Icons.Rounded.SportsEsports),
            "zelda" to Curated(0xFF80E8C1, 0xFF8A5A1C, 0xFF1F3A2E, 0xFFBFE3D0, Icons.Rounded.Shield),
            "futurama" to Curated(0xFFFFAF73, 0xFFD3340A, 0xFF3B1D4A, 0xFFC9F2E7, Icons.Rounded.RocketLaunch),
            "rick-and-morty" to Curated(0xFFE06ACF, 0xFFB21FA6, 0xFF2A1540, 0xFFFFD9A0, Icons.Rounded.Cyclone),
            "the-matrix" to Curated(0xFF52FBF0, 0xFF054E4E, 0xFF1B1F24, 0xFFE8D9B5, Icons.Rounded.Terminal),
            "marvel" to Curated(0xFFFF6B7E, 0xFF6E0C1E, 0xFF2B1626, 0xFFFFCF99, Icons.Rounded.Bolt),
            "dc" to Curated(0xFF599DE2, 0xFF2F5F9E, 0xFF1C2230, 0xFFF3EBC8, Icons.Rounded.LocationCity),
            "movies-2000s" to Curated(0xFFB7A9FE, 0xFF7166B3, 0xFF23233F, 0xFFFFE0B8, Icons.Rounded.Movie),
            "entertainment" to Curated(0xFFE58F3C, 0xFFAD5837, 0xFF3B1A22, 0xFFFFE9B0, Icons.Rounded.TheaterComedy),
            "pop-culture" to Curated(0xFFF888D7, 0xFFB21B52, 0xFF3A1230, 0xFFFFE27A, Icons.Rounded.Whatshot),
            "big-bang-theory" to Curated(0xFFE989A7, 0xFF9E4C5C, 0xFF2C2A4A, 0xFFFFE3A3, Icons.Rounded.Hub),
            "battlestar-galactica" to Curated(0xFF97AFE3, 0xFF646B87, 0xFF1A2130, 0xFFF7D3A6, Icons.Rounded.SatelliteAlt),
            "breaking-bad" to Curated(0xFFDAD154, 0xFF7D6946, 0xFF2F3B1F, 0xFFF5E08A, Icons.Rounded.Biotech),
            "american-history" to Curated(0xFFC88761, 0xFF6F3A24, 0xFF22304F, 0xFFF0DFC0, Icons.Rounded.AccountBalance),
            "world-history" to Curated(0xFFF0B4F0, 0xFF4F1F48, 0xFF2A1D2E, 0xFFE9D3A8, Icons.Rounded.HistoryEdu),
            "geography" to Curated(0xFF7FF18F, 0xFF397E0C, 0xFF1D3322, 0xFFF6E3A1, Icons.Rounded.Public),
            "science" to Curated(0xFFA3EBFF, 0xFF0B5270, 0xFF10314A, 0xFFD4F27A, Icons.Rounded.Science),
            "artificial-intelligence" to Curated(0xFF8788FC, 0xFF4030DC, 0xFF1A1A55, 0xFFA8F0E0, Icons.Rounded.Memory),
            "arts-and-literature" to Curated(0xFFF25D88, 0xFFCE2149, 0xFF2B2238, 0xFFFFE6C7, Icons.Rounded.Palette),
            "sports-and-leisure" to Curated(0xFF7EB7FE, 0xFF1767D4, 0xFF14264F, 0xFFD9F36B, Icons.Rounded.SportsSoccer),
            "international-cuisines" to Curated(0xFFCCAA05, 0xFFB45400, 0xFF3D2314, 0xFFFFE08A, Icons.Rounded.Restaurant),
            "financial-services" to Curated(0xFF62D28A, 0xFF08421C, 0xFF12302A, 0xFFF2D479, Icons.Rounded.Savings),
            "corporate-america" to Curated(0xFFCC83D2, 0xFF94498A, 0xFF241C33, 0xFFFFD3B0, Icons.Rounded.BusinessCenter),
        )

        /** The bundled themes with a look of their own. */
        internal val curatedIds: Set<String> get() = curated.keys

        val Empty = ThemePalettes(emptyMap())

        /** [packs] is every installed theme as (id, name). */
        fun of(packs: List<Pair<String, String>>): ThemePalettes {
            val result = HashMap<String, ThemePalette>()
            val takenHues = ArrayList<Int>()
            for ((id, name) in packs) {
                val c = curated[id] ?: continue
                val (highlight, support) = listOf(c.second, c.third)
                    .sortedByDescending { PaletteMath.luminance((it and 0xFFFFFF).toInt()) }
                result[id] = ThemePalette(Color(c.neon), Color(c.primary), Color(highlight), Color(support), c.icon, c.accentIcon, initialOf(name))
                takenHues += PaletteMath.hueOf((c.neon and 0xFFFFFF).toInt())
            }
            val others = packs.filter { it.first !in result }
            val hues = PaletteMath.assignHues(others.map { it.first }, takenHues)
            for ((id, name) in others) result[id] = generated(id, name, hues.getValue(id))
            return ThemePalettes(result)
        }

        private fun generated(id: String, name: String, hue: Int): ThemePalette {
            val g = PaletteMath.paletteFor(hue)
            return ThemePalette(
                neon = opaque(g.neon),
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
