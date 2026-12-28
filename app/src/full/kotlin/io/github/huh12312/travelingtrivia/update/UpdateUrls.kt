package io.github.huh12312.travelingtrivia.update

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Which addresses the updater may talk to. Everything is HTTPS on the standard port. */
object UpdateUrls {
    private const val API = "api.github.com"
    private const val SITE = "github.com"

    /** GitHub's own storage, where release downloads redirect to. */
    private const val STORAGE_SUFFIX = ".githubusercontent.com"

    fun api(url: HttpUrl): Boolean = secure(url) && url.host == API

    /** The address a download starts from. */
    fun download(url: HttpUrl): Boolean = secure(url) && url.host == SITE

    /** Where a download may be sent on to. */
    fun downloadRedirect(url: HttpUrl): Boolean = secure(url) && (url.host == SITE || url.host.endsWith(STORAGE_SUFFIX))

    /** A page that is safe to open in the browser as "the release page". */
    fun isReleasePage(url: String): Boolean = url.toHttpUrlOrNull()?.let { secure(it) && it.host == SITE } == true

    private fun secure(url: HttpUrl) = url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty()
}
