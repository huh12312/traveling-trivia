package io.github.huh12312.travelingtrivia.ui.game

import kotlin.test.Test
import kotlin.test.assertEquals

class RevealScrollTest {
    @Test
    fun `stays where it is when the right answer is in view`() {
        assertEquals(0, RevealScroll.target(current = 0, viewport = 500, correct = 300..400, pick = null))
        assertEquals(120, RevealScroll.target(current = 120, viewport = 500, correct = 300..400, pick = 450..550))
    }

    @Test
    fun `moves no further than it has to`() {
        assertEquals(100, RevealScroll.target(current = 0, viewport = 500, correct = 500..600, pick = null))
        assertEquals(200, RevealScroll.target(current = 400, viewport = 500, correct = 200..300, pick = null))
    }

    @Test
    fun `keeps the player's own pick in view with it when both fit`() {
        assertEquals(200, RevealScroll.target(current = 0, viewport = 500, correct = 300..400, pick = 600..700))
    }

    @Test
    fun `lets the pick go when they do not both fit`() {
        assertEquals(0, RevealScroll.target(current = 0, viewport = 250, correct = 100..200, pick = 600..700))
    }
}
