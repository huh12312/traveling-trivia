package io.github.huh12312.travelingtrivia.core.net

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondRedirect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the pages for browsers ([TvPage], [PlayPage]) have in common: static files from this module's resources, and their headers. */
internal object PageFiles {
    val FONT = ContentType("font", "ttf")

    /** Fonts do not change; the rest has to match the version of the server. */
    fun caching(type: ContentType): String = if (type == FONT) "public, max-age=604800" else "no-cache"

    /** @param resource absolute path; never made from anything in the request */
    suspend fun ApplicationCall.page(resource: String, type: ContentType, policy: String, caching: String = caching(type)) {
        val bytes = withContext(Dispatchers.IO) { PageFiles::class.java.getResourceAsStream(resource)?.use { it.readBytes() } }
            ?: return respond(HttpStatusCode.NotFound)
        response.header("X-Content-Type-Options", "nosniff")
        response.header("Referrer-Policy", "no-referrer")
        response.header("Content-Security-Policy", policy)
        response.header(HttpHeaders.CacheControl, caching)
        respondBytes(bytes, if (type.contentType == "text") type.withParameter("charset", "utf-8") else type)
    }

    /** From `/path/` to `/path`. The links in a page are relative to the latter, so that it also works below another path behind a proxy. */
    suspend fun ApplicationCall.withoutSlash(path: String) {
        val query = request.local.uri.substringAfter('?', "")
        response.header("Referrer-Policy", "no-referrer")
        response.header(HttpHeaders.CacheControl, "no-store")
        respondRedirect("..$path" + if (query.isEmpty()) "" else "?$query")
    }
}
