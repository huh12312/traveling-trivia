package io.github.huh12312.travelingtrivia.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Where updates come from. A fork only has to change [REPO]. */
object UpdateSource {
    const val REPO = "huh12312/traveling-trivia"
    const val LATEST_API = "https://api.github.com/repos/$REPO/releases/latest"
    const val RELEASE_PAGE = "https://github.com/$REPO/releases/latest"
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

/** Turns GitHub's "latest release" answer into a [Release]. */
object ReleaseJson {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Dto(
        @SerialName("tag_name") val tag: String,
        val body: String? = null,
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

    /** @throws UpdateException when the answer cannot be read or has no app file in it. */
    fun parse(text: String): Release {
        val dto = try {
            json.decodeFromString(Dto.serializer(), text)
        } catch (e: SerializationException) {
            throw UpdateException(UpdateProblem.BAD_ANSWER, e)
        } catch (e: IllegalArgumentException) {
            throw UpdateException(UpdateProblem.BAD_ANSWER, e)
        }
        if (AppVersion.parse(dto.tag) == null) throw UpdateException(UpdateProblem.BAD_ANSWER)
        val apk = dto.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) && it.size > 0 }
            ?: throw UpdateException(UpdateProblem.NO_APK)
        return Release(
            version = dto.tag.trim().removePrefix("v").removePrefix("V"),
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
