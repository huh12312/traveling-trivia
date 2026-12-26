package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.BusinessCenter
import androidx.compose.material.icons.rounded.Castle
import androidx.compose.material.icons.rounded.Cottage
import androidx.compose.material.icons.rounded.CrueltyFree
import androidx.compose.material.icons.rounded.Cyclone
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Egg
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Fence
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Forest
import androidx.compose.material.icons.rounded.Fort
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.HowToVote
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Rocket
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SportsBasketball
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SportsFootball
import androidx.compose.material.icons.rounded.SportsScore
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.SportsTennis
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Weekend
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

        /** docs/DESIGN.md section 2, "Bundled themes". Keyed by pack id; adding a row is all a new bundled theme needs, and it may come before its pack. */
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
            "sports-and-leisure" to Curated(0xFF7EB7FE, 0xFF1767D4, 0xFF14264F, 0xFFD9F36B, Icons.Rounded.SportsTennis),
            "international-cuisines" to Curated(0xFFCCAA05, 0xFFB45400, 0xFF3D2314, 0xFFFFE08A, Icons.Rounded.Restaurant),
            "financial-services" to Curated(0xFF62D28A, 0xFF08421C, 0xFF12302A, 0xFFF2D479, Icons.Rounded.Savings),
            "corporate-america" to Curated(0xFFCC83D2, 0xFF94498A, 0xFF241C33, 0xFFFFD3B0, Icons.Rounded.BusinessCenter),
            "edm-2010s" to Curated(0xFFC06BFE, 0xFF5A17D2, 0xFF1E1238, 0xFFB8F5E6, Icons.Rounded.Headphones),
            "classic-rock" to Curated(0xFFFB9A61, 0xFF7E3E1A, 0xFF2A1A16, 0xFFF3DDB0, Icons.Rounded.Speaker),
            "pop-hits" to Curated(0xFFE099D8, 0xFFC2197B, 0xFF33143A, 0xFFFFE3C2, Icons.Rounded.MusicNote),
            "hip-hop" to Curated(0xFFA9E842, 0xFF5A6709, 0xFF22261A, 0xFFF2E3B3, Icons.Rounded.Mic),
            "pop-culture-80s" to Curated(0xFFEE56FD, 0xFF8F0FA2, 0xFF25123F, 0xFFBDF3F0, Icons.Rounded.Radio),
            "pop-culture-90s" to Curated(0xFF1DE499, 0xFF0C5B21, 0xFF16283A, 0xFFFFD9C2, Icons.Rounded.Album),
            "star-wars" to Curated(0xFFC9DBFF, 0xFF5D6470, 0xFF171B26, 0xFFF6E2CF, Icons.Rounded.Stars),
            "friends" to Curated(0xFFB381FF, 0xFF6C46AA, 0xFF2B2140, 0xFFF7DFC1, Icons.Rounded.LocalCafe),
            "the-office" to Curated(0xFFA8D8C8, 0xFF39675E, 0xFF1D2B2C, 0xFFF4EBD2, Icons.Rounded.Print),
            "game-of-thrones" to Curated(0xFFFC7C22, 0xFF8A2C0D, 0xFF261A1A, 0xFFE6DFD3, Icons.Rounded.Fort),
            "the-simpsons" to Curated(0xFFFFE753, 0xFF966C1E, 0xFF36281A, 0xFFFFF0C9, Icons.Rounded.Weekend),
            "video-games" to Curated(0xFF7D99F2, 0xFF3351B8, 0xFF171E40, 0xFFC6F5DA, Icons.Rounded.Gamepad),
            "general-knowledge" to Curated(0xFFE3FF2E, 0xFF48591D, 0xFF20281A, 0xFFFBEBB5, Icons.Rounded.Lightbulb),
            "animals" to Curated(0xFFFFCE1F, 0xFF856A03, 0xFF30280F, 0xFFFFF1C4, Icons.Rounded.CrueltyFree),
            "space" to Curated(0xFFD886FE, 0xFF59228B, 0xFF170F2E, 0xFFFFE1B0, Icons.Rounded.Rocket),
            "mythology" to Curated(0xFFF3ECB8, 0xFF6A6253, 0xFF2A2622, 0xFFF2E6C6, Icons.Rounded.Thunderstorm),
            "human-body" to Curated(0xFFEFB99A, 0xFF8F3A4F, 0xFF33161F, 0xFFFFDCCB, Icons.Rounded.MonitorHeart),
            "technology" to Curated(0xFF79CAA8, 0xFF116F5E, 0xFF10292B, 0xFFE3F5B8, Icons.Rounded.Devices),
            "nfl" to Curated(0xFFC98F3E, 0xFF66451F, 0xFF2B1D12, 0xFFF5E9D0, Icons.Rounded.SportsFootball),
            "soccer" to Curated(0xFF58FDB7, 0xFF13703E, 0xFF12291F, 0xFFF3F0C4, Icons.Rounded.SportsSoccer),
            "bluey" to Curated(0xFFA6CBFF, 0xFF2F6FB5, 0xFF14233F, 0xFFFFE3B8, Icons.Rounded.Cottage),
            "the-mummy" to Curated(0xFFBFBBA3, 0xFF7A6A3A, 0xFF2A2418, 0xFFF4E6C2, Icons.Rounded.Explore),
            "corporate-jargon" to Curated(0xFF2693FF, 0xFF1D5FBF, 0xFF121E3A, 0xFFFFDDB8, Icons.Rounded.Forum),
            "studio-ghibli" to Curated(0xFF30BA3C, 0xFF2F6B3A, 0xFF1B2A1E, 0xFFF3E9C6, Icons.Rounded.Forest),
            "avatar-the-last-airbender" to Curated(0xFFF3F6FF, 0xFFA8501A, 0xFF2B1A12, 0xFFDCE9F5, Icons.Rounded.Air),
            "spongebob" to Curated(0xFF24F684, 0xFF0B7A4B, 0xFF0F2A2A, 0xFFFFE49A, Icons.Rounded.BubbleChart),
            "jurassic-park" to Curated(0xFF9CFF2A, 0xFF3F6212, 0xFF1F2414, 0xFFFFC857, Icons.Rounded.Fence),
            "indiana-jones" to Curated(0xFFFFFFDE, 0xFF7A4A22, 0xFF2A1C12, 0xFFF2DDB0, Icons.Rounded.Map),
            "movies-90s" to Curated(0xFF00CFE1, 0xFF6A2FA0, 0xFF1C1638, 0xFF9BF0F2, Icons.Rounded.Videocam),
            "star-trek" to Curated(0xFF06C9AE, 0xFF1D4E8C, 0xFF101F2B, 0xFFF4E9C8, Icons.Rounded.Flare),
            "stranger-things" to Curated(0xFFFFFF87, 0xFF8E1B1B, 0xFF1E1418, 0xFFFFF3A6, Icons.Rounded.FlashlightOn),
            "minecraft" to Curated(0xFF87DB4B, 0xFF4F5A63, 0xFF20262B, 0xFFFFD98A, Icons.Rounded.ViewInAr),
            "the-beatles" to Curated(0xFF45C3FF, 0xFF2B4C9B, 0xFF161B36, 0xFFFFE066, Icons.Rounded.Piano),
            "nba" to Curated(0xFFFFAE1E, 0xFFA8430F, 0xFF2B1810, 0xFFFFD9A0, Icons.Rounded.SportsBasketball),
            "dinosaurs" to Curated(0xFF63A812, 0xFF4A6B0F, 0xFF23281A, 0xFFF4D27A, Icons.Rounded.Egg),
            "us-presidents" to Curated(0xFF0CB1FC, 0xFF1F3F7A, 0xFF141C33, 0xFFF4EBD0, Icons.Rounded.HowToVote),
            "words-and-language" to Curated(0xFFFF28FF, 0xFFA0238F, 0xFF2A1633, 0xFFFFF1C9, Icons.Rounded.Translate),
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
