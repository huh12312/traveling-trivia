package io.github.huh12312.travelingtrivia.game

import io.github.huh12312.travelingtrivia.data.ImportProblem
import io.github.huh12312.travelingtrivia.data.ImportedTheme
import io.github.huh12312.travelingtrivia.data.PackRepository
import io.github.huh12312.travelingtrivia.data.RIVERS
import io.github.huh12312.travelingtrivia.data.ThemeFetcher
import io.github.huh12312.travelingtrivia.data.ThemeHttp
import io.github.huh12312.travelingtrivia.data.ThemeText
import io.github.huh12312.travelingtrivia.data.pack
import io.github.huh12312.travelingtrivia.data.question
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The steps of adding a theme, with a made-up network. Everything runs at once unless the network is held up. */
class ImportHolderTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val site = mutableMapOf<String, ThemeHttp.Answer>()
    private val asked = mutableListOf<String>()
    private var hold: CompletableDeferred<Unit>? = null
    private val packs by lazy {
        PackRepository({ listOf(pack("alpha", question("a-e-001"), name = "Alpha")) }, tmp.newFolder("packs"), tmp.newFolder("additions"), Dispatchers.Unconfined)
            .also { runBlocking { it.reload() } }
    }
    private val holder by lazy {
        val fetcher = ThemeFetcher({ url, _ ->
            asked += url
            hold?.await()
            site[url] ?: ThemeHttp.Answer.Status(404)
        }, Dispatchers.Unconfined)
        ImportHolder(CoroutineScope(Dispatchers.Unconfined), packs, fetcher, Dispatchers.Unconfined)
    }

    private fun body(text: String) = ThemeHttp.Answer.Body(text.toByteArray())
    private inline fun <reified T : ImportUi> now(): T = assertIs<T>(holder.ui.value)
    private fun raw(path: String) = "https://raw.githubusercontent.com/owner/project/main/$path"
    private fun folder(vararg names: String) = body(
        names.joinToString(",", "[", "]") { n ->
            if ('.' in n) """{"name":"$n","type":"file","size":100,"download_url":"${raw(n)}"}""" else """{"name":"$n","type":"dir"}"""
        },
    )

    @Test
    fun `a link that is none, or not a safe one, says so without asking anybody`() {
        holder.openLink("rivers of the world")
        assertEquals(ImportProblem.NOT_A_LINK, now<ImportUi.Start>().problem)
        holder.openLink(" http://192.168.0.2:8000/rivers.txt")
        assertEquals(ImportProblem.NOT_SECURE, now<ImportUi.Start>().problem)
        assertEquals(emptyList(), asked)
    }

    @Test
    fun `from a link to a theme`() {
        site["https://example.org/rivers.txt"] = body(RIVERS)
        holder.openLink("https://example.org/rivers.txt")
        assertEquals("Rivers", now<ImportUi.Preview>().name)
        holder.rename("")
        holder.addPreviewed()
        now<ImportUi.Preview>()
        holder.rename("My rivers")
        holder.addPreviewed()
        assertEquals(ImportedTheme.New("my-rivers", "My rivers", 1), now<ImportUi.Finished>().outcomes.single().result)
        assertEquals("https://example.org/rivers.txt", packs.find("my-rivers")?.source)
        assertFalse(holder.back())
    }

    @Test
    fun `a name is suggested from the file, but not made up`() {
        val nameless = RIVERS.substringAfter("\n\n")
        site["https://example.org/big%20rivers.txt"] = body(nameless)
        site["https://example.org/raw"] = body(nameless)
        holder.openLink("https://example.org/big%20rivers.txt")
        assertEquals("Big rivers", now<ImportUi.Preview>().name)
        holder.openLink("https://example.org/raw")
        assertEquals("", now<ImportUi.Preview>().name)
        holder.openFile { "great-lakes.txt" to ThemeText.read(nameless) }
        assertEquals("Great lakes", now<ImportUi.Preview>().name)
        holder.text.value = nameless
        holder.openText()
        assertEquals("", now<ImportUi.Preview>().name)
        assertNull(now<ImportUi.Preview>().link)
    }

    @Test
    fun `pasted text that is far too long is not read`() {
        holder.text.value = RIVERS + "é".repeat(600_000)
        holder.openText()
        assertEquals(ImportProblem.TOO_LARGE, now<ImportUi.Start>().problem)
        assertTrue(holder.text.value.isNotEmpty(), "still there to be cut down")
    }

    @Test
    fun `choosing from folders`() {
        site["https://api.github.com/repos/owner/project/contents/"] = folder("rivers.txt", "broken.txt", "gone.txt", "more", "secret")
        site["https://api.github.com/repos/owner/project/contents/more"] = folder("alpha.txt")
        site["https://api.github.com/repos/owner/project/contents/secret"] = ThemeHttp.Answer.Status(403)
        site[raw("rivers.txt")] = body(RIVERS)
        site[raw("alpha.txt")] = body(RIVERS.replace("Rivers", "Alpha"))
        site[raw("broken.txt")] = body("nothing")
        holder.openLink("owner/project")
        val top = now<ImportUi.Choosing>()
        assertEquals(5, top.here.entries.size)
        holder.select(top.here.usable, on = true)
        assertEquals(DownloadSize(300, atMost = false), now<ImportUi.Choosing>().size)
        assertEquals(1, asked.size, "nothing is downloaded before the size is known")

        holder.into("secret")
        assertEquals(ImportProblem.RATE_LIMITED, now<ImportUi.Choosing>().problem)
        holder.into("more")
        assertNull(now<ImportUi.Choosing>().problem)
        holder.toggle(now<ImportUi.Choosing>().here.themes.single())
        assertTrue(holder.back())
        assertEquals(top.here, now<ImportUi.Choosing>().here)
        assertEquals(4, now<ImportUi.Choosing>().selected.size)

        holder.addSelected()
        val outcomes = now<ImportUi.Finished>().outcomes
        // By name, as the folder shows them: broken, gone, rivers; then the one from the sub-folder.
        assertEquals(listOf(ImportProblem.NOT_A_THEME, ImportProblem.NOT_FOUND, null, null), outcomes.map { it.problem })
        assertEquals(ImportedTheme.Joined("alpha", "Alpha", 1), outcomes.last().result)
        assertEquals(raw("rivers.txt"), packs.find("rivers")?.source)

        site[raw("gone.txt")] = body(RIVERS.replace("Rivers", "Lakes"))
        holder.retry()
        val again = now<ImportUi.Finished>().outcomes
        assertEquals(4, again.size)
        assertEquals(1, again.count { it.problem != null })
        assertEquals("Lakes", packs.find("lakes")?.name)
    }

    @Test
    fun `without a connection the rest is not tried`() {
        site["https://api.github.com/repos/owner/project/contents/"] = folder("a.txt", "b.txt", "c.txt")
        site[raw("a.txt")] = ThemeHttp.Answer.Offline
        holder.openLink("owner/project")
        holder.select(now<ImportUi.Choosing>().here.themes, on = true)
        holder.addSelected()
        assertEquals(List(3) { ImportProblem.OFFLINE }, now<ImportUi.Finished>().outcomes.map { it.problem })
        assertEquals(2, asked.size)
    }

    @Test
    fun `going back gives up waiting`() {
        hold = CompletableDeferred()
        site["https://example.org/rivers.txt"] = body(RIVERS)
        holder.openLink("https://example.org/rivers.txt")
        assertEquals("example.org/rivers.txt", now<ImportUi.Looking>().where)
        assertTrue(holder.back())
        hold!!.complete(Unit)
        assertNull(now<ImportUi.Start>().problem)
        assertFalse(holder.back())
    }

    @Test
    fun `looking for a new version`() {
        val link = "https://example.org/rivers.txt"
        site[link] = body(RIVERS)
        holder.openLink(link)
        holder.rename("My rivers")
        holder.addPreviewed()
        fun check(): VersionCheck.State? {
            holder.checkForNewVersion(packs.find("my-rivers")!!)
            return holder.check.value?.state
        }
        assertFalse(assertIs<VersionCheck.State.Done>(check()).change.any)
        site[link] = body("$RIVERS\nQ: Which river runs through Vienna?\nA: Danube\nX: Elbe | Oder | Rhine")
        assertEquals(1, assertIs<VersionCheck.State.Done>(check()).change.added)
        assertEquals("My rivers", packs.find("my-rivers")?.name)
        // A site that has nothing to offer any more takes nothing away.
        site[link] = body("Moved.")
        assertEquals(ImportProblem.NOT_A_THEME, assertIs<VersionCheck.State.Failed>(check()).problem)
        assertEquals(2, packs.find("my-rivers")?.pack?.questions?.size)

        // Deleted while the answer is on its way: it does not come back.
        site[link] = body(RIVERS)
        hold = CompletableDeferred()
        holder.checkForNewVersion(packs.find("my-rivers")!!)
        runBlocking { packs.deleteUserPack("my-rivers") }
        hold!!.complete(Unit)
        assertNull(packs.find("my-rivers"))
    }
}
