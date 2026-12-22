package io.github.huh12312.travelingtrivia.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import io.github.huh12312.travelingtrivia.ui.theme.PaletteMath

/** How one player's avatar looks: a colour nobody else in the room has, and one or two letters. */
data class PlayerLook(val rgb: Int, val letters: String)

/** The looks of everyone in the room being shown. Empty outside a room, where avatars stand alone. */
val LocalPlayerLooks = staticCompositionLocalOf<Map<String, PlayerLook>> { emptyMap() }

object PlayerLooks {
    /** Eight hues, one per seat, picked to look apart rather than evenly spaced: most of the wheel reads as green. */
    private val HUES = listOf(0, 25, 50, 125, 185, 220, 265, 315)

    /**
     * Works out a look per player from ids in join order, so every device agrees. Each id prefers the colour it
     * hashes to and moves along only when an earlier player has it. First letters that clash grow to two.
     */
    fun assign(players: List<Pair<String, String>>): Map<String, PlayerLook> {
        val used = mutableSetOf<Int>()
        val initials = players.groupingBy { (_, name) -> letters(name, 1) }.eachCount()
        return players.associate { (id, name) ->
            val preferred = Math.floorMod(id.hashCode(), HUES.size)
            val slot = HUES.indices.map { (preferred + it) % HUES.size }.firstOrNull { it !in used } ?: preferred
            used += slot
            val length = if (initials.getValue(letters(name, 1)) > 1) 2 else 1
            id to PlayerLook(PaletteMath.paletteFor(HUES[slot]).primary, letters(name, length))
        }
    }

    /** "D", or "De" when [count] is 2; "?" for a blank name. */
    fun letters(name: String, count: Int): String {
        val clean = name.trim()
        if (clean.isEmpty()) return "?"
        // By code point, so an emoji is never cut in half.
        val end = clean.offsetByCodePoints(0, minOf(count, clean.codePointCount(0, clean.length)))
        return clean.substring(0, end).trim().replaceFirstChar { it.uppercase() }
    }
}
