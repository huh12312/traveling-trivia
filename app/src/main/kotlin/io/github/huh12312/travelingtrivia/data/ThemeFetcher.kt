package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.core.pack.PackJson
import io.github.huh12312.travelingtrivia.core.pack.PackLink
import io.github.huh12312.travelingtrivia.core.pack.PackLinks
import io.github.huh12312.travelingtrivia.core.pack.PackText
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Why a theme could not be had. Each has a sentence that says what to do next. */
enum class ImportProblem {
    NOT_A_LINK,

    /** A plain http link, or one that leads on to one. */
    NOT_SECURE,

    /** No connection, or no answer in time. */
    OFFLINE,
    NOT_FOUND,
    TOO_LARGE,

    /** GitHub lists 60 folders an hour for people who are not signed in. */
    RATE_LIMITED,

    /** The site answered, but with an error. */
    REFUSED,

    /** A page to look at instead of a file. */
    WEB_PAGE,
    NOT_TEXT,
    NOT_A_THEME,

    /** A file on this device that would not open. */
    UNREADABLE,

    /** Read, but not kept: this device is probably full. */
    STORAGE,
}

/** What is behind a link, a file or a pasted text. */
sealed interface FoundTheme {
    /** Text with questions in it, or with what was wrong with every one of them. */
    data class Theme(val draft: PackText.Draft) : FoundTheme
    data class Folder(val folder: PackLink.Folder, val entries: List<PackLinks.Entry>) : FoundTheme
    data class Nothing(val problem: ImportProblem) : FoundTheme
}

/** The one thing [ThemeFetcher] needs of the network. */
fun interface ThemeHttp {
    /** Gets [url], which has to be https. Never more than [limit] bytes are read. */
    suspend fun get(url: String, limit: Int): Answer

    sealed interface Answer {
        class Body(val bytes: ByteArray) : Answer
        data class Status(val code: Int) : Answer
        data object TooLarge : Answer
        data object NotSecure : Answer
        data object Offline : Answer
    }
}

/**
 * Gets themes and lists of them from the web. The player names the place; nothing here knows of any. All that comes back is
 * treated as text to read questions from, whatever it says.
 */
class ThemeFetcher(private val http: ThemeHttp, private val worker: CoroutineDispatcher = Dispatchers.Default) {
    suspend fun theme(url: String): FoundTheme = when (val got = get(url, PackValidator.MAX_PACK_BYTES)) {
        is Got.Bytes -> withContext(worker) { ThemeText.read(got.bytes) }
        is Got.Failed -> FoundTheme.Nothing(got.problem)
    }

    suspend fun folder(folder: PackLink.Folder): FoundTheme {
        val entries = mutableListOf<PackLinks.Entry>()
        for (page in 1..MAX_PAGES) {
            val url = PackLinks.listing(folder) + if (page > 1) "&page=$page" else ""
            val got = when (val answer = get(url, MAX_LIST_BYTES)) {
                is Got.Bytes -> answer.bytes.decodeToString()
                // GitHub says "forbidden" to someone who has asked too often.
                is Got.Failed -> return FoundTheme.Nothing(
                    if (answer.problem == ImportProblem.REFUSED && answer.code == 403 && folder.host == PackLink.Host.GITHUB) ImportProblem.RATE_LIMITED else answer.problem,
                )
            }
            // A link to a file dressed up as one to a folder is answered with something else than a list.
            entries += withContext(worker) { PackLinks.entries(folder, got) } ?: return FoundTheme.Nothing(ImportProblem.NOT_FOUND)
            // GitHub gives everything at once; GitLab a page at a time, without saying in the list that there is more.
            if (folder.host == PackLink.Host.GITHUB || listed(got) < GITLAB_PAGE) break
        }
        return FoundTheme.Folder(folder, entries.sortedBy { it.folder })
    }

    private fun listed(json: String): Int = (PackJson.json.parseToJsonElement(json) as? JsonArray)?.size ?: 0

    private sealed interface Got {
        class Bytes(val bytes: ByteArray) : Got
        class Failed(val problem: ImportProblem, val code: Int = 0) : Got
    }

    private suspend fun get(url: String, limit: Int): Got = when (val answer = http.get(url, limit)) {
        is ThemeHttp.Answer.Body -> Got.Bytes(answer.bytes)
        ThemeHttp.Answer.TooLarge -> Got.Failed(ImportProblem.TOO_LARGE)
        ThemeHttp.Answer.NotSecure -> Got.Failed(ImportProblem.NOT_SECURE)
        ThemeHttp.Answer.Offline -> Got.Failed(ImportProblem.OFFLINE)
        is ThemeHttp.Answer.Status -> Got.Failed(
            when (answer.code) {
                404, 410 -> ImportProblem.NOT_FOUND
                429 -> ImportProblem.RATE_LIMITED
                else -> ImportProblem.REFUSED
            },
            answer.code,
        )
    }

    private companion object {
        /** GitHub's list of the 1,000 files it shows at most is a little over 1 MB. */
        const val MAX_LIST_BYTES = 4 * 1024 * 1024
        const val GITLAB_PAGE = 100
        const val MAX_PAGES = 5
    }
}

/** From bytes that may be anything to a theme. */
object ThemeText {
    private val page = Regex("^\\s*(<\\?xml[^>]*>\\s*)?(<!--.*?-->\\s*)*<(!doctype\\s+html|html|head|body)\\b", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    fun read(bytes: ByteArray): FoundTheme {
        val text = decode(bytes) ?: return FoundTheme.Nothing(ImportProblem.NOT_TEXT)
        return read(text)
    }

    fun read(text: String): FoundTheme {
        if (page.find(text.take(2_000).removePrefix("\uFEFF")) != null) return FoundTheme.Nothing(ImportProblem.WEB_PAGE)
        val draft = PackText.read(text)
        val nothing = draft.questions.isEmpty() && draft.problems.all { it.kind == PackText.Problem.Kind.NOT_A_THEME }
        return if (nothing) FoundTheme.Nothing(ImportProblem.NOT_A_THEME) else FoundTheme.Theme(draft)
    }

    /** UTF-8, or the UTF-16 some Windows editors save, which starts by saying so. Null for anything else. */
    private fun decode(bytes: ByteArray): String? {
        val charset = when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> Charsets.UTF_16
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> Charsets.UTF_16
            else -> Charsets.UTF_8
        }
        return strict(bytes, charset)?.takeIf { '\u0000' !in it }
    }

    /** A decoder left to itself reports what does not fit instead of papering over it. */
    private fun strict(bytes: ByteArray, charset: Charset): String? = try {
        charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        null
    }
}

/** All of a stream, or null if there is more than [limit] bytes in it. What it says about its own length is not asked. */
fun InputStream.readUpTo(limit: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > limit) return null
        out.write(buffer, 0, n)
    }
}

class OkHttpThemes(base: () -> OkHttpClient = ::OkHttpClient) : ThemeHttp {
    // Lazy, because setting up HTTPS takes a moment and most launches do not need it.
    // Redirects are followed by hand, so that each hop is checked before anything is sent to it.
    private val http by lazy {
        base().newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            // For a server that sends a byte now and then.
            .callTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun get(url: String, limit: Int): ThemeHttp.Answer = withContext(Dispatchers.IO) {
        var next = url.toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return@withContext ThemeHttp.Answer.NotSecure
        repeat(MAX_REDIRECTS + 1) {
            val request = Request.Builder().url(next).header("Accept", "*/*").header("User-Agent", USER_AGENT).build()
            when (val hop = http.newCall(request).answer(limit)) {
                is Hop.Answered -> return@withContext hop.answer
                // Resolved against where it came from, so "//elsewhere/x" and "/x" work.
                is Hop.Onwards -> next = next.resolve(hop.location)?.takeIf { it.isHttps } ?: return@withContext ThemeHttp.Answer.NotSecure
            }
        }
        ThemeHttp.Answer.Status(TOO_MANY_REDIRECTS)
    }

    private sealed interface Hop {
        class Answered(val answer: ThemeHttp.Answer) : Hop
        class Onwards(val location: String) : Hop
    }

    /** One request with its answer read to the end. Cancelling closes the connection. */
    private suspend fun Call.answer(limit: Int): Hop = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = waiting.resume(Hop.Answered(ThemeHttp.Answer.Offline))

            override fun onResponse(call: Call, response: Response) {
                val hop = try {
                    response.use { read(it, limit) }
                } catch (_: IOException) {
                    Hop.Answered(ThemeHttp.Answer.Offline)
                }
                waiting.resume(hop)
            }
        })
    }

    private fun read(response: Response, limit: Int): Hop {
        if (response.isRedirect) return Hop.Onwards(response.header("Location").orEmpty())
        if (response.code != 200) return Hop.Answered(ThemeHttp.Answer.Status(response.code))
        val bytes = response.body.byteStream().readUpTo(limit) ?: return Hop.Answered(ThemeHttp.Answer.TooLarge)
        return Hop.Answered(ThemeHttp.Answer.Body(bytes))
    }

    private companion object {
        /** Says which app is asking and nothing about the device or the player. */
        const val USER_AGENT = "TravelingTrivia"
        const val MAX_REDIRECTS = 5
        const val TOO_MANY_REDIRECTS = 310
    }
}
