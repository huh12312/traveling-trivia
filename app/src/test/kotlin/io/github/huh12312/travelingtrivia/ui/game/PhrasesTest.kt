package io.github.huh12312.travelingtrivia.ui.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhrasesTest {
    @Test
    fun `the same question always gets the same phrase`() {
        // Pinned values: the choice must not change between devices or app versions in the same room.
        assertEquals(Math.floorMod("CORRECT/hp-e-001".hashCode(), 5), Phrases.index("hp-e-001", PhrasePool.CORRECT, 5))
        repeat(3) { assertEquals(Phrases.index("hp-e-001", PhrasePool.WRONG, 4), Phrases.index("hp-e-001", PhrasePool.WRONG, 4)) }
    }

    @Test
    fun `every phrase in a pool gets used and none is out of range`() {
        for (size in 1..6) {
            val picks = (1..200).map { Phrases.index("q-%03d".format(it), PhrasePool.STREAK, size) }
            assertEquals((0 until size).toSet(), picks.toSet())
        }
        assertEquals(0, Phrases.index("q", PhrasePool.CLOSE, 0))
    }

    @Test
    fun `the pool follows the outcome`() {
        assertEquals(PhrasePool.CORRECT, Phrases.poolFor(Verdict.CORRECT, 1, close = false))
        assertEquals(PhrasePool.STREAK, Phrases.poolFor(Verdict.CORRECT, 3, close = false))
        assertEquals(PhrasePool.CLOSE, Phrases.poolFor(Verdict.CORRECT, 3, close = true))
        assertEquals(PhrasePool.WRONG, Phrases.poolFor(Verdict.WRONG, 0, close = false))
        assertEquals(PhrasePool.TIME_UP, Phrases.poolFor(Verdict.NO_ANSWER, 0, close = false))
        assertEquals(PhrasePool.WATCHED, Phrases.poolFor(Verdict.WATCHED, 4, close = false))
        assertTrue(PhrasePool.entries.map { it.res }.toSet().size == PhrasePool.entries.size)
    }
}
