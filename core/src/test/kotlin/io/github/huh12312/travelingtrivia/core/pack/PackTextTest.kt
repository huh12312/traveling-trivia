package io.github.huh12312.travelingtrivia.core.pack

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.pack.PackText.Problem.Kind
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PackTextTest {
    private val rivers = """
        Theme: Rivers of the world
        About: Long, short, famous and odd.

        Easy

        Q: Which river runs through Paris?
        A: Seine
        X: Loire | Rhône | Thames
        Why: It flows through the city for about 13 kilometres.

        Q: Which river is the longest in South America?
        A: Amazon
        Also: Amazon River | Rio Amazonas
        X: Orinoco
        X: Paraná
        X: Magdalena

        Hard

        Q: Which two rivers meet at Khartoum?
        A: The Blue Nile and the White Nile
        X: The Tigris and the Euphrates | The Niger and the Benue | The Congo and the Kasai
    """.trimIndent()

    @Test
    fun `the format in the guide reads as written`() {
        val draft = PackText.read(rivers)
        assertEquals("Rivers of the world", draft.name)
        assertEquals("Long, short, famous and odd.", draft.description)
        assertEquals(emptyList(), draft.problems)
        assertEquals(3, draft.questions.size)
        val (seine, amazon, nile) = draft.questions
        assertEquals(Difficulty.EASY, seine.difficulty)
        assertEquals("Seine", seine.answer)
        assertEquals(listOf("Loire", "Rhône", "Thames"), seine.distractors)
        assertEquals("It flows through the city for about 13 kilometres.", seine.explanation)
        assertTrue(seine.fillIn)
        assertEquals(listOf("Amazon River", "Rio Amazonas"), amazon.aliases)
        assertEquals(listOf("Orinoco", "Paraná", "Magdalena"), amazon.distractors)
        assertEquals(Difficulty.HARD, nile.difficulty)
        assertFalse(nile.fillIn, "nobody should have to type an answer that long")
        assertEquals(3, draft.questions.map { it.id }.toSet().size)
        assertEquals(emptyList(), PackValidator.validate(draft.toPack("rivers-of-the-world")))
    }

    @Test
    fun `what a chat window makes of it still reads`() {
        val draft = PackText.read(
            """
            Sure! Here is your theme:

            ```
            # Theme: Rivers
            **About:** A short one.

            ## Medium questions

            1. **Q:** Which river runs
               through Paris?
            - **Answer:** Seine
            - **Wrong answers:** Loire, Rhône, Thames
            - **Explanation:** It flows through
              the city.

            ### Rivers of Africa
            Q2: Which river is the longest in Africa?
            A: Nile
            X: Congo | Niger | Zambezi
            Level: expert
            Type: choice
            ```
            """.trimIndent(),
        )
        assertEquals("Rivers", draft.name)
        assertEquals("A short one.", draft.description)
        assertEquals(emptyList(), draft.problems)
        val (seine, nile) = draft.questions
        assertEquals("Which river runs through Paris?", seine.prompt)
        assertEquals(listOf("Loire", "Rhône", "Thames"), seine.distractors)
        assertEquals("It flows through the city.", seine.explanation)
        assertEquals(Difficulty.MEDIUM, seine.difficulty)
        assertEquals(Difficulty.EXPERT, nile.difficulty)
        assertFalse(nile.fillIn)
    }

    @Test
    fun `a title and a sentence will do for a heading`() {
        val draft = PackText.read("# Rivers of the world\nLong and short.\n\nQ: Which river runs through Paris?\nA: Seine\nX: Loire | Rhône | Thames")
        assertEquals("Rivers of the world", draft.name)
        assertEquals("Long and short.", draft.description)
        assertEquals(Difficulty.MEDIUM, draft.questions.single().difficulty)
    }

    @Test
    fun `a question that cannot be used is left out and said so with its line`() {
        val draft = PackText.read(
            """
            Theme: Odds
            Q: Which river runs through Paris?
            A: Seine
            X: Loire | Rhône
            Q: Which river runs through London?
            X: Loire | Rhône | Seine
            Q: Which river runs through Rome?
            A: Tiber
            X: Tiber | Arno | Po
            Q: Which river runs through Paris?
            A: Seine
            X: Loire | Rhône | Thames
            Q: Which river runs through Vienna?
            A: Danube
            X: Loire | Rhône | Thames | Elbe
            Q: Short?
            A: Yes
            X: No | Maybe | Never
            A: An answer to nothing
            """.trimIndent(),
        )
        assertEquals(listOf("Which river runs through Paris?", "Which river runs through Vienna?"), draft.questions.map { it.prompt })
        assertEquals(3, draft.questions.last().distractors.size)
        assertEquals(
            listOf(2 to Kind.WRONG_ANSWERS, 5 to Kind.NO_ANSWER, 7 to Kind.WRONG_EQUALS_RIGHT, 16 to Kind.PROMPT_LENGTH),
            draft.problems.map { it.line to it.kind },
        )
        // The second "Paris" took the place of the first, which had been left out; the stray answer belongs to "Short?".
        assertEquals(4, draft.problems.size)
    }

    @Test
    fun `text that is no theme says so`() {
        assertEquals(listOf(Kind.NOT_A_THEME), PackText.read("Just a note to self.\nNothing here.").problems.map { it.kind })
        assertEquals(listOf(Kind.NOT_A_THEME), PackText.read("{ \"broken\": ").problems.map { it.kind })
        assertEquals(listOf(Kind.NOT_A_THEME), PackText.read("").problems.map { it.kind })
    }

    @Test
    fun `a category is a line of the heading and is written back`() {
        val named = rivers.replace("\n\nEasy", "\n**Category:** Knowledge\n\nEasy")
        val draft = PackText.read(named)
        assertEquals("knowledge", draft.category)
        assertEquals("Long, short, famous and odd.", draft.description)
        assertEquals(3, draft.questions.size)
        assertNull(PackText.read(rivers).category)
        assertNull(PackText.read(rivers.replace("\n\nEasy", "\nCategory:\n\nEasy")).category)

        val pack = draft.toPack("rivers")
        assertFalse("Category" in PackText.write(pack))
        assertTrue("\nCategory: knowledge\n" in PackText.write(pack.copy(category = "knowledge")))
        assertEquals("knowledge", PackText.read(PackText.write(pack.copy(category = "knowledge"))).category)
        // It is not this reader's to judge which ones there are.
        assertEquals("podcasts", PackText.read("Category: podcasts\n$rivers").category)
    }

    @Test
    fun `several replies in one file are one theme`() {
        val more = "Theme: Rivers, part two\nAbout: More.\nCategory: sports\n\nQ: Which river runs through Vienna?\nA: Danube\nX: Elbe | Oder | Rhine"
        val draft = PackText.read("$rivers\n\n$more\n\n$more")
        assertEquals("Rivers of the world", draft.name)
        assertNull(draft.category)
        assertEquals(4, draft.questions.size)
        assertEquals(listOf("The Tigris and the Euphrates", "The Niger and the Benue", "The Congo and the Kasai"), draft.questions[2].distractors)
        assertEquals(listOf("Elbe", "Oder", "Rhine"), draft.questions[3].distractors)
        assertEquals(listOf(Kind.REPEATED), draft.problems.map { it.kind })
    }

    @Test
    fun `an explanation that runs on is cut at a word`() {
        val long = "word ".repeat(60).trim()
        val q = PackText.read("Theme: T\nQ: Which river runs through Paris?\nA: Seine\nX: Loire | Rhône | Thames\nWhy: $long").questions.single()
        assertTrue(q.explanation.length <= PackValidator.MAX_EXPLANATION)
        assertTrue(q.explanation.endsWith("word…"))
    }

    @Test
    fun `the app's own files read the same as ever`() {
        val file = File("../content/packs/dinosaurs.json")
        val pack = PackJson.decode(file.readText())
        val draft = PackText.read(file.readText())
        assertEquals(pack.id, draft.id)
        assertEquals(pack.category, draft.category)
        assertEquals(pack.name, draft.name)
        assertEquals(emptyList(), draft.problems)
        assertEquals(pack.questions, draft.questions)
    }

    @Test
    fun `json with only what a person would write`() {
        val draft = PackText.read(
            """{"name": "Rivers", "questions": [
                {"q": "Which river runs through Paris?", "a": "Seine", "wrong": ["Loire", "Rhône", "Thames"]},
                {"question": "How many rivers meet at Khartoum?", "answer": 2, "x": "1 | 3 | 4", "level": "hard", "why": "The Blue and the White Nile."}
            ]}""",
        )
        assertNull(draft.id)
        assertTrue(draft.json, "its problems count questions")
        assertFalse(PackText.read(rivers).json)
        assertEquals(emptyList(), draft.problems)
        assertEquals(listOf("Seine", "2"), draft.questions.map { it.answer })
        assertEquals(Difficulty.HARD, draft.questions[1].difficulty)
        assertEquals(listOf("1", "3", "4"), draft.questions[1].distractors)
    }

    @Test
    fun `every bundled theme survives being written as text and read again`() {
        val files = File("../content/packs").listFiles { f -> f.name.endsWith(".json") }!!.sortedBy { it.name }
        assertTrue(files.size > 30)
        for (file in files) {
            val pack: Pack = PackJson.decode(file.readText())
            val text = PackText.write(pack)
            val draft = PackText.read(text)
            assertEquals(emptyList(), draft.problems, file.name)
            assertEquals(pack.name, draft.name, file.name)
            assertEquals(pack.description, draft.description, file.name)
            assertEquals(pack.category, draft.category, file.name)
            fun content(p: List<io.github.huh12312.travelingtrivia.core.model.Question>) =
                p.sortedBy { it.prompt }.map { listOf(it.difficulty, it.prompt, it.answer, it.aliases, it.distractors, it.fillIn, it.explanation) }
            content(pack.questions).zip(content(draft.questions)).forEach { (was, now) -> assertEquals(was, now, file.name) }
            assertEquals(pack.questions.size, draft.questions.size, file.name)
            assertTrue(text.length < file.length(), "${file.name}: text is the smaller of the two")
        }
    }

    @Test
    fun `a question keeps its id when the theme around it changes`() {
        val before = PackText.read(rivers).questions.associate { it.prompt to it.id }
        val after = PackText.read(rivers.replace("Easy", "Hard").replace("Q: Which river runs through Paris?", "Q: Which river is in Rome?\nA: Tiber\nX: Arno | Po | Adige\n\nQ: Which river runs through  PARIS?"))
        assertEquals(before["Which river runs through Paris?"], after.questions.first { it.answer == "Seine" }.id)
    }

    @Test
    fun `the example in the guide is a theme and the prompt's skeleton is not`() {
        val blocks = File("../docs/MAKE_A_THEME.md").readText().split("```").filterIndexed { i, _ -> i % 2 == 1 }
        val example = PackText.read(blocks[0])
        assertEquals("Rivers of the world", example.name)
        assertEquals(emptyList(), example.problems)
        assertEquals(3, example.questions.size)
        assertEquals(emptyList(), PackValidator.validate(example.toPack("rivers")))
        // Someone who pastes the prompt instead of the reply gets no theme, and no question made of placeholders.
        assertEquals(emptyList(), PackText.read(blocks[1]).questions)
    }
}
