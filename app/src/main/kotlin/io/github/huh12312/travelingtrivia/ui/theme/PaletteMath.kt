package io.github.huh12312.travelingtrivia.ui.theme

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Colour arithmetic for theme palettes, on plain 0xRRGGBB ints so it runs in JVM unit tests.
 * Implements the "generated themes" rule in docs/DESIGN.md section 2.
 */
object PaletteMath {
    const val HUE_STEP = 30
    private const val HUE_SLOTS = 12
    private const val MIN_CONTRAST = 4.5
    private const val WHITE = 0xFFFFFF

    /** The dark scheme's cards, and what a neon colour is seen against at worst: a highlighted row. */
    const val NIGHT = 0x0A1424
    private const val NIGHT_BRIGHTEST = 0x073B4F

    data class Generated(val hue: Int, val primary: Int, val dark: Int, val accent: Int, val neon: Int)

    /** The slot a pack id hashes to, before avoiding its neighbours: a multiple of 30 in 0..330. */
    fun baseHue(packId: String): Int = Math.floorMod(packId.hashCode(), HUE_SLOTS) * HUE_STEP

    /** Shortest distance between two hues around the colour wheel, 0..180. */
    fun hueDistance(a: Int, b: Int): Int {
        val d = abs(Math.floorMod(a, 360) - Math.floorMod(b, 360))
        return minOf(d, 360 - d)
    }

    /**
     * Assigns a hue to every id in [packIds]. Each starts at [baseHue] and steps 30 degrees at a time past
     * any hue already [taken] (or handed out earlier in this call) that is closer than 30 degrees.
     * Ids are processed in sorted order so the result does not depend on the order themes were loaded in.
     * Once [taken] and earlier ids leave no slot free, only the earlier ids are avoided (themes in [taken] have an icon to
     * tell them apart), and after that hues are reused.
     */
    fun assignHues(packIds: Collection<String>, taken: Collection<Int>): Map<String, Int> {
        val reserved = taken.map { Math.floorMod(it, 360) }
        val given = mutableListOf<Int>()
        val result = LinkedHashMap<String, Int>()
        for (id in packIds.toSortedSet()) {
            val base = baseHue(id)
            val hue = freeSlot(base, reserved + given) ?: freeSlot(base, given) ?: base
            given += hue
            result[id] = hue
        }
        return result
    }

    /** The first slot from [start] on that is a full step away from everything in [used]. */
    private fun freeSlot(start: Int, used: List<Int>): Int? =
        (0 until HUE_SLOTS).map { (start + it * HUE_STEP) % 360 }.firstOrNull { slot -> used.all { hueDistance(it, slot) >= HUE_STEP } }

    /** A palette for [hue] whose primary colour takes white text at 4.5:1 or better. */
    fun paletteFor(hue: Int): Generated {
        var lightness = 0.44
        var primary = hslToRgb(hue.toDouble(), 0.58, lightness)
        while (contrast(primary, WHITE) < MIN_CONTRAST && lightness > 0.10) {
            lightness -= 0.02
            primary = hslToRgb(hue.toDouble(), 0.58, lightness)
        }
        return Generated(
            hue = hue,
            primary = primary,
            dark = hslToRgb(hue.toDouble(), 0.45, 0.16),
            accent = hslToRgb((hue + 40.0) % 360.0, 0.80, 0.80),
            neon = neonFor(hue),
        )
    }

    /** [hue] as light in the dark: as strong as it can be while it still reads at 4.5:1 on every dark surface. */
    private fun neonFor(hue: Int): Int {
        var lightness = 0.60
        while (contrast(hslToRgb(hue.toDouble(), 0.90, lightness), NIGHT_BRIGHTEST) < MIN_CONTRAST && lightness < 0.95) lightness += 0.01
        return hslToRgb(hue.toDouble(), 0.90, lightness)
    }

    /** [share] of [color] over [ground]. */
    fun mix(ground: Int, color: Int, share: Double): Int {
        fun channel(shift: Int): Int {
            val g = ground shr shift and 0xFF
            return (g + ((color shr shift and 0xFF) - g) * share).roundToInt() shl shift
        }
        return channel(16) or channel(8) or channel(0)
    }

    /**
     * [rgb] as one of a set: the same hue at the brightness and strength every badge shares, so that a list of fifty themes reads
     * as a family instead of a rainbow. Greys stay grey.
     */
    fun calm(rgb: Int): Int {
        val r = (rgb shr 16 and 0xFF) / 255.0
        val g = (rgb shr 8 and 0xFF) / 255.0
        val b = (rgb and 0xFF) / 255.0
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val lightness = (max + min) / 2
        val saturation = if (max == min) 0.0 else (max - min) / (1 - abs(2 * lightness - 1))
        return hslToRgb(hueOf(rgb).toDouble(), minOf(saturation, 0.55), 0.75)
    }

    /** What a neon outline or icon encloses on a dark ground: the night with a breath of [neon] in it. */
    fun unlit(neon: Int): Int = mix(NIGHT, neon, 0.16)

    /** The same on a light ground. */
    fun tinted(color: Int): Int = mix(WHITE, color, 0.09)

    fun hueOf(rgb: Int): Int {
        val r = (rgb shr 16 and 0xFF) / 255.0
        val g = (rgb shr 8 and 0xFF) / 255.0
        val b = (rgb and 0xFF) / 255.0
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        if (delta == 0.0) return 0
        val h = when (max) {
            r -> 60 * (((g - b) / delta) % 6)
            g -> 60 * ((b - r) / delta + 2)
            else -> 60 * ((r - g) / delta + 4)
        }
        return Math.floorMod(h.roundToInt(), 360)
    }

    fun hslToRgb(h: Double, s: Double, l: Double): Int {
        val c = (1 - abs(2 * l - 1)) * s
        val hp = (((h % 360) + 360) % 360) / 60.0
        val x = c * (1 - abs(hp % 2 - 1))
        val (r1, g1, b1) = when (hp.toInt()) {
            0 -> Triple(c, x, 0.0)
            1 -> Triple(x, c, 0.0)
            2 -> Triple(0.0, c, x)
            3 -> Triple(0.0, x, c)
            4 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        val m = l - c / 2
        fun channel(v: Double) = ((v + m) * 255).roundToInt().coerceIn(0, 255)
        return (channel(r1) shl 16) or (channel(g1) shl 8) or channel(b1)
    }

    /** WCAG relative luminance of an sRGB colour. */
    fun luminance(rgb: Int): Double {
        fun lin(c: Int): Double {
            val v = c / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(rgb shr 16 and 0xFF) + 0.7152 * lin(rgb shr 8 and 0xFF) + 0.0722 * lin(rgb and 0xFF)
    }

    /** WCAG contrast ratio, 1.0..21.0. */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }
}
