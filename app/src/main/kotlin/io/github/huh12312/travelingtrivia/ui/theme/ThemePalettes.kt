package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BusinessCenter
import androidx.compose.material.icons.rounded.CrueltyFree
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Egg
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.HowToVote
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Rocket
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SportsBasketball
import androidx.compose.material.icons.rounded.SportsFootball
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.SportsTennis
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Videocam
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

    /** [neon] toned down for a badge among many others ([PaletteMath.calm]). */
    val calm: Color = opaque(PaletteMath.calm(neon.toArgb() and 0xFFFFFF))
}

/** The hand-picked look of a bundled theme: the colours in the order the design table lists them, and an icon. */
class ThemeLook(
    val neon: Long,
    val primary: Long,
    val second: Long,
    val third: Long,
    val icon: ImageVector,
    val accentIcon: ImageVector? = null,
)

/**
 * Palettes for every installed theme, keyed by pack id. Packs in [curated], or among the looks that the edition adds, get their hand-picked look;
 * every other pack gets a hue from the hash rule, stepping away from hues already in use.
 */
@Immutable
class ThemePalettes private constructor(private val byId: Map<String, ThemePalette>) {
    operator fun get(packId: String, name: String = packId): ThemePalette =
        byId[packId] ?: generated(packId, name, PaletteMath.baseHue(packId))

    companion object {
        /** docs/DESIGN.md section 2, "Bundled themes". Keyed by pack id; adding a row is all a new bundled theme needs, and it may come before its pack. Themes that not every edition has are in `MoreLooks`. */
        private val curated: Map<String, ThemeLook> = mapOf(
            "movies-2000s" to ThemeLook(0xFFB7A9FE, 0xFF7166B3, 0xFF23233F, 0xFFFFE0B8, Icons.Rounded.Movie),
            "entertainment" to ThemeLook(0xFFE58F3C, 0xFFAD5837, 0xFF3B1A22, 0xFFFFE9B0, Icons.Rounded.TheaterComedy),
            "pop-culture" to ThemeLook(0xFFF888D7, 0xFFB21B52, 0xFF3A1230, 0xFFFFE27A, Icons.Rounded.Whatshot),
            "american-history" to ThemeLook(0xFFC88761, 0xFF6F3A24, 0xFF22304F, 0xFFF0DFC0, Icons.Rounded.AccountBalance),
            "world-history" to ThemeLook(0xFFF0B4F0, 0xFF4F1F48, 0xFF2A1D2E, 0xFFE9D3A8, Icons.Rounded.HistoryEdu),
            "geography" to ThemeLook(0xFF7FF18F, 0xFF397E0C, 0xFF1D3322, 0xFFF6E3A1, Icons.Rounded.Public),
            "science" to ThemeLook(0xFFA3EBFF, 0xFF0B5270, 0xFF10314A, 0xFFD4F27A, Icons.Rounded.Science),
            "artificial-intelligence" to ThemeLook(0xFF8788FC, 0xFF4030DC, 0xFF1A1A55, 0xFFA8F0E0, Icons.Rounded.Memory),
            "arts-and-literature" to ThemeLook(0xFFF25D88, 0xFFCE2149, 0xFF2B2238, 0xFFFFE6C7, Icons.Rounded.Palette),
            "sports-and-leisure" to ThemeLook(0xFF7EB7FE, 0xFF1767D4, 0xFF14264F, 0xFFD9F36B, Icons.Rounded.SportsTennis),
            "international-cuisines" to ThemeLook(0xFFCCAA05, 0xFFB45400, 0xFF3D2314, 0xFFFFE08A, Icons.Rounded.Restaurant),
            "financial-services" to ThemeLook(0xFF62D28A, 0xFF08421C, 0xFF12302A, 0xFFF2D479, Icons.Rounded.Savings),
            "corporate-america" to ThemeLook(0xFFCC83D2, 0xFF94498A, 0xFF241C33, 0xFFFFD3B0, Icons.Rounded.BusinessCenter),
            "edm-2010s" to ThemeLook(0xFFC06BFE, 0xFF5A17D2, 0xFF1E1238, 0xFFB8F5E6, Icons.Rounded.Headphones),
            "classic-rock" to ThemeLook(0xFFFB9A61, 0xFF7E3E1A, 0xFF2A1A16, 0xFFF3DDB0, Icons.Rounded.Speaker),
            "pop-hits" to ThemeLook(0xFFE099D8, 0xFFC2197B, 0xFF33143A, 0xFFFFE3C2, Icons.Rounded.MusicNote),
            "hip-hop" to ThemeLook(0xFFA9E842, 0xFF5A6709, 0xFF22261A, 0xFFF2E3B3, Icons.Rounded.Mic),
            "pop-culture-80s" to ThemeLook(0xFFEE56FD, 0xFF8F0FA2, 0xFF25123F, 0xFFBDF3F0, Icons.Rounded.Radio),
            "pop-culture-90s" to ThemeLook(0xFF1DE499, 0xFF0C5B21, 0xFF16283A, 0xFFFFD9C2, Icons.Rounded.Album),
            "video-games" to ThemeLook(0xFF7D99F2, 0xFF3351B8, 0xFF171E40, 0xFFC6F5DA, Icons.Rounded.Gamepad),
            "general-knowledge" to ThemeLook(0xFFE3FF2E, 0xFF48591D, 0xFF20281A, 0xFFFBEBB5, Icons.Rounded.Lightbulb),
            "animals" to ThemeLook(0xFFFFCE1F, 0xFF856A03, 0xFF30280F, 0xFFFFF1C4, Icons.Rounded.CrueltyFree),
            "space" to ThemeLook(0xFFD886FE, 0xFF59228B, 0xFF170F2E, 0xFFFFE1B0, Icons.Rounded.Rocket),
            "mythology" to ThemeLook(0xFFF3ECB8, 0xFF6A6253, 0xFF2A2622, 0xFFF2E6C6, Icons.Rounded.Thunderstorm),
            "human-body" to ThemeLook(0xFFEFB99A, 0xFF8F3A4F, 0xFF33161F, 0xFFFFDCCB, Icons.Rounded.MonitorHeart),
            "technology" to ThemeLook(0xFF79CAA8, 0xFF116F5E, 0xFF10292B, 0xFFE3F5B8, Icons.Rounded.Devices),
            "nfl" to ThemeLook(0xFFC98F3E, 0xFF66451F, 0xFF2B1D12, 0xFFF5E9D0, Icons.Rounded.SportsFootball),
            "soccer" to ThemeLook(0xFF58FDB7, 0xFF13703E, 0xFF12291F, 0xFFF3F0C4, Icons.Rounded.SportsSoccer),
            "corporate-jargon" to ThemeLook(0xFF2693FF, 0xFF1D5FBF, 0xFF121E3A, 0xFFFFDDB8, Icons.Rounded.Forum),
            "movies-90s" to ThemeLook(0xFF00CFE1, 0xFF6A2FA0, 0xFF1C1638, 0xFF9BF0F2, Icons.Rounded.Videocam),
            "nba" to ThemeLook(0xFFFFAE1E, 0xFFA8430F, 0xFF2B1810, 0xFFFFD9A0, Icons.Rounded.SportsBasketball),
            "dinosaurs" to ThemeLook(0xFF63A812, 0xFF4A6B0F, 0xFF23281A, 0xFFF4D27A, Icons.Rounded.Egg),
            "us-presidents" to ThemeLook(0xFF0CB1FC, 0xFF1F3F7A, 0xFF141C33, 0xFFF4EBD0, Icons.Rounded.HowToVote),
            "words-and-language" to ThemeLook(0xFFFF28FF, 0xFFA0238F, 0xFF2A1633, 0xFFFFF1C9, Icons.Rounded.Translate),
        )

        /** The bundled themes with a look of their own. */
        internal val curatedIds: Set<String> get() = curated.keys

        val Empty = ThemePalettes(emptyMap())

        /** [packs] is every installed theme as (id, name), [more] the looks from [Edition.looks][io.github.huh12312.travelingtrivia.Edition.looks]. */
        fun of(packs: List<Pair<String, String>>, more: Map<String, ThemeLook> = emptyMap()): ThemePalettes {
            val result = HashMap<String, ThemePalette>()
            val takenHues = ArrayList<Int>()
            for ((id, name) in packs) {
                val c = curated[id] ?: more[id] ?: continue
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
