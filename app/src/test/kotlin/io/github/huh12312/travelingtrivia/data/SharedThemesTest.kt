package io.github.huh12312.travelingtrivia.data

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

/** What a host can pass on, and what keeping it does to the themes already here. */
class SharedThemesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val bundled = pack("alpha", question("a-e-001"), question("a-e-002"), name = "Alpha")
    private val films = pack("films", question("f-e-001"), question("f-e-002"), name = "Films")

    private val userDir by lazy { tmp.newFolder("packs") }
    private val additionsDir by lazy { tmp.newFolder("additions") }
    private fun repository() = PackRepository({ listOf(bundled) }, userDir, additionsDir, Dispatchers.Unconfined)

    @Test
    fun `only what the host made is shareable`() {
        val extra = pack("alpha", question("a-e-101"))
        val (plain) = PackMerge.combine(listOf(bundled), emptyList(), emptyList())
        val (extended, own) = PackMerge.combine(listOf(bundled), listOf(extra), listOf(films))
        assertNull(PackMerge.shareable(plain))
        assertEquals(listOf("a-e-101"), PackMerge.shareable(extended)?.questions?.map { it.id })
        assertEquals("alpha", PackMerge.shareable(extended)?.id)
        assertEquals(films, PackMerge.shareable(own))
    }

    @Test
    fun `a new theme is kept for good, says who it is from, and can be passed on or deleted`(): Unit = runBlocking {
        val repo = repository()
        assertEquals(2, repo.saveShared(films, added = false, from = "Quiet Tiger"))

        val reopened = repository().also { it.reload() }
        val kept = assertNotNull(reopened.find("films"))
        assertEquals(films, kept.pack)
        assertEquals(PackOrigin.USER, kept.origin)
        assertEquals("Quiet Tiger", kept.sharedFrom)
        assertEquals(films, PackMerge.shareable(kept))

        reopened.deleteUserPack("films")
        assertNull(reopened.find("films"))
        // A theme of one's own that later gets the same id is one's own.
        val id = reopened.saveNewTheme("Films", "", listOf(question("x-e-001")))
        assertEquals("films", id)
        assertNull(reopened.find(id)?.sharedFrom)
    }

    @Test
    fun `a theme whose id a newer version of the app now bundles is kept under a new id`(): Unit = runBlocking {
        // Saved while "films" was not bundled...
        repository().saveShared(films, added = false, from = "Quiet Tiger")
        // ...then an update ships its own "films".
        val shipped = pack("films", question("b-e-001"), name = "Films, bundled")
        val updated = PackRepository({ listOf(bundled, shipped) }, userDir, additionsDir, Dispatchers.Unconfined)
        updated.reload()

        assertEquals(shipped.questions, updated.find("films")?.pack?.questions)
        assertEquals(PackOrigin.BUNDLED, updated.find("films")?.origin)
        val moved = assertNotNull(updated.find("films-2"))
        assertEquals(films.questions, moved.pack.questions)
        assertEquals(PackOrigin.USER, moved.origin)
        assertEquals("Quiet Tiger", moved.sharedFrom)
        assertEquals(listOf("films-2.json"), userDir.list()?.sorted())
        // Loading again changes nothing more.
        updated.reload()
        assertEquals(listOf("films-2.json"), userDir.list()?.sorted())
    }

    @Test
    fun `saving again adds only what is new and leaves the rest alone`(): Unit = runBlocking {
        val repo = repository()
        repo.saveShared(films, added = false, from = "Quiet Tiger")
        assertEquals(0, repo.saveShared(films, added = false, from = "Quiet Tiger"))
        val edited = films.questions[0].copy(explanation = "Changed by the host.")
        val newer = films.copy(description = "Changed too", questions = listOf(edited, films.questions[1], question("f-e-003")))
        assertEquals(1, repo.saveShared(newer, added = false, from = "Swift Fox"))
        val kept = assertNotNull(repo.find("films"))
        assertEquals(films.questions + question("f-e-003"), kept.pack.questions)
        assertEquals("", kept.pack.description)
        assertEquals("Quiet Tiger", kept.sharedFrom)
    }

    @Test
    fun `an id that is taken by a different question keeps its question, and the newcomer gets another id`() {
        val theirs = pack("films", question("f-e-001", prompt = "Something else entirely, is it not?"), name = "Films")
        val fresh = PackMerge.newQuestions(films, theirs).single()
        assertTrue(fresh.id.startsWith("f-e-001-"), fresh.id)
        assertEquals(theirs.questions[0], fresh.copy(id = "f-e-001"))
        // The same again is recognised by what it asks.
        assertTrue(PackMerge.newQuestions(films.copy(questions = films.questions + fresh), theirs).isEmpty())
    }

    @Test
    fun `a different theme with the same id is kept beside the one already here`(): Unit = runBlocking {
        val repo = repository()
        val mine = repo.saveNewTheme("Films", "", listOf(question("m-e-001")))
        assertEquals("films", mine)
        repo.saveShared(films.copy(name = "Silent films"), added = false, from = "Quiet Tiger")
        assertEquals(listOf("m-e-001"), repo.find("films")?.pack?.questions?.map { it.id })
        assertEquals("Silent films", repo.find("silent-films")?.name)
        // And found again under its new id.
        assertEquals(0, repo.saveShared(films.copy(name = "Silent films"), added = false, from = "Quiet Tiger"))
    }

    @Test
    fun `a shared theme cannot replace or shadow a bundled one`(): Unit = runBlocking {
        val repo = repository()
        repo.saveShared(pack("alpha", question("z-e-001"), name = "Alpha"), added = false, from = "Quiet Tiger")
        assertEquals(bundled, repo.find("alpha")?.pack)
        assertEquals(PackOrigin.USER, repo.find("alpha-2")?.origin)
    }

    @Test
    fun `questions added to a bundled theme join the guest's own`(): Unit = runBlocking {
        val repo = repository()
        repo.reload()
        repo.addQuestions("alpha", listOf(question("a-e-101", prompt = "My very own question?")))
        val theirs = pack("alpha", question("a-e-101"), question("a-e-102"), question("a-e-002"), name = "Alpha")
        assertEquals(2, repo.saveShared(theirs, added = true, from = "Quiet Tiger"))
        val alpha = assertNotNull(repo.find("alpha"))
        assertEquals("My very own question?", alpha.pack.questions.single { it.id == "a-e-101" }.prompt)
        assertEquals(bundled.questions, alpha.pack.questions.take(2))
        assertEquals(3, alpha.addedIds.size)
        assertEquals(2, alpha.sharedIds.size)
        assertNull(alpha.sharedFrom, "partly the guest's own")
        assertTrue(File(userDir, "alpha.json").exists().not())

        repo.deleteAdditions("alpha")
        repo.saveShared(theirs, added = true, from = "Quiet Tiger")
        assertEquals("Quiet Tiger", repo.find("alpha")?.sharedFrom)
    }

    @Test
    fun `a file that cannot be read is not replaced`(): Unit = runBlocking {
        File(userDir, "films.json").writeText("{ damaged")
        val repo = repository()
        repo.saveShared(films, added = false, from = "Quiet Tiger")
        assertEquals("{ damaged", File(userDir, "films.json").readText())
        assertEquals("Films", repo.find("films-2")?.name)
    }

    @Test
    fun `a damaged or enormous file is passed over and kept`(): Unit = runBlocking {
        // Sparse, so this costs no disk. Reading it would take more memory than the tests have.
        java.io.RandomAccessFile(File(userDir, "films.json"), "rw").use { it.setLength(8L shl 30) }
        File(additionsDir, "alpha.json").writeText("{ damaged")
        File(tmp.root, "shared-themes.json").writeText("[".repeat(100_000))
        val repo = repository()
        assertEquals(listOf("alpha"), repo.reload().map { it.id })
        assertEquals(bundled, repo.find("alpha")?.pack)

        // New themes and questions go next to them, not over them.
        assertEquals("films-2", repo.saveNewTheme("Films", "", films.questions))
        assertEquals(8L shl 30, File(userDir, "films.json").length())
        assertEquals(1, repo.addQuestions("alpha", listOf(question("a-e-101"))))
        assertEquals("{ damaged", File(additionsDir, "alpha.json.unreadable").readText())
        assertEquals(setOf("a-e-101"), repository().also { it.reload() }.find("alpha")?.addedIds)
    }

    @Test
    fun `a theme that is full takes no more and can still be read`(): Unit = runBlocking {
        val repo = repository()
        val heavy = List(150) { n -> question("h-e-$n").copy(aliases = List(50) { "$n $it".padEnd(200, 'a') }) }
        val id = repo.saveNewTheme("Heavy", "", heavy)
        val kept = assertNotNull(repo.find(id)).pack.questions.size
        assertTrue(kept in 50..149, "$kept")
        assertEquals(0, repo.addQuestions(id, heavy.takeLast(1)))
        assertEquals(0, repo.saveShared(pack(id, heavy.last(), name = "Heavy"), added = false, from = "Quiet Tiger"))
        assertEquals(kept, repository().also { it.reload() }.find(id)?.pack?.questions?.size)
    }
}
