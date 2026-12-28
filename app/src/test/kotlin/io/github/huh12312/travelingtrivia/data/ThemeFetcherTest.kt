package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.core.pack.PackLink
import io.github.huh12312.travelingtrivia.core.pack.PackLinks
import io.github.huh12312.travelingtrivia.core.pack.PackText
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import io.github.huh12312.travelingtrivia.data.ThemeHttp.Answer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal const val RIVERS = "Theme: Rivers\n\nQ: Which river runs through Paris?\nA: Seine\nX: Loire | Oder | Thames\n"

/** What the answers of a site mean, with a made-up network. */
class ThemeFetcherTest {
    private val asked = mutableListOf<String>()
    private val limits = mutableListOf<Int>()
    private fun fetcher(answer: (String) -> Answer) = ThemeFetcher({ url, limit ->
        asked += url
        limits += limit
        answer(url)
    }, Dispatchers.Unconfined)

    private fun body(text: String) = Answer.Body(text.toByteArray())
    private fun theme(answer: Answer) = runBlocking { fetcher { answer }.theme("https://example.org/a.txt") }
    private fun problem(answer: Answer) = assertIs<FoundTheme.Nothing>(theme(answer)).problem

    @Test
    fun `text with questions is a theme`() {
        assertEquals("Rivers", assertIs<FoundTheme.Theme>(theme(body(RIVERS))).draft.name)
        assertEquals("Rivers", assertIs<FoundTheme.Theme>(theme(body("\uFEFF$RIVERS"))).draft.name)
        assertEquals("Rivers", assertIs<FoundTheme.Theme>(theme(Answer.Body(RIVERS.toByteArray(Charsets.UTF_16)))).draft.name)
        assertEquals(listOf("https://example.org/a.txt"), asked.distinct())
        assertEquals(PackValidator.MAX_PACK_BYTES, limits.first())
    }

    @Test
    fun `questions that all went wrong are reported one by one`() {
        val found = assertIs<FoundTheme.Theme>(theme(body("Theme: Rivers\nQ: Which river runs through Paris?\nA: Seine\n")))
        assertEquals(listOf(PackText.Problem.Kind.WRONG_ANSWERS), found.draft.problems.map { it.kind })
    }

    @Test
    fun `what is not a theme`() {
        assertEquals(ImportProblem.NOT_A_THEME, problem(body("Just a note.\nNothing here.")))
        assertEquals(ImportProblem.NOT_A_THEME, problem(body("")))
        assertEquals(ImportProblem.WEB_PAGE, problem(body("\n<!DOCTYPE html>\n<html><body>Q: Which river?</body></html>")))
        assertEquals(ImportProblem.WEB_PAGE, problem(body("<!-- hello --><HTML lang=\"en\">")))
        assertEquals(ImportProblem.NOT_TEXT, problem(Answer.Body(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0, 1))))
        assertEquals(ImportProblem.NOT_TEXT, problem(body("Theme: \u0000")))
    }

    @Test
    fun `each failure has its own meaning`() {
        val expected = mapOf(
            Answer.Offline to ImportProblem.OFFLINE, Answer.TooLarge to ImportProblem.TOO_LARGE, Answer.NotSecure to ImportProblem.NOT_SECURE,
            Answer.Status(404) to ImportProblem.NOT_FOUND, Answer.Status(410) to ImportProblem.NOT_FOUND, Answer.Status(429) to ImportProblem.RATE_LIMITED,
            Answer.Status(403) to ImportProblem.REFUSED, Answer.Status(500) to ImportProblem.REFUSED,
        )
        expected.forEach { (answer, meaning) -> assertEquals(meaning, problem(answer), "$answer") }
    }

    @Test
    fun `a folder on GitHub`() = runBlocking {
        val folder = PackLinks.parse("owner/project") as PackLink.Folder
        val json = """[{"name":"more","type":"dir"},{"name":"b.txt","type":"file","size":7,"download_url":"https://raw.githubusercontent.com/owner/project/main/b.txt"},
            {"name":"a.json","type":"file","size":5,"download_url":"https://raw.githubusercontent.com/owner/project/main/a.json"},{"name":"photo.png","type":"file"}]"""
        val found = assertIs<FoundTheme.Folder>(fetcher { body(json) }.folder(folder))
        assertEquals(listOf("a.json", "b.txt", "more"), found.entries.map { it.name })
        assertEquals(listOf("https://api.github.com/repos/owner/project/contents/"), asked)

        fun problem(answer: Answer) = runBlocking { assertIs<FoundTheme.Nothing>(fetcher { answer }.folder(folder)).problem }
        assertEquals(ImportProblem.RATE_LIMITED, problem(Answer.Status(403)))
        assertEquals(ImportProblem.NOT_FOUND, problem(Answer.Status(404)))
        assertEquals(ImportProblem.NOT_FOUND, problem(body("{\"type\":\"file\"}")))
        assertEquals(emptyList(), assertIs<FoundTheme.Folder>(fetcher { body("[]") }.folder(folder)).entries)
    }

    @Test
    fun `a long folder on GitLab comes in pages`() = runBlocking {
        val folder = PackLinks.parse("https://gitlab.com/group/project/-/tree/main/themes") as PackLink.Folder
        fun page(from: Int, count: Int) = List(count) { """{"name":"t${from + it}.txt","type":"blob"}""" }.joinToString(",", "[", "]")
        val found = assertIs<FoundTheme.Folder>(fetcher { if ("&page=2" in it) body(page(200, 3)) else body(page(100, 100)) }.folder(folder))
        assertEquals(103, found.entries.size)
        assertEquals(2, asked.size)
        assertNull(found.entries.first().bytes)
        // One that never ends is given up on.
        asked.clear()
        fetcher { body(page(100, 100)) }.folder(folder)
        assertEquals(5, asked.size)
    }

    @Test
    fun `reading stops at the limit`() {
        assertEquals(10, ByteArrayInputStream(ByteArray(10)).readUpTo(10)?.size)
        assertNull(ByteArrayInputStream(ByteArray(11)).readUpTo(10))
        assertEquals(0, ByteArrayInputStream(ByteArray(0)).readUpTo(10)?.size)
    }
}

/**
 * The real client only asks for https addresses. An interceptor notes each one and sends the request to a local server
 * instead, so that rule is tested as it ships and nothing leaves this machine.
 */
class OkHttpThemesTest {
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    private val http = OkHttpThemes {
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            asked += request.url.toString()
            chain.proceed(request.newBuilder().url(server.url(request.url.encodedPath)).build())
        }.build()
    }

    @BeforeTest
    fun start() = server.start()

    @AfterTest
    fun stop() = server.close()

    private fun get(url: String = "https://example.org/a.txt", limit: Int = 100) = runBlocking { http.get(url, limit) }
    private fun redirect(to: String) = server.enqueue(MockResponse.Builder().code(302).setHeader("Location", to).build())

    @Test
    fun `gets the text and says nothing about the device`() {
        server.enqueue(MockResponse(code = 200, body = RIVERS))
        assertEquals(RIVERS, assertIs<Answer.Body>(get()).bytes.decodeToString())
        val headers = server.takeRequest().headers
        assertEquals("TravelingTrivia", headers["User-Agent"])
        assertEquals(setOf("accept", "accept-encoding", "connection", "host", "user-agent"), headers.names().map { it.lowercase() }.toSet())
    }

    @Test
    fun `follows redirects, but only to https`() {
        redirect("/b.txt")
        redirect("https://cdn.example.org/c.txt")
        server.enqueue(MockResponse(code = 200, body = "ok"))
        assertIs<Answer.Body>(get())
        assertEquals(listOf("https://example.org/a.txt", "https://example.org/b.txt", "https://cdn.example.org/c.txt"), asked.toList())

        asked.clear()
        redirect("http://example.org/c.txt")
        assertEquals(Answer.NotSecure, get())
        assertEquals(1, asked.size)

        asked.clear()
        listOf("http://example.org/a.txt", "ftp://example.org/a.txt", "file:///sdcard/a.txt", "nonsense").forEach { assertEquals(Answer.NotSecure, get(it)) }
        assertEquals(0, asked.size)

        repeat(10) { redirect("https://example.org/again") }
        assertIs<Answer.Status>(get())
        assertEquals(6, asked.size)
    }

    @Test
    fun `stops at the limit whatever the server says about the length`() {
        server.enqueue(MockResponse(code = 200, body = "x".repeat(100)))
        assertIs<Answer.Body>(get())
        server.enqueue(MockResponse(code = 200, body = "x".repeat(101)))
        assertEquals(Answer.TooLarge, get())
        server.enqueue(MockResponse.Builder().chunkedBody("x".repeat(5_000_000), 10_000).build())
        assertEquals(Answer.TooLarge, get())
    }

    @Test
    fun `errors, no connection and a broken one`() {
        server.enqueue(MockResponse(code = 404))
        assertEquals(Answer.Status(404), get())
        server.enqueue(MockResponse.Builder().body("x".repeat(90)).onResponseBody(SocketEffect.ShutdownConnection).build())
        assertEquals(Answer.Offline, get())
        val offline = OkHttpThemes { OkHttpClient.Builder().addInterceptor { throw UnknownHostException() }.build() }
        assertEquals(Answer.Offline, runBlocking { offline.get("https://example.org/a.txt", 100) })
    }

    @Test
    fun `cancelling ends a stalled request at once`() = runBlocking {
        server.enqueue(MockResponse.Builder().headersDelay(60, TimeUnit.SECONDS).build())
        val waiting = async(Dispatchers.Default) { http.get("https://example.org/a.txt", 100) }
        withTimeout(10_000) {
            while (asked.isEmpty()) delay(10)
            waiting.cancelAndJoin()
        }
        assertTrue(waiting.isCancelled)
    }
}
