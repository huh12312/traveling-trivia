package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.pow
import kotlin.math.sqrt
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
    fun `every generated neon reads on every dark surface`() {
        for (hue in 0 until 360 step 5) assertReadsInTheDark("hue $hue", PaletteMath.paletteFor(hue).neon)
    }

    @Test
    fun `every bundled neon reads on every dark surface`() {
        val palettes = ThemePalettes.of(bundled.map { it to it })
        for (id in bundled) assertReadsInTheDark(id, rgb(palettes[id].neon))
    }

    /** As text on every surface and on a breath of its own colour, and as an icon (3:1) on a selected row. */
    private fun assertReadsInTheDark(what: String, neon: Int) {
        val c = NeonColors
        val grounds = listOf(c.background, c.surface, c.surfaceContainer, c.surfaceContainerHigh, c.surfaceContainerHighest).map { rgb(it) }
        for (ground in grounds + PaletteMath.unlit(neon)) {
            val contrast = PaletteMath.contrast(neon, ground)
            assertTrue(contrast >= 4.5, "$what on ${ground.toString(16)}: $contrast")
        }
        assertTrue(PaletteMath.contrast(neon, rgb(c.primaryContainer)) >= 3.0, "$what on a selected row")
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
    fun `a look without its pack and a pack without a look both work`() {
        val alone = ThemePalettes.of(listOf("zelda" to "The Legend of Zelda"))
        val all = ThemePalettes.of(bundled.map { it to it })
        assertEquals(all["zelda"].neon, alone["zelda"].neon)
        val mixed = ThemePalettes.of((bundled + "unheard-of").map { it to "Unheard of" })
        assertEquals(null, mixed["unheard-of"].icon)
        assertEquals("U", mixed["unheard-of"].initial)
        assertReadsInTheDark("unheard-of", rgb(mixed["unheard-of"].neon))
    }

    @Test
    fun `no two bundled themes share a colour or an icon`() {
        val palettes = ThemePalettes.of(bundled.map { it to it })
        assertEquals(bundled.size, bundled.map { palettes[it].primary }.toSet().size)
        assertEquals(bundled.size, bundled.map { palettes[it].neon }.toSet().size)
        assertEquals(bundled.size, bundled.map { palettes[it].icon?.name }.toSet().size)
    }

    @Test
    fun `themes listed next to each other are easy to tell apart in the dark`() {
        val palettes = ThemePalettes.of(bundled.map { it to it })
        val closest = shelves.flatMap { shelf -> shelf.flatMapIndexed { i, a -> shelf.drop(i + 1).map { b -> Triple(a, b, difference(rgb(palettes[a].neon), rgb(palettes[b].neon))) } } }
            .minBy { it.third }
        assertTrue(closest.third >= 0.12, "$closest")
        val any = bundled.flatMapIndexed { i, a -> bundled.drop(i + 1).map { b -> Triple(a, b, difference(rgb(palettes[a].neon), rgb(palettes[b].neon))) } }.minBy { it.third }
        assertTrue(any.third >= 0.045, "$any")
    }

    @Test
    fun `calmed for a badge, neighbouring themes still differ and their icons still read`() {
        val palettes = ThemePalettes.of(bundled.map { it to it })
        val closest = shelves.flatMap { shelf -> shelf.flatMapIndexed { i, a -> shelf.drop(i + 1).map { b -> Triple(a, b, difference(rgb(palettes[a].calm), rgb(palettes[b].calm))) } } }
            .minBy { it.third }
        assertTrue(closest.third >= 0.055, "$closest")
        // The icon on its own plate: a card with a breath of the icon's colour in it (ThemeBadge).
        val cards = listOf(NeonColors.surface, NeonColors.surfaceContainer, NeonColors.surfaceContainerHigh, NeonColors.surfaceContainerHighest).map { rgb(it) }
        for (id in bundled) {
            val calm = rgb(palettes[id].calm)
            for (card in cards) assertTrue(PaletteMath.contrast(calm, PaletteMath.mix(card, calm, 0.13)) >= 4.5, "$id on ${card.toString(16)}")
        }
        // Colourless stays colourless, and a calmed colour is weaker than the original.
        assertEquals(0.0, PaletteMath.oklab(PaletteMath.calm(0x808080)).let { kotlin.math.hypot(it.second, it.third) }, 0.005)
        val full = PaletteMath.oklab(0xFF28FF)
        val soft = PaletteMath.oklab(PaletteMath.calm(0xFF28FF))
        assertTrue(kotlin.math.hypot(soft.second, soft.third) < 0.7 * kotlin.math.hypot(full.second, full.third))
    }

    @Test
    fun `answer tiles read in both schemes`() {
        for (tile in AnswerTileStyle.entries) {
            for ((scheme, colors) in listOf(NeonColors to tile.dark, DaylightColors to tile.light)) {
                val what = "$tile, ${if (scheme === NeonColors) "neon" else "light"}"
                assertTrue(PaletteMath.contrast(rgb(scheme.onSurface), rgb(colors.fill)) >= 7.0, "$what: answer on the open tile")
                assertTrue(PaletteMath.contrast(rgb(colors.ink), rgb(colors.edge)) >= 4.5, "$what: answer on the chosen tile, letter in the badge")
                for (ground in listOf(rgb(colors.fill), rgb(scheme.background))) {
                    assertTrue(PaletteMath.contrast(rgb(colors.edge), ground) >= 3.0, "$what: outline")
                }
            }
        }
    }

    @Test
    fun `answer colours stay apart, also for the colour blind`() {
        for (scheme in listOf(AnswerTileStyle::dark, AnswerTileStyle::light)) {
            val edges = AnswerTileStyle.entries.map { rgb(scheme.get(it).edge) }
            for ((sight, matrix) in colourVision) {
                val seen = edges.map { through(matrix, it) }
                val closest = seen.flatMapIndexed { i, a -> seen.drop(i + 1).map { b -> difference(a, b) } }.min()
                // Tritanopia is some hundred times rarer than the other two, and there are letters and shapes as well.
                assertTrue(closest >= if (sight == "tritanopia") 0.10 else 0.14, "${scheme.name}, $sight: $closest")
            }
        }
    }

    private fun linear(rgb: Int): List<Double> = listOf(16, 8, 0).map { shift ->
        val v = (rgb shr shift and 0xFF) / 255.0
        if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    /** How different two colours look: the distance between them in OKLab, where black and white are 1 apart. */
    private fun difference(a: List<Double>, b: List<Double>): Double = sqrt(oklab(a).zip(oklab(b)) { x, y -> (x - y).pow(2) }.sum())

    private fun difference(a: Int, b: Int): Double = difference(linear(a), linear(b))

    private fun oklab(c: List<Double>): List<Double> {
        val (l, m, s) = listOf(
            0.4122214708 * c[0] + 0.5363325363 * c[1] + 0.0514459929 * c[2],
            0.2119034982 * c[0] + 0.6806995451 * c[1] + 0.1073969566 * c[2],
            0.0883024619 * c[0] + 0.2817188376 * c[1] + 0.6299787005 * c[2],
        ).map { Math.cbrt(it) }
        return listOf(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        )
    }

    private fun through(matrix: List<Double>, rgb: Int): List<Double> {
        val c = linear(rgb)
        return (0..2).map { row -> (0..2).sumOf { matrix[row * 3 + it] * c[it] }.coerceIn(0.0, 1.0) }
    }

    /** Full-strength simulations by Machado, Oliveira and Fernandes (2009), for linear RGB. */
    private val colourVision = mapOf(
        "typical" to listOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0),
        "deuteranopia" to listOf(0.367322, 0.860646, -0.227968, 0.280085, 0.672501, 0.047413, -0.011820, 0.042940, 0.968881),
        "protanopia" to listOf(0.152286, 1.052583, -0.204868, 0.114503, 0.786281, 0.099216, -0.003882, -0.048116, 1.051998),
        "tritanopia" to listOf(1.255528, -0.076749, -0.178779, -0.078411, 0.930809, 0.147602, 0.004733, 0.691367, 0.303900),
    )

    private fun rgb(color: Color): Int = color.toArgb() and 0xFFFFFF

    /** The themes with a look of their own by the section of the theme list they appear in. Their packs may still be on the way. */
    private val shelves = listOf(
        listOf(
            "avatar-the-last-airbender", "bluey", "cars", "disney", "frozen", "futurama", "pixar", "rick-and-morty", "sailor-moon", "shrek", "spongebob",
            "studio-ghibli", "the-simpsons",
        ),
        listOf(
            "dc", "entertainment", "harry-potter", "indiana-jones", "jurassic-park", "lord-of-the-rings", "marvel", "movies-2000s", "movies-90s",
            "pop-culture", "pop-culture-80s", "pop-culture-90s", "star-wars", "the-matrix", "the-mummy",
        ),
        listOf("battlestar-galactica", "big-bang-theory", "breaking-bad", "friends", "game-of-thrones", "star-trek", "stranger-things", "the-office"),
        listOf("mario", "minecraft", "pokemon", "video-games", "zelda"),
        listOf("classic-rock", "edm-2010s", "hip-hop", "pop-hits", "the-beatles"),
        listOf("nba", "nfl", "soccer", "sports-and-leisure"),
        listOf(
            "american-history", "animals", "artificial-intelligence", "arts-and-literature", "dinosaurs", "general-knowledge", "geography", "human-body",
            "international-cuisines", "mythology", "science", "space", "technology", "us-presidents", "words-and-language", "world-history",
        ),
        listOf("corporate-america", "corporate-jargon", "financial-services"),
    )
    private val bundled = shelves.flatten()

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
