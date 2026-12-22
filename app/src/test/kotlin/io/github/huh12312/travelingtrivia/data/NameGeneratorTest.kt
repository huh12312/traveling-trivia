package io.github.huh12312.travelingtrivia.data

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NameGeneratorTest {
    @Test
    fun `random names are adjective plus animal and fit a scoreboard row`() {
        repeat(200) { seed ->
            val name = NameGenerator.random(Random(seed))
            assertEquals(2, name.split(" ").size, name)
            assertTrue(name.length <= NameGenerator.MAX_LENGTH, name)
            assertEquals(name, NameGenerator.clean(name))
        }
    }

    @Test
    fun `cleaning trims, collapses spaces and caps the length`() {
        assertEquals("Sam Gamgee", NameGenerator.clean("  Sam \n  Gamgee "))
        assertEquals("", NameGenerator.clean("   "))
        assertEquals(NameGenerator.MAX_LENGTH, NameGenerator.clean("x".repeat(60)).length)
    }
}
