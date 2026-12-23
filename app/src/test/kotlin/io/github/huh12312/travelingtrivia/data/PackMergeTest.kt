package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal fun question(id: String, prompt: String = "What is the answer to question $id?", difficulty: Difficulty = Difficulty.EASY) = Question(
    id = id,
    difficulty = difficulty,
    prompt = prompt,
    answer = "Right $id",
    distractors = listOf("Wrong one", "Wrong two", "Wrong three"),
)

internal fun pack(id: String, vararg questions: Question, name: String = id) = Pack(id = id, name = name, questions = questions.toList())

class PackMergeTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val bundled = pack("alpha", question("a-e-001"), question("a-e-002"), name = "Alpha")

    @Test
    fun `bundled packs come first and user packs follow by name`() {
        val result = PackMerge.combine(
            bundled = listOf(bundled),
            additions = emptyList(),
            user = listOf(pack("zeta", question("z-e-001"), name = "Zeta"), pack("beta", question("b-e-001"), name = "beta")),
        )
        assertEquals(listOf("alpha", "beta", "zeta"), result.map { it.id })
        assertEquals(listOf(PackOrigin.BUNDLED, PackOrigin.USER, PackOrigin.USER), result.map { it.origin })
    }

    @Test
    fun `additions are appended to the bundled pack and tracked`() {
        val extra = pack("alpha", question("a-e-101"), question("a-e-102"))
        val merged = PackMerge.combine(listOf(bundled), listOf(extra), emptyList()).single()
        assertEquals(listOf("a-e-001", "a-e-002", "a-e-101", "a-e-102"), merged.pack.questions.map { it.id })
        assertEquals(setOf("a-e-101", "a-e-102"), merged.addedIds)
        assertEquals("Alpha", merged.name)
    }

    @Test
    fun `additions that repeat a bundled id or prompt are dropped`() {
        val extra = pack(
            "alpha",
            question("a-e-001", prompt = "A different prompt with a clashing id?"),
            question("a-e-103", prompt = "what is the ANSWER to question a-e-002"),
            question("a-e-104"),
        )
        val merged = PackMerge.mergeAdditions(bundled, extra)
        assertEquals(setOf("a-e-104"), merged.addedIds)
        assertEquals(3, merged.pack.questions.size)
    }

    @Test
    fun `unplayable questions never reach a game`() {
        val broken = question("a-e-003").copy(distractors = listOf("only one"))
        val merged = PackMerge.combine(listOf(bundled.copy(questions = bundled.questions + broken)), emptyList(), emptyList()).single()
        assertEquals(2, merged.pack.questions.size)
    }

    @Test
    fun `a user file cannot shadow a bundled theme`() {
        val impostor = pack("alpha", question("x-e-001"), name = "Impostor")
        val result = PackMerge.combine(listOf(bundled), emptyList(), listOf(impostor))
        assertEquals(1, result.size)
        assertEquals("Alpha", result.single().name)
    }

    @Test
    fun `additions for a theme that is not bundled are ignored`() {
        val result = PackMerge.combine(listOf(bundled), listOf(pack("ghost", question("g-e-001"))), emptyList())
        assertEquals(listOf("alpha"), result.map { it.id })
    }

    @Test
    fun `slugs are valid pack ids and stay unique`() {
        assertEquals("studio-ghibli-films", PackMerge.slug("Studio Ghibli films!"))
        assertEquals("pokemon", PackMerge.slug("  Pokémon "))
        assertEquals("theme", PackMerge.slug("???"))
        assertEquals("alpha", PackMerge.uniquePackId("Alpha", emptySet()))
        assertEquals("alpha-2", PackMerge.uniquePackId("Alpha", setOf("alpha")))
        assertEquals("alpha-3", PackMerge.uniquePackId("Alpha", setOf("alpha", "alpha-2")))
    }

    private fun repository(userDir: File, additionsDir: File) =
        PackRepository({ listOf(bundled) }, userDir, additionsDir, Dispatchers.Unconfined)

    @Test
    fun `adding to a bundled theme writes an additions file and leaves the theme bundled`(): Unit = runBlocking {
        val userDir = tmp.newFolder("packs")
        val additionsDir = tmp.newFolder("additions")
        val repo = repository(userDir, additionsDir)
        repo.reload()

        val added = repo.addQuestions("alpha", listOf(question("a-e-201"), question("a-e-001")))
        assertEquals(1, added)
        assertTrue(File(additionsDir, "alpha.json").isFile)
        assertTrue(userDir.listFiles().orEmpty().isEmpty())

        // A second repository over the same files sees the merge: it survived a "restart".
        val reloaded = repository(userDir, additionsDir).reload().single()
        assertEquals(PackOrigin.BUNDLED, reloaded.origin)
        assertEquals(setOf("a-e-201"), reloaded.addedIds)

        repo.deleteAdditions("alpha")
        assertEquals(2, repo.find("alpha")?.pack?.questions?.size)
        assertTrue(repo.find("alpha")?.addedIds.orEmpty().isEmpty())
    }

    @Test
    fun `new themes are saved, extended and deleted as user packs`(): Unit = runBlocking {
        val userDir = tmp.newFolder("packs")
        val repo = repository(userDir, tmp.newFolder("additions"))
        repo.reload()

        val id = repo.saveNewTheme("Alpha", "A clash with the bundled id", listOf(question("n-e-001")))
        assertEquals("alpha-2", id)
        assertEquals(PackOrigin.USER, repo.find(id)?.origin)

        assertEquals(1, repo.addQuestions(id, listOf(question("n-e-002"))))
        assertEquals(2, repo.find(id)?.pack?.questions?.size)
        assertEquals(0, repo.addQuestions("missing", listOf(question("n-e-003"))))

        repo.deleteUserPack(id)
        assertNull(repo.find(id))
        assertNotNull(repo.find("alpha"))
    }

    @Test
    fun `a corrupt user file is skipped rather than breaking the list`(): Unit = runBlocking {
        val userDir = tmp.newFolder("packs")
        File(userDir, "broken.json").writeText("{ not json")
        val repo = repository(userDir, tmp.newFolder("additions"))
        assertEquals(listOf("alpha"), repo.reload().map { it.id })
    }

    @Test
    fun `categories stay with bundled themes and never travel to friends`() = runBlocking {
        val shipped = bundled.copy(category = "movies")
        val merged = PackMerge.combine(listOf(shipped), listOf(pack("alpha", question("a-e-101"))), emptyList()).single()
        assertEquals("movies", merged.pack.category)
        assertNull(assertNotNull(PackMerge.shareable(merged)).category)

        // A friend's build has a bundled theme that this one lacks: its questions arrive as a theme of one's own.
        val repo = PackRepository({ emptyList() }, File(tmp.root, "user"), File(tmp.root, "additions"), Dispatchers.Unconfined)
        repo.reload()
        assertEquals(2, repo.saveShared(shipped, added = true, from = "Sam"))
        val saved = assertNotNull(repo.find("alpha"))
        assertNull(saved.pack.category)
        assertEquals(ThemeGroup.MINE, ThemeCatalog.groupOf(saved))
    }
}
