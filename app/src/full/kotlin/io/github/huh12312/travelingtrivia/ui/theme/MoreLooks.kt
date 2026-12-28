package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.Castle
import androidx.compose.material.icons.rounded.Cottage
import androidx.compose.material.icons.rounded.Cyclone
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Fence
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Forest
import androidx.compose.material.icons.rounded.Fort
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SportsScore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Weekend

/** The looks of the themes in content/more, which only this edition comes with. docs/DESIGN.md section 2, "Bundled themes". */
internal val MoreLooks: Map<String, ThemeLook> = mapOf(
    "harry-potter" to ThemeLook(0xFFFEDB74, 0xFF1E2A4A, 0xFFD9A441, 0xFFEBDDB8, Icons.Rounded.AutoFixHigh),
    "sailor-moon" to ThemeLook(0xFFFFA8D0, 0xFFC73A7C, 0xFF1B1F5E, 0xFFFFE9A8, Icons.Rounded.Bedtime, Icons.Rounded.Star),
    "lord-of-the-rings" to ThemeLook(0xFF71AB57, 0xFF4F6B3A, 0xFF2E3436, 0xFFD9953F, Icons.Rounded.Landscape),
    "pokemon" to ThemeLook(0xFF35BB6E, 0xFF2A7D3C, 0xFFF6C945, 0xFF1F7A99, Icons.Rounded.Pets),
    "disney" to ThemeLook(0xFF9F99FE, 0xFF5B3FA8, 0xFF1D1B4C, 0xFFF4D58D, Icons.Rounded.AutoAwesome),
    "cars" to ThemeLook(0xFFFB6106, 0xFF3A3F47, 0xFFD9412B, 0xFFF4C542, Icons.Rounded.SportsScore),
    "shrek" to ThemeLook(0xFFADC806, 0xFF5F7318, 0xFF3A2E1E, 0xFFE9D97A, Icons.Rounded.Castle),
    "frozen" to ThemeLook(0xFF09BBCF, 0xFF1F6CA6, 0xFF14284B, 0xFFDDF1FA, Icons.Rounded.AcUnit),
    "pixar" to ThemeLook(0xFF33E9D9, 0xFF0E7C86, 0xFF17324A, 0xFFFFD166, Icons.Rounded.SmartToy),
    "mario" to ThemeLook(0xFFFF9083, 0xFFB52B2B, 0xFF5A3A22, 0xFFF7C948, Icons.Rounded.SportsEsports),
    "zelda" to ThemeLook(0xFF80E8C1, 0xFF8A5A1C, 0xFF1F3A2E, 0xFFBFE3D0, Icons.Rounded.Shield),
    "futurama" to ThemeLook(0xFFFFAF73, 0xFFD3340A, 0xFF3B1D4A, 0xFFC9F2E7, Icons.Rounded.RocketLaunch),
    "rick-and-morty" to ThemeLook(0xFFE06ACF, 0xFFB21FA6, 0xFF2A1540, 0xFFFFD9A0, Icons.Rounded.Cyclone),
    "the-matrix" to ThemeLook(0xFF52FBF0, 0xFF054E4E, 0xFF1B1F24, 0xFFE8D9B5, Icons.Rounded.Terminal),
    "marvel" to ThemeLook(0xFFFF6B7E, 0xFF6E0C1E, 0xFF2B1626, 0xFFFFCF99, Icons.Rounded.Bolt),
    "dc" to ThemeLook(0xFF599DE2, 0xFF2F5F9E, 0xFF1C2230, 0xFFF3EBC8, Icons.Rounded.LocationCity),
    "big-bang-theory" to ThemeLook(0xFFE989A7, 0xFF9E4C5C, 0xFF2C2A4A, 0xFFFFE3A3, Icons.Rounded.Hub),
    "battlestar-galactica" to ThemeLook(0xFF97AFE3, 0xFF646B87, 0xFF1A2130, 0xFFF7D3A6, Icons.Rounded.SatelliteAlt),
    "breaking-bad" to ThemeLook(0xFFDAD154, 0xFF7D6946, 0xFF2F3B1F, 0xFFF5E08A, Icons.Rounded.Biotech),
    "star-wars" to ThemeLook(0xFFC9DBFF, 0xFF5D6470, 0xFF171B26, 0xFFF6E2CF, Icons.Rounded.Stars),
    "friends" to ThemeLook(0xFFB381FF, 0xFF6C46AA, 0xFF2B2140, 0xFFF7DFC1, Icons.Rounded.LocalCafe),
    "the-office" to ThemeLook(0xFFA8D8C8, 0xFF39675E, 0xFF1D2B2C, 0xFFF4EBD2, Icons.Rounded.Print),
    "game-of-thrones" to ThemeLook(0xFFFC7C22, 0xFF8A2C0D, 0xFF261A1A, 0xFFE6DFD3, Icons.Rounded.Fort),
    "the-simpsons" to ThemeLook(0xFFFFE753, 0xFF966C1E, 0xFF36281A, 0xFFFFF0C9, Icons.Rounded.Weekend),
    "bluey" to ThemeLook(0xFFA6CBFF, 0xFF2F6FB5, 0xFF14233F, 0xFFFFE3B8, Icons.Rounded.Cottage),
    "the-mummy" to ThemeLook(0xFFBFBBA3, 0xFF7A6A3A, 0xFF2A2418, 0xFFF4E6C2, Icons.Rounded.Explore),
    "studio-ghibli" to ThemeLook(0xFF30BA3C, 0xFF2F6B3A, 0xFF1B2A1E, 0xFFF3E9C6, Icons.Rounded.Forest),
    "avatar-the-last-airbender" to ThemeLook(0xFFF3F6FF, 0xFFA8501A, 0xFF2B1A12, 0xFFDCE9F5, Icons.Rounded.Air),
    "spongebob" to ThemeLook(0xFF24F684, 0xFF0B7A4B, 0xFF0F2A2A, 0xFFFFE49A, Icons.Rounded.BubbleChart),
    "jurassic-park" to ThemeLook(0xFF9CFF2A, 0xFF3F6212, 0xFF1F2414, 0xFFFFC857, Icons.Rounded.Fence),
    "indiana-jones" to ThemeLook(0xFFFFFFDE, 0xFF7A4A22, 0xFF2A1C12, 0xFFF2DDB0, Icons.Rounded.Map),
    "star-trek" to ThemeLook(0xFF06C9AE, 0xFF1D4E8C, 0xFF101F2B, 0xFFF4E9C8, Icons.Rounded.Flare),
    "stranger-things" to ThemeLook(0xFFFFFF87, 0xFF8E1B1B, 0xFF1E1418, 0xFFFFF3A6, Icons.Rounded.FlashlightOn),
    "minecraft" to ThemeLook(0xFF87DB4B, 0xFF4F5A63, 0xFF20262B, 0xFFFFD98A, Icons.Rounded.ViewInAr),
    "the-beatles" to ThemeLook(0xFF45C3FF, 0xFF2B4C9B, 0xFF161B36, 0xFFFFE066, Icons.Rounded.Piano),
)
