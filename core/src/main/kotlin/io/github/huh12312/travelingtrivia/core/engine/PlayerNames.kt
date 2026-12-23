package io.github.huh12312.travelingtrivia.core.engine

import java.text.Normalizer

/**
 * Makes a name that a stranger typed fit to be shown on everybody's screen: no control, invisible or text-direction
 * characters, no line breaks, and no towers of accents. Emoji and all scripts are left alone.
 */
internal object PlayerNames {
    /** More than any everyday spelling puts on one letter once accents are composed. */
    private const val MAX_MARKS = 3
    private const val MAX_RAW = 200

    private const val JOINER = 0x200D
    private val indic = 0x0900..0x0DFF
    private const val BLACK_FLAG = 0x1F3F4

    /** The flags of England, Scotland and Wales spell their region in otherwise invisible tag characters. */
    private val flagTags = Regex("^\\x{1F3F4}[\\x{E0030}-\\x{E0039}\\x{E0061}-\\x{E007A}]{3,6}\\x{E007F}")

    /** Letters, marks and symbols that show nothing, so their Unicode category does not give them away. */
    private val blank = setOf(0x034F, 0x115F, 0x1160, 0x17B4, 0x17B5, 0x180B, 0x180C, 0x180D, 0x180F, 0x2065, 0x2800, 0x3164, 0xFFA0)

    /**
     * [raw] cleaned and cut to [maxLength] UTF-16 units, never in the middle of an emoji or accented letter.
     * Empty if nothing visible is left.
     */
    fun clean(raw: String, maxLength: Int): String {
        val name = StringBuilder()
        for (part in parts(Normalizer.normalize(raw.take(MAX_RAW), Normalizer.Form.NFC))) {
            if (part == " " && name.isEmpty()) continue
            if (name.length + part.length > maxLength) break
            name.append(part)
        }
        // Taking something out can leave accents next to each other that belong in another order.
        return Normalizer.normalize(name.trim(), Normalizer.Form.NFC)
    }

    /** What a reader sees as one character each, with single spaces. */
    private fun parts(text: String): List<String> {
        val parts = ArrayList<StringBuilder>()
        var base = 0 // of the last part; 0 = there is none to add to
        var last = 0
        var marks = 0
        var joining = false
        var i = 0
        while (i < text.length) {
            val c = text.codePointAt(i)
            val start = i
            i += Character.charCount(c)
            val type = Character.getType(c).toByte()
            val joined = joining
            joining = false
            when {
                type == Character.SPACE_SEPARATOR || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR -> {
                    if (parts.lastOrNull()?.toString() != " ") parts += StringBuilder(" ")
                    base = 0
                }
                c == JOINER -> joining = base != 0
                isHidden(c, type) -> Unit
                isVariationSelector(c) -> if (base != 0 && !isVariationSelector(last)) {
                    parts.last().appendCodePoint(c)
                    last = c
                }
                type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK || type == Character.COMBINING_SPACING_MARK -> {
                    val stacks = type != Character.COMBINING_SPACING_MARK
                    if (base != 0 && (!stacks || marks < MAX_MARKS)) {
                        parts.last().appendCodePoint(c)
                        last = c
                        if (stacks) marks++
                    }
                }
                base != 0 && (isSkinTone(c) && isPicture(base) || isFlagLetter(c) && isFlagLetter(base) && last == base) -> {
                    parts.last().appendCodePoint(c)
                    // A pair of flag letters is complete.
                    last = if (isFlagLetter(c)) 0 else c
                }
                joined && isPicture(base) && isPicture(c) -> {
                    parts.last().appendCodePoint(JOINER).appendCodePoint(c)
                    base = c
                    last = c
                    marks = 0
                }
                else -> {
                    val part = StringBuilder()
                    // Sinhala and others use the joiner after a vowel killer to choose the shape of the next letter.
                    if (joined && Character.isLetter(c) && c in indic && base in indic && last in indic && Character.getType(last).toByte() == Character.NON_SPACING_MARK) part.appendCodePoint(JOINER)
                    part.appendCodePoint(c)
                    if (c == BLACK_FLAG) flagTags.find(text.substring(start))?.let {
                        part.setLength(0)
                        part.append(it.value)
                        i = start + it.value.length
                    }
                    parts += part
                    base = c
                    last = c
                    marks = 0
                }
            }
        }
        return parts.map { it.toString() }
    }

    private fun isHidden(c: Int, type: Byte): Boolean =
        type == Character.CONTROL || type == Character.FORMAT || type == Character.SURROGATE || type == Character.PRIVATE_USE ||
            c in blank || c in 0xFFF0..0xFFF8 || c in 0xFDD0..0xFDEF || c and 0xFFFE == 0xFFFE || (c in 0xE0000..0xE0FFF && !isVariationSelector(c))

    private fun isVariationSelector(c: Int): Boolean = c in 0xFE00..0xFE0F || c in 0xE0100..0xE01EF
    private fun isSkinTone(c: Int): Boolean = c in 0x1F3FB..0x1F3FF
    private fun isFlagLetter(c: Int): Boolean = c in 0x1F1E6..0x1F1FF

    /** By range as well, for emoji newer than this device's idea of Unicode. */
    private fun isPicture(c: Int): Boolean =
        c in 0x1F000..0x1FAFF || Character.getType(c).toByte().let { it == Character.OTHER_SYMBOL || it == Character.MATH_SYMBOL }
}
