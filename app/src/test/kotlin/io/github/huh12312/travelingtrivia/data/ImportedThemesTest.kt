package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.pack.PackJson
import io.github.huh12312.travelingtrivia.core.pack.PackText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Themes somebody wrote, added from a link, a file or pasted text. */
class ImportedThemesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val bundled = pack("alpha", question("a-e-001"), question("a-e-002"), name = "Alpha")
    private val userDir by lazy { tmp.newFolder("packs") }
    private val additionsDir by lazy { tmp.newFolder("additions") }
    private fun repository(vararg more: Pack) =
        PackRepository({ listOf(bundled) + more }, userDir, additionsDir, Dispatchers.Unconfined)

    private val link = "https://example.org/rivers.txt"
    private val paris = "Q: Which river runs through Paris?\nA: Seine\nX: Loire | Oder | Thames\n"
    private val rome = "Q: Which river runs through Rome?\nA: Tiber\nX: Arno | Po | Adige\n"
    private val vienna = "Q: Which river runs through Vienna?\nA: Danube\nX: Elbe | Oder | Rhine\n"
    private fun rivers(vararg questions: String, heading: String = "Theme: Rivers\nAbout: Long and short.\n") =
        PackText.read(heading + questions.joinToString("\n"))

    @Test
    fun `a theme from a link is one's own and remembers the link`(): Unit = runBlocking {
        val result = repository().saveImported(rivers(paris, rome), link = link)
        assertEquals(ImportedTheme.New("rivers", "Rivers", 2), result)

        val reopened = repository().also { it.reload() }
        val kept = assertNotNull(reopened.find("rivers"))
        assertEquals(PackOrigin.USER, kept.origin)
        assertEquals(link, kept.source)
        assertNull(kept.sharedFrom)
        assertEquals("Long and short.", kept.pack.description)
        assertFalse(File(tmp.root, "shared-themes.json").exists())

        reopened.deleteUserPack("rivers")
        assertNull(reopened.find("rivers"))
        // Another theme that gets the id later has nothing to do with the link.
        reopened.saveNewTheme("Rivers", "", listOf(question("x-e-001")))
        assertNull(reopened.find("rivers")?.source)
    }

    @Test
    fun `the same link again replaces what it gave and questions keep their ids`(): Unit = runBlocking {
        val repo = repository()
        repo.saveImported(rivers(paris, rome), link = link)
        val seine = repo.find("rivers")!!.pack.questions.first().id

        val newer = rivers(paris + "Why: It really does.\n", vienna, heading = "Theme: Great rivers\n")
        val result = assertIs<ImportedTheme.Updated>(repo.saveImported(newer, link = link))
        assertEquals(ImportedTheme.Updated("rivers", "Great rivers", ThemeChange(added = 1, removed = 1, changed = 1, heading = true)), result)
        val now = assertNotNull(repo.find("rivers"))
        assertEquals("Great rivers", now.name)
        assertEquals(listOf("Seine", "Danube"), now.pack.questions.map { it.answer })
        assertEquals(seine, now.pack.questions.first().id)
        assertEquals(link, now.source)
        assertEquals(listOf("rivers.json"), userDir.list()?.toList())

        val same = assertIs<ImportedTheme.Updated>(repo.saveImported(newer, link = link))
        assertFalse(same.change.any)
    }

    @Test
    fun `questions added here outlive a new version`(): Unit = runBlocking {
        val repo = repository()
        repo.saveImported(rivers(paris, rome), link = link)
        repo.addQuestions("rivers", listOf(question("x-e-001", prompt = "My very own question?")))
        repo.saveShared(repo.find("rivers")!!.pack.copy(questions = listOf(question("f-e-001", prompt = "A question from a friend?"))), added = false, from = "Quiet Tiger")

        // The new version has a different question with the id of one's own.
        val newer = rivers(paris, vienna).let { d -> d.copy(questions = d.questions.dropLast(1) + d.questions.last().copy(id = "x-e-001")) }
        val change = assertIs<ImportedTheme.Updated>(repo.saveImported(newer, link = link)).change
        assertEquals(1, change.removed, "only Rome")
        val prompts = { repo.find("rivers")!!.pack.questions.map { it.prompt } }
        assertEquals(
            listOf("Which river runs through Paris?", "Which river runs through Vienna?", "My very own question?", "A question from a friend?"),
            prompts(),
        )
        // And the version after that.
        repo.saveImported(rivers(rome), link = link)
        assertEquals(listOf("Which river runs through Rome?", "My very own question?", "A question from a friend?"), prompts())
    }

    @Test
    fun `a file or pasted text is a theme of its own each time`(): Unit = runBlocking {
        val repo = repository()
        assertEquals("rivers", repo.saveImported(rivers(paris)).id)
        assertEquals("rivers-2", repo.saveImported(rivers(rome)).id)
        // Another link is another theme too.
        assertEquals("rivers-3", repo.saveImported(rivers(rome), link = link).id)
        assertEquals("rivers-4", repo.saveImported(rivers(rome), link = "$link?2").id)
        assertEquals(listOf(null, null, link, "$link?2"), listOf("rivers", "rivers-2", "rivers-3", "rivers-4").map { repo.find(it)?.source })
        assertEquals("my-streams", repo.saveImported(rivers(rome), name = " My streams ").id)
        assertEquals("My streams", repo.find("my-streams")?.name)
        assertFailsWith<IllegalArgumentException> { repo.saveImported(rivers(rome), name = " ") }
    }

    @Test
    fun `the id in the app's own files is kept while it is free`(): Unit = runBlocking {
        val repo = repository()
        val file = PackText.read(PackJson.encode(pack("river-quiz", question("r-e-001"), name = "Rivers").copy(category = "knowledge")))
        assertEquals("river-quiz", repo.saveImported(file).id)
        assertEquals("rivers", repo.saveImported(file).id)
        assertEquals("r-e-001", repo.find("river-quiz")?.pack?.questions?.single()?.id)
    }

    @Test
    fun `a theme that comes with the app only gains what is new`(): Unit = runBlocking {
        val repo = repository()
        val same = PackText.read(PackJson.encode(bundled.copy(name = "Renamed")))
        assertEquals(ImportedTheme.Joined("alpha", "Alpha", 0), repo.saveImported(same, link = link))
        assertEquals(listOf("alpha"), repo.packs.value?.map { it.id })
        assertFalse(File(additionsDir, "alpha.json").exists())

        val byName = rivers(paris, rome, heading = "Theme: ALPHA\n")
        assertEquals(ImportedTheme.Joined("alpha", "Alpha", 2), repo.saveImported(byName, link = link))
        assertEquals(ImportedTheme.Joined("alpha", "Alpha", 0), repo.saveImported(byName, link = link))
        val alpha = assertNotNull(repo.find("alpha"))
        assertEquals(PackOrigin.BUNDLED, alpha.origin)
        assertEquals(2, alpha.addedIds.size)
        assertNull(alpha.source)
        // Under another name it is the player's own.
        assertEquals("beta", repo.saveImported(byName, name = "Beta", link = link).id)
    }

    @Test
    fun `a known category puts it under that heading and it is still one's own`(): Unit = runBlocking {
        val repo = repository()
        repo.saveImported(rivers(paris, heading = "Theme: Rivers\nCategory: Knowledge\n"), link = link)
        repo.saveImported(rivers(paris, heading = "Theme: Streams\nCategory: podcasts\n"))
        val known = assertNotNull(repo.find("rivers"))
        assertEquals("knowledge", known.pack.category)
        assertEquals(ThemeGroup.KNOWLEDGE, ThemeCatalog.groupOf(known))
        assertEquals(PackOrigin.USER, known.origin)
        assertNotNull(PackMerge.shareable(known))
        val unknown = assertNotNull(repo.find("streams"))
        assertNull(unknown.pack.category)
        assertEquals(ThemeGroup.MINE, ThemeCatalog.groupOf(unknown))
        repo.deleteUserPack("rivers")
        assertNull(repo.find("rivers"))
    }

    @Test
    fun `the link moves along when a newer version of the app takes the id`(): Unit = runBlocking {
        repository().saveImported(rivers(paris), link = link)
        val updated = repository(pack("rivers", question("b-e-001"), name = "Rivers"))
        updated.reload()
        assertNull(updated.find("rivers")?.source)
        assertEquals(link, updated.find("rivers-2")?.source)
        // It is still the same theme to its link, whatever it is called.
        assertEquals("rivers-2", assertIs<ImportedTheme.Updated>(updated.saveImported(rivers(paris, rome), link = link)).id)
    }

    @Test
    fun `a damaged record costs only the links`(): Unit = runBlocking {
        repository().saveImported(rivers(paris), link = link)
        File(tmp.root, "imported-themes.json").writeText("{ damaged")
        val repo = repository().also { it.reload() }
        assertNotNull(repo.find("rivers"))
        assertNull(repo.find("rivers")?.source)
        assertTrue(File(userDir, "rivers.json").exists())
    }
}
