package io.github.huh12312.travelingtrivia.update

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** The two things the updater asks of GitHub. Both throw [UpdateException] when they fail. */
interface UpdateServer {
    suspend fun latest(): Release

    /** Downloads [release] into [target], replacing what is there. The caller checks and cleans up the file. */
    suspend fun download(release: Release, target: File, onProgress: (Long) -> Unit)
}

class GitHubClient(private val product: Product = Product.APP, base: () -> OkHttpClient = ::OkHttpClient) : UpdateServer {
    // Lazy, because setting up HTTPS takes a moment and most launches do not need it.
    // Redirects are followed by hand, so that each hop is checked before anything is sent to it.
    private val http by lazy {
        base().newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun latest(): Release = when (product) {
        Product.APP -> ReleaseJson.parse(ask(UpdateSource.LATEST_API, MAX_ANSWER_BYTES))
        Product.VOICE_PACK -> latestVoicePack()
    }

    /** The first page nearly always has it. Releases come newest first, so the newest voice pack is on the first page that has any. */
    private suspend fun latestVoicePack(): Release {
        for (number in 1..MAX_PAGES) {
            val page = ReleaseJson.parsePage(ask(UpdateSource.ALL_API + number, MAX_LIST_BYTES))
            page.voicePack?.let { return it }
            if (page.size < UpdateSource.PAGE_SIZE) break
        }
        throw UpdateException(UpdateProblem.NO_RELEASES)
    }

    private suspend fun ask(address: String, limit: Long): String = request(
        start = address,
        accept = "application/vnd.github+json",
        startAllowed = UpdateUrls::api,
        redirectAllowed = UpdateUrls::api,
        missing = UpdateProblem.NO_RELEASES,
    ) { response ->
        val source = response.body.source()
        if (source.request(limit + 1)) throw UpdateException(UpdateProblem.BAD_ANSWER)
        source.readUtf8()
    }

    override suspend fun download(release: Release, target: File, onProgress: (Long) -> Unit) = request(
        start = release.apkUrl,
        accept = "application/octet-stream",
        startAllowed = UpdateUrls::download,
        redirectAllowed = UpdateUrls::downloadRedirect,
        missing = UpdateProblem.NO_APK,
    ) { response ->
        val step = maxOf(release.apkSize / 100, 1L)
        var received = 0L
        var reported = 0L
        val buffer = ByteArray(64 * 1024)
        val input = response.body.byteStream()
        val out = storage { FileOutputStream(target) }
        out.use {
            while (true) {
                ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                received += n
                if (received > release.apkSize) throw UpdateException(UpdateProblem.DAMAGED)
                storage { out.write(buffer, 0, n) }
                if (received - reported >= step || received == release.apkSize) {
                    reported = received
                    onProgress(received)
                }
            }
        }
    }

    private suspend fun <T> request(
        start: String,
        accept: String,
        startAllowed: (HttpUrl) -> Boolean,
        redirectAllowed: (HttpUrl) -> Boolean,
        /** What "not found" means for this request. */
        missing: UpdateProblem,
        read: CoroutineScope.(Response) -> T,
    ): T = coroutineScope {
        val current = AtomicReference<Call?>()
        // A blocked read does not notice cancellation; closing the connection under it does the job.
        val watcher = launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                current.get()?.cancel()
            }
        }
        try {
            withContext(Dispatchers.IO) {
                var url = start.toHttpUrlOrNull()?.takeIf(startAllowed) ?: throw UpdateException(UpdateProblem.UNTRUSTED_ADDRESS)
                repeat(MAX_REDIRECTS + 1) {
                    val call = http.newCall(
                        Request.Builder().url(url).header("Accept", accept).header("User-Agent", USER_AGENT).build(),
                    )
                    current.set(call)
                    ensureActive()
                    call.execute().use { response ->
                        if (!response.isRedirect) {
                            problemFor(response.code, missing)?.let { throw UpdateException(it) }
                            return@withContext read(response)
                        }
                        url = response.header("Location")?.let(url::resolve)?.takeIf(redirectAllowed)
                            ?: throw UpdateException(UpdateProblem.UNTRUSTED_ADDRESS)
                    }
                }
                throw UpdateException(UpdateProblem.SERVER)
            }
        } catch (e: IOException) {
            // Cancelled: the error is only the connection being closed.
            ensureActive()
            throw e as? UpdateException ?: UpdateException(problemFor(e), e)
        } finally {
            watcher.cancel()
        }
    }

    private fun problemFor(code: Int, missing: UpdateProblem): UpdateProblem? = when (code) {
        200 -> null
        403, 429 -> UpdateProblem.RATE_LIMITED
        404 -> missing
        else -> UpdateProblem.SERVER
    }

    private fun problemFor(e: IOException): UpdateProblem = when (e) {
        is UnknownHostException, is ConnectException, is NoRouteToHostException -> UpdateProblem.OFFLINE
        is InterruptedIOException -> UpdateProblem.TIMEOUT
        else -> UpdateProblem.CONNECTION_LOST
    }

    private inline fun <T> storage(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw UpdateException(UpdateProblem.STORAGE, e)
    }

    private companion object {
        /** Says which app is asking and nothing about the device or the player. */
        const val USER_AGENT = "TravelingTrivia"
        const val MAX_REDIRECTS = 5
        const val MAX_ANSWER_BYTES = 1L shl 20
        const val MAX_LIST_BYTES = 4L shl 20
        const val MAX_PAGES = 5
    }
}
