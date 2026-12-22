package io.github.huh12312.travelingtrivia.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertTrue

/** Cancelling the collector must close the HTTP connection, not just stop waiting for it. */
class CancellationTest {

    /**
     * A server that accepts a request and then never answers, and notices when the client hangs up.
     * When [getReply] is set, GET requests are answered with it so a run can get past its first lookup.
     */
    private class HangingServer(private val getReply: String? = null) : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        private val pool = Executors.newCachedThreadPool()
        val hanging = CountDownLatch(1)
        val clientHungUp = CountDownLatch(1)
        val url: String get() = "http://${socket.inetAddress.hostAddress}:${socket.localPort}"

        init {
            pool.execute {
                while (true) {
                    val client = try {
                        socket.accept()
                    } catch (e: IOException) {
                        break
                    }
                    pool.execute { serve(client) }
                }
            }
        }

        private fun serve(client: Socket): Unit = client.use {
            try {
                val input = client.getInputStream().buffered()
                val requestLine = input.line() ?: return
                while (true) {
                    val header = input.line() ?: return
                    if (header.isEmpty()) break
                }
                if (getReply != null && requestLine.startsWith("GET ")) {
                    val body = getReply.toByteArray()
                    val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                    client.getOutputStream().apply { write(head.toByteArray() + body); flush() }
                    return
                }
                hanging.countDown()
                try {
                    while (input.read() != -1) {
                        // Drain until the client hangs up.
                    }
                } catch (e: IOException) {
                    // A reset is also the client going away.
                }
                clientHungUp.countDown()
            } catch (e: IOException) {
                // The test is over.
            }
        }

        private fun InputStream.line(): String? {
            val out = StringBuilder()
            while (true) {
                val byte = read()
                if (byte == -1) return null
                if (byte == '\n'.code) return out.toString().trimEnd('\r')
                out.append(byte.toChar())
            }
        }

        override fun close() {
            socket.close()
            pool.shutdownNow()
        }
    }

    private fun assertCancellationClosesTheCall(provider: LlmProvider, server: HangingServer) = server.use {
        val endpoints = LlmEndpoints(
            anthropicBaseUrl = server.url,
            openAiBaseUrl = server.url + "/v1",
            openRouterBaseUrl = server.url + "/api/v1",
            maxRetries = 0,
        )
        val flow = QuestionGenerators.create(endpoints)
            .generate(LlmSettings(provider, TEST_KEY), GenerationRequest("Moomins", perDifficulty = 2))
        runBlocking {
            val job = launch(Dispatchers.Default) { flow.collect() }
            assertTrue(server.hanging.await(15, TimeUnit.SECONDS), "the request never reached the server")
            withTimeout(10_000) { job.cancelAndJoin() }
        }
        assertTrue(
            server.clientHungUp.await(15, TimeUnit.SECONDS),
            "cancelling the collector left the HTTP call to ${provider.displayName} open",
        )
    }

    @Test
    fun `cancelling closes an in-flight OpenAI call`() =
        assertCancellationClosesTheCall(LlmProvider.OPENAI, HangingServer())

    @Test
    fun `cancelling closes an in-flight OpenRouter call`() =
        assertCancellationClosesTheCall(LlmProvider.OPENROUTER, HangingServer())

    @Test
    fun `cancelling closes an in-flight Claude model lookup`() =
        assertCancellationClosesTheCall(LlmProvider.ANTHROPIC, HangingServer())

    @Test
    fun `cancelling closes an in-flight Claude streaming call`() =
        assertCancellationClosesTheCall(
            LlmProvider.ANTHROPIC,
            HangingServer(getReply = """{"type":"model","id":"claude-opus-5-6","display_name":"Claude Opus 5.6","created_at":"2026-10-01T00:00:00Z","max_tokens":128000}"""),
        )
}
