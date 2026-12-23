package io.github.huh12312.travelingtrivia.update

import java.io.File
import java.security.MessageDigest

/** The downloaded app files, in a folder of their own under the app's cache. */
class UpdateFiles(private val dir: File) {
    fun complete(release: Release) = File(dir, name(release) + ".apk")

    private fun partial(release: Release) = File(dir, name(release) + ".part")

    /** Whether a finished download is waiting. Only the size is looked at; [verify] before using it. */
    fun has(release: Release): Boolean = complete(release).let { it.isFile && it.length() == release.apkSize }

    /** Runs [download] into a temporary file, and keeps it only if it is exactly what GitHub described. */
    suspend fun fetch(release: Release, download: suspend (File) -> Unit): File {
        prune(keep = null)
        if (!dir.isDirectory && !dir.mkdirs()) throw UpdateException(UpdateProblem.STORAGE)
        val part = partial(release)
        try {
            download(part)
            if (!matches(part, release)) throw UpdateException(UpdateProblem.DAMAGED)
            val done = complete(release)
            if (!part.renameTo(done)) throw UpdateException(UpdateProblem.STORAGE)
            return done
        } finally {
            part.delete()
        }
    }

    /** Checks a finished download again, since it may have been sitting in the cache for days. */
    fun verify(release: Release): Boolean = matches(complete(release), release)

    /** Deletes every download except a finished one of [keep]. */
    fun prune(keep: Release?) {
        val kept = keep?.let(::complete)?.name
        dir.listFiles()?.forEach { if (it.name != kept) it.delete() }
    }

    private fun matches(file: File, release: Release): Boolean =
        file.isFile && file.length() == release.apkSize && (release.sha256 == null || sha256(file) == release.sha256)

    private fun name(release: Release) = "update-" + release.version.replace(Regex("[^0-9A-Za-z.-]"), "_")

    companion object {
        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }
    }
}
