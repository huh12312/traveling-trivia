package io.github.huh12312.travelingtrivia.core.pack

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URI
import java.net.URLEncoder

/**
 * Where a link somebody pasted leads: to one theme file, or to a folder of them in a repository. The links people have are
 * the ones in their browser's address bar, which show a page about a file and not the file, so those are turned into the
 * address of the file itself. Only https is followed.
 */
sealed interface PackLink {
    /** The text of one theme. */
    data class File(val url: String) : PackLink

    /** A folder in a GitHub or GitLab project. [ref] is a branch or tag; null means the project's default. */
    data class Folder(val host: Host, val site: String, val project: String, val ref: String?, val path: String) : PackLink {
        fun into(name: String): Folder = copy(path = if (path.isEmpty()) name else "$path/$name")
    }

    enum class Host { GITHUB, GITLAB }
}

object PackLinks {
    /** One thing in a [PackLink.Folder]: a theme file with the address of its text, or a folder to look into. */
    data class Entry(val name: String, val folder: Boolean, val url: String = "", val bytes: Long? = null)

    private val extensions = listOf(".txt", ".trivia", ".json")
    private val notThemes = setOf("package.json", "package-lock.json", "index.json", "manifest.json", "license.txt", "readme.txt", "robots.txt")
    private val shorthand = Regex("^[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9._-]{1,100}$")

    /** Null for anything that is not an https address or `owner/project` on GitHub. */
    fun parse(input: String): PackLink? {
        val text = input.trim().removeSuffix("/")
        if (shorthand.matches(text)) return PackLink.Folder(PackLink.Host.GITHUB, "github.com", text.removeSuffix(".git"), null, "")
        val uri = runCatching { URI(if ("://" in text) text else "https://$text") }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (uri.scheme?.lowercase() != "https" || '.' !in host) return null
        val parts = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        val url = uri.toString()
        return when {
            host == "github.com" || host == "www.github.com" -> github(parts) ?: PackLink.File(url)
            host == "gist.github.com" && parts.size >= 2 -> PackLink.File("https://gist.githubusercontent.com/${parts[0]}/${parts[1]}/raw")
            host == "gitlab.com" || "-" in parts -> gitlab(host, parts) ?: PackLink.File(url)
            host == "pastebin.com" && parts.size == 1 -> PackLink.File("https://pastebin.com/raw/${parts[0]}")
            host.endsWith("dropbox.com") -> PackLink.File(url.replace(Regex("([?&])dl=0"), "$1dl=1"))
            host == "drive.google.com" && parts.size >= 3 && parts[0] == "file" && parts[1] == "d" ->
                PackLink.File("https://drive.google.com/uc?export=download&id=${parts[2]}")
            else -> PackLink.File(url)
        }
    }

    private fun github(parts: List<String>): PackLink? {
        if (parts.size < 2) return null
        val project = "${parts[0]}/${parts[1].removeSuffix(".git")}"
        val rest = parts.drop(4).joinToString("/")
        return when {
            parts.size == 2 -> PackLink.Folder(PackLink.Host.GITHUB, "github.com", project, null, "")
            parts.size >= 4 && parts[2] == "tree" -> PackLink.Folder(PackLink.Host.GITHUB, "github.com", project, parts[3], rest)
            parts.size >= 5 && (parts[2] == "blob" || parts[2] == "raw") -> PackLink.File("https://raw.githubusercontent.com/$project/${parts[3]}/$rest")
            else -> null
        }
    }

    private fun gitlab(host: String, parts: List<String>): PackLink? {
        val dash = parts.indexOf("-")
        val project = (if (dash < 0) parts else parts.take(dash)).joinToString("/").removeSuffix(".git")
        if (project.count { it == '/' } < 1) return null
        if (dash < 0) return PackLink.Folder(PackLink.Host.GITLAB, host, project, null, "")
        val kind = parts.getOrNull(dash + 1)
        val ref = parts.getOrNull(dash + 2) ?: return null
        val rest = parts.drop(dash + 3).joinToString("/")
        return when (kind) {
            "tree" -> PackLink.Folder(PackLink.Host.GITLAB, host, project, ref, rest)
            "blob", "raw" -> PackLink.File("https://$host/$project/-/raw/$ref/$rest")
            else -> null
        }
    }

    /** The address that answers with what is in [folder], as JSON for [entries]. */
    fun listing(folder: PackLink.Folder): String = when (folder.host) {
        PackLink.Host.GITHUB ->
            "https://api.github.com/repos/${folder.project}/contents/${folder.path}" + (folder.ref?.let { "?ref=${encode(it)}" } ?: "")
        PackLink.Host.GITLAB ->
            "https://${folder.site}/api/v4/projects/${encode(folder.project)}/repository/tree?per_page=100&path=${encode(folder.path)}" +
                (folder.ref?.let { "&ref=${encode(it)}" } ?: "")
    }

    /** Theme files first, by name, then folders. Null if [json] is not such a list. */
    fun entries(folder: PackLink.Folder, json: String): List<Entry>? {
        val list = runCatching { PackJson.json.parseToJsonElement(json) }.getOrNull() as? JsonArray ?: return null
        val found = list.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            fun text(key: String) = (item[key] as? JsonPrimitive)?.content.orEmpty()
            val name = text("name")
            if (name.isEmpty() || name.startsWith(".")) return@mapNotNull null
            when (text("type")) {
                "dir", "tree" -> Entry(name, folder = true)
                "file", "blob" -> {
                    if (extensions.none { name.lowercase().endsWith(it) } || name.lowercase() in notThemes) return@mapNotNull null
                    val url = text("download_url").takeIf { it.startsWith("https://") } ?: fileUrl(folder.into(name))
                    Entry(name, folder = false, url = url, bytes = (item["size"] as? JsonPrimitive)?.longOrNull)
                }
                else -> null
            }
        }
        return found.filter { !it.folder }.sortedBy { it.name.lowercase() } + found.filter { it.folder }.sortedBy { it.name.lowercase() }
    }

    /** The address of the text of the file at [file]'s path. */
    fun fileUrl(file: PackLink.Folder): String = when (file.host) {
        PackLink.Host.GITHUB -> "https://raw.githubusercontent.com/${file.project}/${file.ref ?: "HEAD"}/${file.path}"
        PackLink.Host.GITLAB -> "https://${file.site}/${file.project}/-/raw/${file.ref ?: "HEAD"}/${file.path}"
    }

    /** "github.com/owner/project/themes", to tell a player where a theme came from. */
    fun label(link: PackLink): String = when (link) {
        is PackLink.Folder -> listOf(link.site, link.project, link.path).filter { it.isNotEmpty() }.joinToString("/")
        is PackLink.File -> runCatching { URI(link.url) }.getOrNull()?.let { (it.host.orEmpty() + it.path.orEmpty()).removePrefix("www.") } ?: link.url
    }

    /** "rivers-of-the-world.txt" -> "Rivers of the world", for a file that has not been opened yet or names no theme. */
    fun nameFrom(file: String): String {
        val base = file.substringAfterLast('/').substringBeforeLast('.').replace(Regex("[-_]+"), " ").trim()
        return base.replaceFirstChar(Char::uppercase).ifEmpty { "Theme" }
    }

    private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
}
