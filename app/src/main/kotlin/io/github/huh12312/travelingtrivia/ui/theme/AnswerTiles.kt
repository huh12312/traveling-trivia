package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * One answer's colour in one scheme: [edge] outlines the tile and fills its badge, [fill] is what the tile encloses, and [ink]
 * is for whatever is drawn on [edge].
 */
@Immutable
data class TileColors(val edge: Color, val fill: Color, val ink: Color)

/**
 * The four answer tiles (docs/DESIGN.md section 2): tinted, with an outline in their own colour, which floods the tile once it is
 * picked. Every tile carries its letter inside its own badge shape so colour is never the only cue.
 */
enum class AnswerTileStyle(val letter: String, neon: Int, daylight: Int, val badge: Shape) {
    A("A", 0x2E9BFF, 0x1533C9, CircleShape),
    B("B", 0xFFD61F, 0x7D5C00, HexagonShape),
    C("C", 0xFF35A8, 0x7A0550, RoundedCornerShape(5.dp)),
    D("D", 0xBCF8FF, 0x007894, FourPointStarShape),
    ;

    val dark = TileColors(opaque(neon), opaque(PaletteMath.unlit(neon)), Color(0xFF050A14))
    val light = TileColors(opaque(daylight), opaque(PaletteMath.tinted(daylight)), Color.White)

    companion object {
        fun forIndex(index: Int): AnswerTileStyle = entries[index.mod(entries.size)]
    }
}

internal fun opaque(rgb: Int) = Color(0xFF000000 or rgb.toLong())

/** A flat-topped regular hexagon filling the bounds. */
val HexagonShape: Shape = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r = minOf(cx, cy)
    for (i in 0 until 6) {
        val angle = PI / 3 * i
        val x = cx + r * cos(angle).toFloat()
        val y = cy + r * sin(angle).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** A four-point star with softly pinched sides, tall enough inside to hold a letter. */
val FourPointStarShape: Shape = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val outer = minOf(cx, cy)
    val inner = outer * 0.56f
    for (i in 0 until 8) {
        val r = if (i % 2 == 0) outer else inner
        val angle = -PI / 2 + PI / 4 * i
        val x = cx + r * cos(angle).toFloat()
        val y = cy + r * sin(angle).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}
