package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The four answer tiles (docs/DESIGN.md section 2). The colours are the same in light and dark, and every
 * tile carries its letter inside its own badge shape so colour is never the only cue.
 */
enum class AnswerTileStyle(val letter: String, val color: Color, val onColor: Color, val badge: Shape) {
    A("A", Color(0xFF1447C8), Color.White, CircleShape),
    B("B", Color(0xFFF7CB2D), Color(0xFF1B1B1F), HexagonShape),
    C("C", Color(0xFFA3172E), Color.White, RoundedCornerShape(5.dp)),
    D("D", Color(0xFF6FD6E8), Color(0xFF1B1B1F), FourPointStarShape),
    ;

    companion object {
        fun forIndex(index: Int): AnswerTileStyle = entries[index.mod(entries.size)]
    }
}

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
