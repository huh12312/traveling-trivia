package io.github.huh12312.travelingtrivia.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The client only ever asks for real GitHub addresses. An interceptor notes each one and sends the request to a local
 * server instead, so the address rules are tested as they ship and nothing leaves this machine.
 */
class GitHubClientTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    private val client = GitHubClient {
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            asked += request.url.toString()
            chain.proceed(request.newBuilder().url(server.url(request.url.encodedPath)).build())
        }.build()
    }
    private val target by lazy { File(tmp.root, "x.part") }

    @BeforeTest
    fun start() = server.start()

    @AfterTest
    fun stop() = server.close()

    private fun reply(code: Int, body: String = "") = server.enqueue(MockResponse(code = code, body = body))
    private fun redirect(to: String) = server.enqueue(MockResponse.Builder().code(302).setHeader("Location", to).build())
    private fun apk() = MockResponse.Builder().body(Buffer().write(APK))
    private fun checkProblem() = runBlocking { assertFailsWith<UpdateException> { client.latest() }.problem }
    private fun downloadProblem(release: Release = release()) =
        runBlocking { assertFailsWith<UpdateException> { client.download(release, target) {} }.problem }

    @Test
    fun `asks for the latest release and says nothing about the device`() = runBlocking {
        reply(200, releaseJson())
        assertEquals("0.4.0", client.latest().version)
        assertEquals(listOf(UpdateSource.LATEST_API), asked.toList())
        val headers = server.takeRequest().headers
        assertEquals("application/vnd.github+json", headers["Accept"])
        assertEquals("TravelingTrivia", headers["User-Agent"])
        assertEquals(setOf("accept", "accept-encoding", "connection", "host", "user-agent"), headers.names().map { it.lowercase() }.toSet())
    }

    @Test
    fun `each failure has its own meaning`() {
        val codes = mapOf(403 to UpdateProblem.RATE_LIMITED, 429 to UpdateProblem.RATE_LIMITED, 404 to UpdateProblem.NO_RELEASES, 500 to UpdateProblem.SERVER)
        codes.forEach { (code, problem) ->
            reply(code)
            assertEquals(problem, checkProblem(), "HTTP $code")
        }
        reply(200, "{ nope")
        assertEquals(UpdateProblem.BAD_ANSWER, checkProblem())
        reply(200, " ".repeat(2_000_000))
        assertEquals(UpdateProblem.BAD_ANSWER, checkProblem())
    }

    @Test
    fun `no connection and a silent server`() = runBlocking {
        val offline = GitHubClient { OkHttpClient.Builder().addInterceptor { throw UnknownHostException() }.build() }
        assertEquals(UpdateProblem.OFFLINE, assertFailsWith<UpdateException> { offline.latest() }.problem)
        val impatient = GitHubClient {
            OkHttpClient.Builder().callTimeout(300, TimeUnit.MILLISECONDS)
                .addInterceptor { it.proceed(it.request().newBuilder().url(server.url("/")).build()) }.build()
        }
        server.enqueue(MockResponse.Builder().headersDelay(5, TimeUnit.SECONDS).build())
        assertEquals(UpdateProblem.TIMEOUT, assertFailsWith<UpdateException> { impatient.latest() }.problem)
    }

    @Test
    fun `a check is not sent on to another host`() {
        redirect("https://example.com/")
        assertEquals(UpdateProblem.UNTRUSTED_ADDRESS, checkProblem())
        assertEquals(1, asked.size)
    }

    @Test
    fun `downloads through GitHub's own redirect and reports progress`() = runBlocking {
        redirect("https://release-assets.githubusercontent.com/file?sig=1")
        server.enqueue(apk().build())
        val progress = CopyOnWriteArrayList<Long>()
        client.download(release(), target) { progress += it }
        assertContentEquals(APK, target.readBytes())
        assertEquals("https://release-assets.githubusercontent.com/file?sig=1", asked.last())
        assertEquals(progress.sorted(), progress.toList())
        assertEquals(APK.size.toLong(), progress.last())
    }

    @Test
    fun `never fetches from anywhere else`() {
        listOf("http://github.com/a.apk", "https://example.com/a.apk", "not an address").forEach {
            assertEquals(UpdateProblem.UNTRUSTED_ADDRESS, downloadProblem(release().copy(apkUrl = it)))
        }
        assertEquals(0, asked.size)
        listOf("https://example.com/a.apk", "http://objects.githubusercontent.com/a.apk").forEach {
            redirect(it)
            assertEquals(UpdateProblem.UNTRUSTED_ADDRESS, downloadProblem())
        }
        assertEquals(2, asked.size)
    }

    @Test
    fun `gives up on endless redirects`() {
        repeat(10) { redirect("https://github.com/again") }
        assertEquals(UpdateProblem.SERVER, downloadProblem())
        assertEquals(6, asked.size)
    }

    @Test
    fun `download failures`() {
        reply(404)
        assertEquals(UpdateProblem.NO_APK, downloadProblem())
        server.enqueue(apk().build())
        assertEquals(UpdateProblem.DAMAGED, downloadProblem(release().copy(apkSize = 1_000)))
        server.enqueue(apk().onResponseBody(SocketEffect.ShutdownConnection).build())
        assertEquals(UpdateProblem.CONNECTION_LOST, downloadProblem())
    }

    @Test
    fun `cancelling stops a stalled download at once`() = runBlocking {
        server.enqueue(apk().throttleBody(80_000, 60, TimeUnit.SECONDS).build())
        val started = CompletableDeferred<Unit>()
        val download = async(Dispatchers.Default) { client.download(release(), target) { started.complete(Unit) } }
        withTimeout(10_000) {
            started.await()
            download.cancelAndJoin()
        }
        assertTrue(download.isCancelled)
    }
}
