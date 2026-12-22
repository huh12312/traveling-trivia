package io.github.huh12312.travelingtrivia.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerLooksTest {
    private fun room(vararg names: String) = names.mapIndexed { i, n -> "id$i-$n" to n }

    @Test
    fun `a full room gets eight different colours`() {
        // Ids that all hash alike are the worst case.
        val clashing = listOf("Aa" + "Aa" + "Aa", "AaAaBB", "AaBBAa", "AaBBBB", "BBAaAa", "BBAaBB", "BBBBAa", "BBBBBB")
        assertEquals(1, clashing.map { it.hashCode() }.toSet().size)
        assertEquals(8, PlayerLooks.assign(clashing.map { it to "Sam" }).values.map { it.rgb }.toSet().size)
    }

    @Test
    fun `clashing initials grow to two letters`() {
        assertEquals(listOf("DS", "De", "F"), PlayerLooks.assign(room("Daring Stoat", "dev", "Fay")).values.map { it.letters })
        // The app's suggested names are two words that often share a first letter.
        assertEquals(listOf("PS", "PW"), PlayerLooks.assign(room("Plucky Seal", "plucky  wren")).values.map { it.letters })
    }

    @Test
    fun `odd names still get a letter`() {
        assertEquals("?", PlayerLooks.letters("  ", 2))
        assertEquals("X", PlayerLooks.letters("x", 2))
        assertEquals("\uD83D\uDE00", PlayerLooks.letters("\uD83D\uDE00Sam", 1))
    }
}
