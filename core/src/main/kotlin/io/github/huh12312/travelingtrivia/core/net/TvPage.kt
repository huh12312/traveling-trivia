package io.github.huh12312.travelingtrivia.core.net

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The web page that shows a game on a TV: a handful of static files in this module's resources (`tvpage/`), which ask
 * nothing of the internet. The page is the same for every room and says nothing about any; the game reaches it through
 * [Net.TV_WS_PATH].
 */
internal object TvPage {
    private const val RESOURCES = "/tvpage/"
    private const val PAGE = "tv.html"

    /** Everything there is, by path below the page. Nothing else can be asked for. */
    private val files = mapOf(
        "tv.css" to ContentType.Text.CSS,
        "render.js" to ContentType.Text.JavaScript,
        "sound.js" to ContentType.Text.JavaScript,
        "socket.js" to ContentType.Text.JavaScript,
        "logo.jpg" to ContentType.Image.JPEG,
        "oxanium.ttf" to ContentType("font", "ttf"),
        "atkinson_hyperlegible_next.ttf" to ContentType("font", "ttf"),
    )

    /** `ws:` and `wss:` because older browsers do not count a WebSocket to the page's own server as `'self'`. */
    private const val POLICY = "default-src 'none'; img-src 'self' data:; script-src 'self'; style-src 'self'; font-src 'self'; media-src blob:; " +
        "connect-src 'self' ws: wss:; form-action 'self'; base-uri 'none'; frame-ancestors 'none'"

    fun Route.serve() {
        get(Net.TV_PATH) { call.file(PAGE, ContentType.Text.Html) }
        // The page's own links are relative to /tv, so that it also works below another path behind a proxy.
        get("${Net.TV_PATH}/") {
            val query = call.request.local.uri.substringAfter('?', "")
            call.respondRedirect("..${Net.TV_PATH}" + if (query.isEmpty()) "" else "?$query")
        }
        for ((name, type) in files) get("${Net.TV_PATH}/$name") { call.file("tv/$name", type) }
    }

    private suspend fun ApplicationCall.file(name: String, type: ContentType) {
        val bytes = withContext(Dispatchers.IO) { TvPage::class.java.getResourceAsStream(RESOURCES + name)?.use { it.readBytes() } }
            ?: return respond(HttpStatusCode.NotFound)
        response.header("X-Content-Type-Options", "nosniff")
        response.header("Referrer-Policy", "no-referrer")
        response.header("Content-Security-Policy", POLICY)
        // Fonts do not change; the rest has to match the version of the server.
        response.header(HttpHeaders.CacheControl, if (type.contentType == "font") "public, max-age=604800" else "no-cache")
        val text = type.contentType == "text"
        respondBytes(bytes, if (text) type.withParameter("charset", "utf-8") else type)
    }
}
