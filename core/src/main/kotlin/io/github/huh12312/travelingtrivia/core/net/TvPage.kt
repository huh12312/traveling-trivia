package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.net.PageFiles.page
import io.github.huh12312.travelingtrivia.core.net.PageFiles.withoutSlash
import io.ktor.http.ContentType
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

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
        "oxanium.ttf" to PageFiles.FONT,
        "atkinson_hyperlegible_next.ttf" to PageFiles.FONT,
    )

    /** `ws:` and `wss:` because older browsers do not count a WebSocket to the page's own server as `'self'`. */
    private const val POLICY = "default-src 'none'; img-src 'self' data:; script-src 'self'; style-src 'self'; font-src 'self'; media-src blob:; " +
        "connect-src 'self' ws: wss:; form-action 'self'; base-uri 'none'; frame-ancestors 'none'"

    /** Below [Net.TV_PATH]. */
    fun Route.serve() {
        get { call.page(RESOURCES + PAGE, ContentType.Text.Html, POLICY) }
        get("/") { call.withoutSlash(Net.TV_PATH) }
        for ((name, type) in files) get(name) { call.page("${RESOURCES}tv/$name", type, POLICY) }
    }
}
