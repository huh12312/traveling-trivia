package io.github.huh12312.travelingtrivia.ui.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PaletteMathTest {
    private val white = 0xFFFFFF

    @Test
    fun `base hue is stable and lands on a 30 degree slot`() {
        for (id in listOf("studio-ghibli", "star-wars", "doctor-who", "a", "")) {
            val hue = PaletteMath.baseHue(id)
            assertEquals(hue, PaletteMath.baseHue(id))
            assertTrue(hue in 0..330 && hue % 30 == 0, "hue $hue for '$id'")
        }
        // Pinned: String.hashCode is specified by the JLS, so this must never drift between devices.
        assertEquals(Math.floorMod("studio-ghibli".hashCode(), 12) * 30, PaletteMath.baseHue("studio-ghibli"))
    }

    @Test
    fun `hue distance wraps around the wheel`() {
        assertEquals(20, PaletteMath.hueDistance(350, 10))
        assertEquals(180, PaletteMath.hueDistance(0, 180))
        assertEquals(0, PaletteMath.hueDistance(360, 0))
    }

    @Test
    fun `every generated primary takes white text at 4_5 to 1`() {
        for (hue in 0 until 360 step 5) {
            val p = PaletteMath.paletteFor(hue)
            assertTrue(PaletteMath.contrast(p.primary, white) >= 4.5, "hue $hue contrast ${PaletteMath.contrast(p.primary, white)}")
        }
    }

    @Test
    fun `the launch palettes take white text too`() {
        val launch = mapOf(
            "harry-potter" to 0x1E2A4A, "sailor-moon" to 0xC73A7C, "lord-of-the-rings" to 0x4F6B3A,
            "pokemon" to 0x2A7D3C, "disney" to 0x5B3FA8,
            "cars" to 0x3A3F47, "shrek" to 0x5F7318, "frozen" to 0x1F6CA6,
            "pixar" to 0x0E7C86, "mario" to 0xB52B2B, "zelda" to 0x8A5A1C,
        )
        for ((id, rgb) in launch) assertTrue(PaletteMath.contrast(rgb, white) >= 4.5, id)
    }

    @Test
    fun `a new theme steps past hues that are already taken`() {
        val id = "studio-ghibli"
        val base = PaletteMath.baseHue(id)
        assertEquals(base, PaletteMath.assignHues(listOf(id), emptyList()).getValue(id))
        // A neighbour 10 degrees below: one 30 degree step clears it.
        assertEquals((base + 30) % 360, PaletteMath.assignHues(listOf(id), listOf(base - 10)).getValue(id))
        // A neighbour 10 degrees above is still too close after one step, so it takes two.
        assertEquals((base + 60) % 360, PaletteMath.assignHues(listOf(id), listOf(base + 10)).getValue(id))
        assertEquals((base + 60) % 360, PaletteMath.assignHues(listOf(id), listOf(base, base + 30)).getValue(id))
    }

    @Test
    fun `themes that hash to the same slot get different hues`() {
        // Find two ids sharing a slot rather than hard-coding a coincidence.
        val ids = (1..200).map { "theme-$it" }
        val (a, b) = ids.groupBy { PaletteMath.baseHue(it) }.values.first { it.size >= 2 }.take(2)
        val hues = PaletteMath.assignHues(listOf(a, b), emptyList())
        assertTrue(PaletteMath.hueDistance(hues.getValue(a), hues.getValue(b)) >= 30)
    }

    @Test
    fun `assignment does not depend on the order themes are listed in`() {
        val ids = listOf("zelda", "star-wars", "doctor-who", "marvel")
        val taken = listOf(222, 332, 94)
        assertEquals(PaletteMath.assignHues(ids, taken), PaletteMath.assignHues(ids.reversed(), taken))
    }

    @Test
    fun `more themes than slots still terminates and gives everyone a hue`() {
        val ids = (1..40).map { "theme-$it" }
        val hues = PaletteMath.assignHues(ids, emptyList())
        assertEquals(40, hues.size)
        assertTrue(hues.values.all { it in 0..330 && it % 30 == 0 })
        // The first twelve handed out are all different.
        assertEquals(12, hues.values.toSet().size)
    }

    @Test
    fun `hue of a colour round-trips through hsl`() {
        for (hue in listOf(0, 30, 120, 210, 300)) {
            assertEquals(hue.toDouble(), PaletteMath.hueOf(PaletteMath.hslToRgb(hue.toDouble(), 0.6, 0.4)).toDouble(), 1.0)
        }
        assertEquals(0xFF0000, PaletteMath.hslToRgb(0.0, 1.0, 0.5))
        assertEquals(21.0, PaletteMath.contrast(0x000000, white), 0.01)
    }
}
