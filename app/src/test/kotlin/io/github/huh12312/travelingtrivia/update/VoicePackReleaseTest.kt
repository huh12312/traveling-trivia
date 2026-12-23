package io.github.huh12312.travelingtrivia.update

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** The voice pack is published in the same repository as the app. Neither may ever be taken for the other. */
class VoicePackReleaseTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    private val client = GitHubClient(Product.VOICE_PACK) {
        OkHttpClient.Builder().addInterceptor { chain ->
            asked += chain.request().url.toString()
            chain.proceed(chain.request().newBuilder().url(server.url(chain.request().url.encodedPath)).build())
        }.build()
    }

    @BeforeTest
    fun start() = server.start()

    @AfterTest
    fun stop() = server.close()

    private fun app(version: String) = releaseJson(tag = "v$version", file = "TravelingTrivia-$version.apk")
    private fun voice(version: String) = releaseJson(tag = "voice-v$version", file = "TravelingTriviaVoice-$version.apk")
    private fun page(vararg releases: String) = releases.joinToString(",", "[", "]")
    private fun reply(body: String) = server.enqueue(MockResponse(body = body))
    private fun problem() = runBlocking { assertFailsWith<UpdateException> { client.latest() }.problem }

    @Test
    fun `finds the newest voice pack among the app's releases`() = runBlocking {
        reply(page(app("0.6.0"), voice("1.2.0"), app("0.5.0"), voice("1.10.0"), voice("1.9.0")))
        val found = client.latest()
        assertEquals("1.10.0", found.version)
        assertEquals(true, found.apkUrl.endsWith("/TravelingTriviaVoice-1.10.0.apk"))
        assertEquals(APK_SHA, found.sha256)
        assertEquals(listOf(UpdateSource.ALL_API + "1"), asked.toList())
    }

    @Test
    fun `passes over drafts, broken tags and releases without the voice`() {
        val draft = voice("9.0.0").replace("\"draft\": false", "\"draft\": true")
        val wrongFile = releaseJson(tag = "voice-v8.0.0", file = "TravelingTrivia-8.0.0.apk")
        assertEquals("1.0.0", ReleaseJson.parsePage(page(draft, wrongFile, voice("beta"), voice("1.0.0"))).voicePack?.version)
        assertEquals(ReleaseJson.Page(1, null), ReleaseJson.parsePage(page(app("0.5.0"))))
        assertNull(ReleaseJson.parsePage("[]").voicePack)
        assertFailsWith<UpdateException> { ReleaseJson.parsePage("{}") }
    }

    @Test
    fun `turns the page while there are more`() {
        val full = Array(UpdateSource.PAGE_SIZE) { app("0.$it.0") }
        reply(page(*full))
        reply(page(app("0.0.1"), voice("1.0.0")))
        assertEquals("1.0.0", runBlocking { client.latest() }.version)
        assertEquals(listOf(UpdateSource.ALL_API + "1", UpdateSource.ALL_API + "2"), asked.toList())
        reply(page(app("0.0.1")))
        assertEquals(UpdateProblem.NO_RELEASES, problem())
        repeat(9) { reply(page(*full)) }
        assertEquals(UpdateProblem.NO_RELEASES, problem())
        assertEquals(8, asked.size, "and stops somewhere")
    }

    @Test
    fun `downloads it like an update`() = runBlocking {
        reply(page(voice("1.0.0")))
        server.enqueue(MockResponse.Builder().code(302).setHeader("Location", "https://release-assets.githubusercontent.com/x").build())
        server.enqueue(MockResponse.Builder().body(Buffer().write(APK)).build())
        val files = UpdateFiles(File(tmp.root, "voice-pack"))
        val release = client.latest()
        val file = files.fetch(release) { client.download(release, it) {} }
        assertContentEquals(APK, file.readBytes())
    }

    @Test
    fun `the app never takes the voice pack for itself`() {
        // Not by its tag, which versions from 0.4.0 on cannot read as a number either.
        assertNull(AppVersion.parse("voice-v1.0.0"))
        assertEquals(UpdateProblem.BAD_ANSWER, assertFailsWith<UpdateException> { ReleaseJson.parse(voice("1.0.0")) }.problem)
        // And not by a file that was attached to the wrong release.
        val mixed = releaseJson(tag = "v0.6.0", file = "TravelingTriviaVoice-1.0.0.apk")
        assertEquals(UpdateProblem.NO_APK, assertFailsWith<UpdateException> { ReleaseJson.parse(mixed) }.problem)
    }

    @Test
    fun `a first install has to be the voice pack, signed like the app`() {
        val wanted = ApkFacts("app.voice", 0, setOf("key"))
        assertNull(ApkCheck.problem(wanted, ApkFacts("app.voice", 1, setOf("key"))))
        assertEquals(UpdateProblem.NOT_OUR_APP, ApkCheck.problem(wanted, ApkFacts("app", 99, setOf("key"))))
        assertEquals(UpdateProblem.OTHER_SIGNER, ApkCheck.problem(wanted, ApkFacts("app.voice", 1, setOf("somebody else"))))
        assertEquals(UpdateProblem.NOT_NEWER, ApkCheck.problem(wanted.copy(versionCode = 10_000), ApkFacts("app.voice", 10_000, setOf("key"))))
    }
}
