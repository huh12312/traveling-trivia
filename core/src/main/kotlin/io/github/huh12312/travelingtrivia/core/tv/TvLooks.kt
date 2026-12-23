package io.github.huh12312.travelingtrivia.core.tv

internal data class TvLook(val color: String, val letters: String)

/**
 * Avatar colours and letters, worked out exactly as the app does (`PlayerLooks` in `:app`) so that a player looks the
 * same on the TV and on every phone. Change one and the other has to follow.
 */
internal object TvLooks {
    /** What the app makes of its hues 0, 25, 50, 125, 185, 220, 265 and 315. */
    private val COLORS = listOf("#B12F2F", "#A9612D", "#817122", "#22812A", "#248189", "#2F5BB1", "#652FB1", "#B12F91")

    /** @param players id and name, in join order */
    fun assign(players: List<Pair<String, String>>): Map<String, TvLook> {
        val used = mutableSetOf<Int>()
        val initials = players.groupingBy { (_, name) -> letters(name, 1) }.eachCount()
        return players.associate { (id, name) ->
            val preferred = Math.floorMod(id.hashCode(), COLORS.size)
            val slot = COLORS.indices.map { (preferred + it) % COLORS.size }.firstOrNull { it !in used } ?: preferred
            used += slot
            val one = letters(name, 1)
            id to TvLook(COLORS[slot], if (initials.getValue(one) > 1) twoLetters(name) else one)
        }
    }

    private fun twoLetters(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return if (words.size < 2) letters(name, 2) else letters(words[0], 1) + letters(words[1], 1)
    }

    private fun letters(name: String, count: Int): String {
        val clean = name.trim()
        if (clean.isEmpty()) return "?"
        val end = clean.offsetByCodePoints(0, minOf(count, clean.codePointCount(0, clean.length)))
        return clean.substring(0, end).trim().replaceFirstChar { it.uppercase() }
    }
}
