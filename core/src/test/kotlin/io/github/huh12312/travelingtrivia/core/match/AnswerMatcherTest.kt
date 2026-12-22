package io.github.huh12312.travelingtrivia.core.match

import io.github.huh12312.travelingtrivia.core.question
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class AnswerMatcherTest {
    private class Case(
        val answer: String,
        val input: String,
        val expected: Boolean,
        val aliases: List<String> = emptyList(),
        val distractors: List<String> = listOf("Errol", "Pigwidgeon", "Crookshanks"),
    )

    private fun check(vararg cases: Case) {
        val wrong = cases.filter { c ->
            AnswerMatcher.matches(c.input, question("q", answer = c.answer, aliases = c.aliases, distractors = c.distractors)) != c.expected
        }
        if (wrong.isNotEmpty()) {
            fail(wrong.joinToString("\n") { "answer '${it.answer}' ${it.aliases}, input '${it.input}': expected ${it.expected}" })
        }
    }

    @Test
    fun `case, punctuation and whitespace are ignored`() = check(
        Case("Hedwig", "hedwig", true),
        Case("Hedwig", "  HEDWIG  ", true),
        Case("Hedwig", "Hedwig!", true),
        Case("Hagrid's Hut", "hagrids hut", true),
        Case("Hagrid’s Hut", "Hagrid's   hut.", true),
        Case("Minas Tirith", "minas-tirith", true),
        Case("J.K. Rowling", "JK Rowling", true),
        Case("Ho-Oh", "hooh", true),
        Case("R2-D2", "r2d2", true),
    )

    @Test
    fun `blank input never matches`() = check(
        Case("Hedwig", "", false),
        Case("Hedwig", "   ", false),
        Case("Hedwig", "?!", false),
        Case("Hedwig", "\t\n", false),
    )

    @Test
    fun `accents and special letters are folded`() = check(
        Case("Pokémon", "pokemon", true),
        Case("Pokemon", "Pokémon", true),
        Case("Éowyn", "eowyn", true),
        Case("Théoden", "theoden", true),
        Case("Lúthien Tinúviel", "luthien tinuviel", true),
        Case("Weiß", "weiss", true),
        Case("Smørrebrød", "smorrebrod", true),
    )

    @Test
    fun `a leading article is optional on either side`() = check(
        Case("The Burrow", "burrow", true),
        Case("Burrow", "the burrow", true),
        Case("A New Hope", "new hope", true),
        Case("An Unexpected Journey", "unexpected journey", true),
        Case("The Shire", "Shire", true),
        // Only a leading article is dropped, and never when it is the whole answer.
        Case("A", "a", true),
        Case("Return of the King", "the return of the king", true),
        Case("Return of the King", "return of king", false), // an article in the middle is part of the answer
        Case("The", "an", false),
    )

    @Test
    fun `ampersand equals and`() = check(
        Case("Fred & George", "fred and george", true),
        Case("Fred and George", "Fred & George", true),
        Case("Fred and George", "Fred&George", true),
    )

    @Test
    fun `digits equal number words up to twenty`() = check(
        Case("7", "seven", true),
        Case("Seven", "7", true),
        Case("Twenty", "20", true),
        Case("0", "zero", true),
        Case("13", "Thirteen", true),
        Case("Nine Rings", "9 rings", true),
        Case("4 Privet Drive", "four privet drive", true),
    )

    @Test
    fun `numbers get no typo tolerance`() = check(
        Case("7", "8", false),
        Case("7", "17", false),
        Case("151", "150", false),
        Case("151", "151", true),
        Case("1997", "1998", false),
        Case("Seven", "eleven", false),
        Case("Route 1", "Route 2", false),
        Case("Route 1", "rout 1", true),
        Case("Apollo 13", "Apollo 11", false),
    )

    @Test
    fun `three letters or fewer must be exact`() = check(
        Case("Mew", "mew", true),
        Case("Mew", "Mow", false),
        Case("Mew", "me", false),
        Case("Ent", "Ents", false),
        Case("Ron", "Rom", false),
    )

    @Test
    fun `four to seven letters allow one edit`() = check(
        Case("Gimli", "Gimly", true), // substitution
        Case("Gimli", "Gimlii", true), // insertion
        Case("Gimli", "Giml", true), // deletion
        Case("Gimli", "Gimil", true), // neighbouring letters swapped
        Case("Gimli", "Gymly", false),
        Case("Hedwig", "Hedwgi", true),
        Case("Hedwig", "Hedwoog", false),
        Case("Pikachu", "Pikachoo", false),
        Case("Pikachu", "Pikacu", true),
    )

    @Test
    fun `eight letters or more allow two edits`() = check(
        Case("Dumbledore", "Dumbldore", true),
        Case("Dumbledore", "Dumbeldor", true), // one swap, one deletion
        Case("Dumbledore", "Dumbldor", true),
        Case("Dumbledore", "Dmbldor", false),
        Case("Sailor Moon", "Salor Mon", true),
        Case("Sailor Moon", "Sailor Mars", false),
        Case("Bulbasaur", "Bulbasuar", true),
        Case("Bulbasaur", "Bulbasor", true),
        Case("Bulbasaur", "Balbosore", false),
    )

    @Test
    fun `aliases are accepted with the same forgiveness`() {
        val aliases = listOf("Lord Voldemort", "Tom Riddle", "He-Who-Must-Not-Be-Named")
        check(
            Case("Voldemort", "voldemort", true, aliases),
            Case("Voldemort", "Lord Voldemort", true, aliases),
            Case("Voldemort", "tom riddle", true, aliases),
            Case("Voldemort", "Tom Ridle", true, aliases),
            Case("Voldemort", "he who must not be named", true, aliases),
            Case("Voldemort", "Tom", false, aliases),
            Case("Voldemort", "Grindelwald", false, aliases),
        )
    }

    @Test
    fun `a distractor is never accepted`() {
        val hobbits = listOf("Perry", "Pippin", "Sam")
        check(
            Case("Merry", "Merry", true, distractors = hobbits),
            Case("Merry", "Merri", true, distractors = hobbits),
            Case("Merry", "Perry", false, distractors = hobbits), // one edit from the answer, but it is a wrong option
            Case("Merry", "perry!", false, distractors = hobbits),
            Case("Merry", "The Perry", false, distractors = hobbits),
            Case("Merry", "Kerry", false, distractors = hobbits), // as close to the wrong option as to the right one
            Case("Harry", "Hary", true, distractors = listOf("Larry", "Barry", "Garry")),
            Case("Sailor Mars", "Sailor Mar", true, distractors = listOf("Sailor Moon", "Sailor Venus", "Sailor Jupiter")),
            Case("Sailor Mars", "Sailor Moon", false, distractors = listOf("Sailor Moon", "Sailor Venus", "Sailor Jupiter")),
        )
    }

    @Test
    fun `a different name that is spelled almost the same is not a typo`() = check(
        Case("Frodo Baggins", "Drogo Baggins", false),
        Case("Aragorn II", "Arathorn II", false),
        Case("Arathorn II", "Arathorn I", false),
        Case("Plane crash", "Car crash", false),
        Case("Old Toby", "Old Took", false),
        Case("Fili", "Kili", false),
        Case("Copper", "Hopper", false),
        Case("Lilo", "Milo", false),
        Case("Caterpie", "Katerpie", true),
        Case("Celebi", "Selebi", true),
        Case("Gimli", "Igmli", true),
        Case("The Leaky Cauldron", "Te Leaky Cauldron", true),
        Case("The Goblet of Fire", "goblet fo fire", true),
    )

    @Test
    fun `spacing and number words do not matter together`() = check(
        Case("Thirty-six", "thirtysix", true),
        Case("The Burrow", "theburrow", true),
        Case("Mistress Nine", "mistressnine", true),
        Case("Mistress Nine", "mistress9", true),
        Case("Borgin & Burkes", "Borgin Burkes", true),
        Case("Khazad-dûm", "Khazad dum", true),
        Case("Khazad-dûm", "khazaddum", true),
        Case("Farfetch'd", "Farfetchd", true),
        Case("Mr. Mime", "Mr Mime", true),
    )

    @Test
    fun `normalize produces the documented canonical form`() {
        assertEquals("burrow", AnswerMatcher.normalize("  The   Búrrow! "))
        assertEquals("fred and george", AnswerMatcher.normalize("Fred & George"))
        assertEquals("7 dwarfs", AnswerMatcher.normalize("Seven Dwarfs"))
        assertEquals("hagrids hut", AnswerMatcher.normalize("Hagrid's Hut"))
        assertEquals("", AnswerMatcher.normalize(" ... "))
        assertEquals("the", AnswerMatcher.normalize("The"))
    }

    @Test
    fun `edit distance counts a swap as one edit`() {
        assertEquals(0, AnswerMatcher.editDistance("abc", "abc"))
        assertEquals(1, AnswerMatcher.editDistance("abcd", "abdc"))
        assertEquals(1, AnswerMatcher.editDistance("abc", "abxc"))
        assertEquals(3, AnswerMatcher.editDistance("kitten", "sitting"))
        assertEquals(4, AnswerMatcher.editDistance("", "abcd"))
    }

    @Test
    fun `allowed edits follow the length bands`() {
        assertEquals(0, AnswerMatcher.allowedEdits("mew"))
        assertEquals(1, AnswerMatcher.allowedEdits("mewt"))
        assertEquals(1, AnswerMatcher.allowedEdits("pikachu"))
        assertEquals(2, AnswerMatcher.allowedEdits("pikachus"))
        assertEquals(0, AnswerMatcher.allowedEdits("123456789"))
    }
}
