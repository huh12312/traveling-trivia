package io.github.huh12312.travelingtrivia.update

import java.security.MessageDigest

/** Stands in for an app file: big enough to arrive in several pieces. */
internal val APK = ByteArray(300_000) { (it % 251).toByte() }
internal val APK_SHA = MessageDigest.getInstance("SHA-256").digest(APK).joinToString("") { "%02x".format(it.toInt() and 0xff) }

internal fun release(version: String = "0.4.0") = Release(
    version = version,
    notes = "Faster.",
    pageUrl = "https://github.com/huh12312/traveling-trivia/releases/tag/v$version",
    apkUrl = "https://github.com/huh12312/traveling-trivia/releases/download/v$version/TravelingTrivia-$version.apk",
    apkSize = APK.size.toLong(),
    sha256 = APK_SHA,
)

/** The parts of GitHub's answer the app reads, plus a few it must ignore. */
internal fun releaseJson(
    tag: String = "v0.4.0",
    body: String = "\"Faster.\"",
    page: String = "https://github.com/huh12312/traveling-trivia/releases/tag/v0.4.0",
    file: String = "TravelingTrivia-0.4.0.apk",
    digest: String? = "sha256:$APK_SHA",
): String = """
    {"id": 1, "tag_name": "$tag", "name": "Traveling Trivia 0.4.0", "draft": false, "html_url": "$page", "body": $body,
     "author": {"login": "github-actions[bot]"},
     "assets": [
       {"name": "checksums.txt", "size": 5, "digest": null, "browser_download_url": "https://github.com/x/checksums.txt"},
       {"name": "$file", "size": ${APK.size}, "digest": ${digest?.let { "\"$it\"" }}, "state": "uploaded",
        "browser_download_url": "https://github.com/huh12312/traveling-trivia/releases/download/v0.4.0/$file"}]}
""".trimIndent()
