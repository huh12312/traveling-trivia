package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.net.PageFiles.page
import io.github.huh12312.travelingtrivia.core.net.PageFiles.withoutSlash
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

/**
 * The web page on which people without the app play (docs/WEB.md): static files in this module's resources (`playpage/`, and the
 * fonts and logo of the TV page), which ask nothing of the internet. It is the same for every room and says nothing about any;
 * the page reads the room code from its own address and joins through [Net.PLAY_WS_PATH].
 */
internal object PlayPage {
    private const val PAGE = "/playpage/play.html"

    /** Everything there is, by path below the page. Nothing else can be asked for. */
    private val files = mapOf(
        "play.css" to ("/playpage/play/play.css" to ContentType.Text.CSS),
        "look.js" to ("/playpage/play/look.js" to ContentType.Text.JavaScript),
        "link.js" to ("/playpage/play/link.js" to ContentType.Text.JavaScript),
        "screens.js" to ("/playpage/play/screens.js" to ContentType.Text.JavaScript),
        "main.js" to ("/playpage/play/main.js" to ContentType.Text.JavaScript),
        "logo.jpg" to ("/tvpage/tv/logo.jpg" to ContentType.Image.JPEG),
        "oxanium.ttf" to ("/tvpage/tv/oxanium.ttf" to PageFiles.FONT),
        "atkinson_hyperlegible_next.ttf" to ("/tvpage/tv/atkinson_hyperlegible_next.ttf" to PageFiles.FONT),
    )

    /** Below [Net.PLAY_PATH]. */
    fun Route.serve() {
        // The address has the room code in it.
        get { call.page(PAGE, ContentType.Text.Html, call.policy(), caching = "no-store") }
        get("/") { call.withoutSlash(Net.PLAY_PATH) }
        for ((name, file) in files) get(name) { call.page(file.first, file.second, call.policy()) }
    }

    private fun ApplicationCall.policy(): String = policy(request.headers[HttpHeaders.Host].orEmpty())

    /**
     * [host] is named besides `'self'` because Safari used not to count a WebSocket to the page's own server as that. It
     * has been through [WebGuard], but only something that is plainly a name and a port gets in here.
     */
    internal fun policy(host: String): String {
        val sockets = if (plainHost.matches(host)) " ws://$host wss://$host" else ""
        return "default-src 'none'; script-src 'self'; style-src 'self'; font-src 'self'; img-src 'self'; connect-src 'self'$sockets; " +
            "form-action 'none'; base-uri 'none'; frame-ancestors 'none'; require-trusted-types-for 'script'"
    }

    private val plainHost = Regex("[A-Za-z0-9._-]{1,253}(:[0-9]{1,5})?")
}
