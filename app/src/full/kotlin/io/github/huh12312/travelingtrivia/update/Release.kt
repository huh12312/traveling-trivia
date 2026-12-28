package io.github.huh12312.travelingtrivia.update

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Where updates come from. A fork only has to change [REPO]. */
object UpdateSource {
    const val REPO = "huh12312/traveling-trivia"
    const val LATEST_API = "https://api.github.com/repos/$REPO/releases/latest"
    const val RELEASE_PAGE = "https://github.com/$REPO/releases/latest"

    /** Every release, newest first, [PAGE_SIZE] at a time; add the number of the page, from 1. */
    const val PAGE_SIZE = 100
    const val ALL_API = "https://api.github.com/repos/$REPO/releases?per_page=$PAGE_SIZE&page="
}

/** What is published in the repository. */
enum class Product {
    /** Traveling Trivia itself: the release GitHub calls the latest. */
    APP,

    /**
     * The voice pack, a separate app: releases tagged "voice-v1.0.0". They are never the repository's latest release, because
     * version 0.4.0 of the app takes its own updates from there without looking at what it gets.
     */
    VOICE_PACK,
}

/** A published version that can be downloaded. Stored between launches, so an update found once stays found. */
@Serializable
data class Release(
    /** Without the leading "v". */
    val version: String,
    /** The release notes as plain text; empty when there is nothing worth reading. */
    val notes: String,
    val pageUrl: String,
    val apkUrl: String,
    val apkSize: Long,
    /** Lower-case hex, or null when GitHub did not give one. */
    val sha256: String? = null,
)

/** Turns GitHub's answers into a [Release]. */
object ReleaseJson {
    private const val VOICE_TAG = "voice-"
    private const val VOICE_FILE = "TravelingTriviaVoice-"
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Dto(
        @SerialName("tag_name") val tag: String,
        val body: String? = null,
        val draft: Boolean = false,
        @SerialName("html_url") val page: String? = null,
        val assets: List<Asset> = emptyList(),
    )

    @Serializable
    private data class Asset(
        val name: String,
        @SerialName("browser_download_url") val url: String,
        val size: Long = 0,
        val digest: String? = null,
    )

    /**
     * The app's own release.
     * @throws UpdateException when the answer cannot be read or has no app file in it.
     */
    fun parse(text: String): Release {
        val dto = decode(Dto.serializer(), text)
        if (AppVersion.parse(dto.tag) == null) throw UpdateException(UpdateProblem.BAD_ANSWER)
        return release(dto, dto.tag) { !it.startsWith(VOICE_FILE) } ?: throw UpdateException(UpdateProblem.NO_APK)
    }

    /** A page of all releases. [voicePack] is the newest voice pack on it that can be downloaded; [size] counts every release. */
    data class Page(val size: Int, val voicePack: Release?)

    /** @throws UpdateException when the answer cannot be read. */
    fun parsePage(text: String): Page {
        val all = decode(ListSerializer(Dto.serializer()), text)
        val voicePacks = all.filter { !it.draft && it.tag.startsWith(VOICE_TAG) }.mapNotNull { dto ->
            val version = dto.tag.removePrefix(VOICE_TAG)
            AppVersion.parse(version)?.let { number -> release(dto, version) { it.startsWith(VOICE_FILE) }?.let { number to it } }
        }
        return Page(all.size, voicePacks.maxByOrNull { it.first }?.second)
    }

    private fun <T> decode(serializer: DeserializationStrategy<T>, text: String): T = try {
        json.decodeFromString(serializer, text)
    } catch (e: SerializationException) {
        throw UpdateException(UpdateProblem.BAD_ANSWER, e)
    } catch (e: IllegalArgumentException) {
        throw UpdateException(UpdateProblem.BAD_ANSWER, e)
    }

    /** Null when there is no app file whose name is [wanted]. */
    private fun release(dto: Dto, version: String, wanted: (String) -> Boolean): Release? {
        val apk = dto.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) && it.size > 0 && wanted(it.name) } ?: return null
        return Release(
            version = version.trim().removePrefix("v").removePrefix("V"),
            notes = ReleaseNotes.plain(dto.body.orEmpty()),
            pageUrl = dto.page?.takeIf(UpdateUrls::isReleasePage) ?: UpdateSource.RELEASE_PAGE,
            apkUrl = apk.url,
            apkSize = apk.size,
            sha256 = sha256(apk.digest),
        )
    }

    /** The hex part of `sha256:<hex>`; null for anything else. */
    internal fun sha256(digest: String?): String? = digest?.trim()?.lowercase()
        ?.takeIf { Regex("sha256:[0-9a-f]{64}").matches(it) }
        ?.removePrefix("sha256:")
}

/** Release notes are Markdown. This keeps the words and drops the markup. */
object ReleaseNotes {
    private const val MAX_LINES = 14
    private const val MAX_CHARS = 900

    fun plain(markdown: String): String {
        val lines = markdown
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .filterNot { "Full Changelog" in it }
            .map(::line)
        // One blank line between paragraphs at most, none at the ends.
        val kept = lines.filterIndexed { i, s -> s.isNotEmpty() || (i > 0 && lines[i - 1].isNotEmpty()) }
            .dropWhile { it.isEmpty() }
            .dropLastWhile { it.isEmpty() }
        val short = kept.take(MAX_LINES).joinToString("\n")
        return if (short.length > MAX_CHARS || kept.size > MAX_LINES) short.take(MAX_CHARS).trimEnd() + "…" else short
    }

    private fun line(raw: String): String = raw.trim()
        .replace(Regex("^#{1,6}\\s+"), "")
        .replace(Regex("^[*+-]\\s+"), "• ")
        .replace(Regex("^>\\s?"), "")
        .replace(Regex("!\\[([^\\]]*)]\\([^)]*\\)"), "$1")
        .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
        // GitHub's generated notes: "Fix the timer by @someone in https://github.com/…/pull/12".
        .replace(Regex("\\s+by @\\S+ in https?://\\S+$"), "")
        .replace(Regex("</?[A-Za-z][^>]*>"), "")
        .replace("**", "").replace("__", "").replace("`", "")
        .trim()
}
