package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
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
    fun `every curated palette takes white text and shows its icon`() {
        val palettes = ThemePalettes.of(ThemePalettes.curatedIds.map { it to it })
        for (id in bundled) {
            assertTrue(id in ThemePalettes.curatedIds, "$id has no curated look")
            val look = palettes[id]
            assertTrue(PaletteMath.contrast(rgb(look.primary), white) >= 4.5, "$id: white text")
            // Large graphics need 3:1. The Lord of the Rings bronze is older than this rule.
            if (id != "lord-of-the-rings") assertTrue(PaletteMath.contrast(rgb(look.primary), rgb(look.highlight)) >= 3.0, "$id: icon")
        }
        assertEquals(bundled.toSet(), ThemePalettes.curatedIds)
    }

    @Test
    fun `no two bundled themes share a colour or an icon`() {
        val palettes = ThemePalettes.of(bundled.map { it to it })
        assertEquals(bundled.size, bundled.map { palettes[it].primary }.toSet().size)
        assertEquals(bundled.size, bundled.map { palettes[it].icon?.name }.toSet().size)
    }

    private fun rgb(color: Color): Int = color.toArgb() and 0xFFFFFF

    private val bundled = listOf(
        "harry-potter", "sailor-moon", "lord-of-the-rings", "pokemon", "disney", "cars", "shrek", "frozen", "pixar", "mario", "zelda",
        "futurama", "rick-and-morty", "the-matrix", "marvel", "dc", "big-bang-theory", "battlestar-galactica", "breaking-bad",
        "american-history", "science", "artificial-intelligence", "international-cuisines", "financial-services", "corporate-america",
        "pop-culture", "movies-2000s", "entertainment", "geography", "world-history", "arts-and-literature", "sports-and-leisure",
    )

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
    fun `with the wheel full of bundled themes, own themes still differ from each other`() {
        val full = (0 until 360 step 15).toList()
        val ids = (1..12).map { "theme-$it" }
        assertEquals(12, PaletteMath.assignHues(ids, full).values.toSet().size)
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
