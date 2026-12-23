package io.github.huh12312.travelingtrivia.voicepack

/**
 * What espeak-ng is allowed to see. It is C code, any app on the device can have it read a text, and the version in this voice
 * pack writes past the end of its buffers for some of them. [parts] keeps back everything that is known to lead there:
 *
 * - **Control characters.** Byte 1 starts a command inside the text, such as `\u0001B`, which sets the punctuation to be read
 *   out and copies it without checking the length (CVE-2023-49994). Byte 2 after a "[" starts raw phonemes, which overflow a
 *   buffer as well. There is no other way to either: piper-phonemize leaves markup and "[[" switched off, and encodes the
 *   text itself, so that there are no overlong forms of these bytes.
 * - **Endless words.** "s's's's" adds a suffix at a time to a buffer of 200 bytes.
 * - **Endless abbreviations.** The letters of "a.b.c.d", with or without spaces, are gathered in buffers of 80 and 160 bytes.
 * - **Endless sentences.** There is a table of 300 words, and looking ahead for abbreviations can go past its end.
 * - **Scripts the voice cannot read.** Telugu makes it use a dictionary that this app does not contain.
 *
 * How this was found, and what is left to do: "What espeak-ng gets to see" in docs/VOICE.md.
 */
object EspeakInput {
    /** Android itself refuses longer texts, but that is not for this app to rely on. */
    const val MOST_CHARACTERS = 4_000

    /** Of UTF-8, up to the next space. The longest place name in Britain has 58. */
    const val LONGEST_WORD = 60

    /** Letters with a dot, of up to five bytes each. */
    const val LONGEST_ABBREVIATION = 12

    /** Of UTF-8. Every word takes at least one, so the table of words is never full. Prompts are shorter than this. */
    const val LONGEST_PART = 250

    /** [text] as espeak-ng is to get it, one part after the other. Parts end where a sentence does, if possible. */
    fun parts(text: String): List<String> {
        val parts = mutableListOf<String>()
        var rest = safe(text).trim()
        while (rest.isNotEmpty()) {
            val fits = fitting(rest)
            val end = if (fits == rest.length) fits else pause(rest, fits)
            rest.substring(0, end).trim().let { if (it.isNotEmpty()) parts += it }
            rest = rest.substring(end).trim()
        }
        return parts
    }

    /** How many characters of [text] make up at most [LONGEST_PART] bytes. */
    private fun fitting(text: String): Int {
        var bytes = 0
        var at = 0
        while (at < text.length) {
            val c = text.codePointAt(at)
            bytes += utf8Length(c)
            if (bytes > LONGEST_PART) return at
            at += Character.charCount(c)
        }
        return at
    }

    /** The best place to stop before [limit]. There is a space at least every [LONGEST_WORD] bytes. */
    private fun pause(text: String, limit: Int): Int {
        for (marks in listOf(".?!\n", ",;:")) {
            for (i in limit - 1 downTo limit / 2) if (text[i] in marks && (text[i] == '\n' || text[i + 1] == ' ')) return i + 1
        }
        return text.lastIndexOf(' ', limit).takeIf { it > 0 } ?: limit
    }

    private fun safe(text: String): String {
        val out = StringBuilder(minOf(text.length, MOST_CHARACTERS) + 16)
        var inWord = 0
        var initials = 0
        var letters = 0
        var at = 0
        while (at < text.length) {
            val c = text.codePointAt(at)
            at += Character.charCount(c)
            if (at > MOST_CHARACTERS) break
            if (c == ' '.code || !isReadable(c)) {
                out.append(if (c == '\n'.code) '\n' else ' ')
                inWord = 0
                continue
            }
            if (c == '.'.code) {
                // Only a letter tells a word from an initial: espeak-ng skips some of the other characters.
                initials = if (letters > 1) 1 else initials + 1
                letters = 0
                if (initials > LONGEST_ABBREVIATION) {
                    if (inWord < LONGEST_WORD) out.append(',')
                    out.append(' ')
                    inWord = 0
                    initials = 0
                    continue
                }
            } else if (Character.isLetterOrDigit(c)) {
                letters++
            }
            val bytes = utf8Length(c)
            if (inWord + bytes > LONGEST_WORD) {
                out.append(' ')
                inWord = 0
            }
            out.appendCodePoint(c)
            inWord += bytes
        }
        return out.toString()
    }

    /** European letters, Hebrew, punctuation, symbols and emoji. Of other scripts, English espeak-ng can at best name the alphabet. */
    private fun isReadable(c: Int): Boolean = !Character.isISOControl(c) &&
        (c < 0x600 || c in 0x1E00..0x2DFF || c in 0xFB00..0xFB06 || c == 0xFE0F || c in 0x1F000..0x1FAFF)

    private fun utf8Length(c: Int): Int = when {
        c < 0x80 -> 1
        c < 0x800 -> 2
        c < 0x10000 -> 3
        else -> 4
    }
}
