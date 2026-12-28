package io.github.huh12312.travelingtrivia.update

import android.content.pm.PackageInstaller
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppVersionTest {
    private fun v(text: String) = AppVersion.parse(text)!!

    @Test
    fun `versions sort by number, with suffixes below the plain version`() {
        val sorted = listOf("0.0.57-dev", "0.1.0", "0.9.1", "0.10.0-beta", "0.10.0-rc1", "0.10.0-rc2", "0.10.0-rc10", "0.10.0", "0.10.1", "1", "1.0.1")
        assertEquals(sorted, sorted.reversed().sortedBy(::v))
    }

    @Test
    fun `spelling differences do not matter`() {
        assertEquals(v("0.3.0"), v("v0.3.0"))
        assertEquals(v("1.0"), v("1.0.0"))
        assertEquals(v("1.0").hashCode(), v("1.0.0").hashCode())
        assertEquals(v("1.0.0+build5"), v("1.0.0"))
    }

    @Test
    fun `text that is not a version is refused`() {
        listOf("", "v", "latest", "1..2", "1.2.x", "nightly-3", "99999999999999999999").forEach { assertNull(AppVersion.parse(it), it) }
    }

    @Test
    fun `newer means strictly newer`() {
        assertTrue(AppVersion.isNewer("v0.10.0", "0.9.1"))
        assertTrue(AppVersion.isNewer("0.3.0", "0.3.0-dev"))
        assertFalse(AppVersion.isNewer("0.3.0", "0.3.0"))
        assertFalse(AppVersion.isNewer("0.2.9", "0.3.0"))
        assertFalse(AppVersion.isNewer("rubbish", "0.3.0"))
    }
}

class ReleaseJsonTest {
    private fun problem(text: String) = assertFailsWith<UpdateException> { ReleaseJson.parse(text) }.problem

    @Test
    fun `reads what GitHub sends`() {
        val r = ReleaseJson.parse(releaseJson(body = "\"## New\\n* Faster [timer](https://x.example/1) by @someone in https://github.com/a/b/pull/1\\n\\n**Full Changelog**: https://github.com/a\""))
        assertEquals("0.4.0", r.version)
        assertEquals("New\n• Faster timer", r.notes)
        assertEquals("https://github.com/huh12312/traveling-trivia/releases/tag/v0.4.0", r.pageUrl)
        assertEquals("https://github.com/huh12312/traveling-trivia/releases/download/v0.4.0/TravelingTrivia-0.4.0.apk", r.apkUrl)
        assertEquals(APK.size.toLong(), r.apkSize)
        assertEquals(APK_SHA, r.sha256)
    }

    @Test
    fun `empty notes, a missing digest and a strange page address are fine`() {
        val r = ReleaseJson.parse(releaseJson(body = "null", digest = null, page = "http://evil.example/"))
        assertEquals("", r.notes)
        assertNull(r.sha256)
        assertEquals(UpdateSource.RELEASE_PAGE, r.pageUrl)
    }

    @Test
    fun `only a whole sha256 digest counts`() {
        assertEquals(APK_SHA, ReleaseJson.sha256("sha256:" + APK_SHA.uppercase()))
        listOf(null, "", "sha512:$APK_SHA", "sha256:abc").forEach { assertNull(ReleaseJson.sha256(it)) }
    }

    @Test
    fun `bad answers are told apart`() {
        assertEquals(UpdateProblem.BAD_ANSWER, problem("<html>"))
        assertEquals(UpdateProblem.BAD_ANSWER, problem("[]"))
        assertEquals(UpdateProblem.BAD_ANSWER, problem("""{"message":"hi"}"""))
        assertEquals(UpdateProblem.BAD_ANSWER, problem(releaseJson(tag = "nightly")))
        assertEquals(UpdateProblem.NO_APK, problem(releaseJson(file = "source.zip")))
        assertEquals(UpdateProblem.NO_APK, problem("""{"tag_name":"v1.0.0"}"""))
    }

    @Test
    fun `long notes are cut short`() {
        val notes = ReleaseNotes.plain((1..50).joinToString("\n") { "- change number $it" })
        assertEquals(14, notes.lines().size)
        assertTrue(notes.endsWith("…"))
        assertTrue(ReleaseNotes.plain("x".repeat(5_000)).length <= 901)
    }
}

class UpdateUrlsTest {
    @Test
    fun `downloads start at github over https`() {
        assertTrue(UpdateUrls.download("https://github.com/a/b.apk".toHttpUrl()))
        listOf(
            "http://github.com/a.apk", "https://github.com:8443/a.apk", "https://github.com.evil.example/a.apk",
            "https://evilgithub.com/a.apk", "https://github.com@evil.example/a.apk", "https://user:pw@github.com/a.apk",
            "https://objects.githubusercontent.com/a.apk",
        ).forEach { assertFalse(UpdateUrls.download(it.toHttpUrl()), it) }
    }

    @Test
    fun `redirects stay with github`() {
        assertTrue(UpdateUrls.downloadRedirect("https://release-assets.githubusercontent.com/x".toHttpUrl()))
        assertTrue(UpdateUrls.downloadRedirect("https://github.com/x".toHttpUrl()))
        listOf(
            "http://objects.githubusercontent.com/x", "https://evilgithubusercontent.com/x",
            "https://githubusercontent.com.evil.example/x", "https://example.com/x",
        ).forEach { assertFalse(UpdateUrls.downloadRedirect(it.toHttpUrl()), it) }
    }
}

class CheckGateTest {
    @Test
    fun `once a day`() {
        val day = CheckGate.INTERVAL_MS
        assertTrue(CheckGate.due(lastCheck = 0, now = 1_800_000_000_000))
        assertFalse(CheckGate.due(lastCheck = 1_000, now = 1_000 + day - 1))
        assertTrue(CheckGate.due(lastCheck = 1_000, now = 1_000 + day))
        assertTrue(CheckGate.due(lastCheck = 5_000, now = 1_000), "the clock was set back")
    }
}

class ApkCheckTest {
    private val mine = ApkFacts("app", 10, setOf("key"))

    @Test
    fun `only our own newer app may replace this one`() {
        assertNull(ApkCheck.problem(mine, mine.copy(versionCode = 11)))
        assertEquals(UpdateProblem.INSTALL_INVALID, ApkCheck.problem(mine, null))
        assertEquals(UpdateProblem.INSTALL_INVALID, ApkCheck.problem(mine, mine.copy(versionCode = 11, signers = emptySet())))
        assertEquals(UpdateProblem.NOT_OUR_APP, ApkCheck.problem(mine, mine.copy(packageName = "other", versionCode = 11)))
        assertEquals(UpdateProblem.NOT_NEWER, ApkCheck.problem(mine, mine))
        assertEquals(UpdateProblem.OTHER_SIGNER, ApkCheck.problem(mine, mine.copy(versionCode = 11, signers = setOf("debug"))))
        assertEquals(UpdateProblem.OTHER_SIGNER, ApkCheck.problem(mine, mine.copy(versionCode = 11, signers = setOf("key", "extra"))))
    }

    @Test
    fun `installer results map to messages`() {
        assertEquals(UpdateProblem.INSTALL_CANCELLED, installProblem(PackageInstaller.STATUS_FAILURE_ABORTED))
        assertEquals(UpdateProblem.INSTALL_BLOCKED, installProblem(PackageInstaller.STATUS_FAILURE_BLOCKED))
        assertEquals(UpdateProblem.INSTALL_CONFLICT, installProblem(PackageInstaller.STATUS_FAILURE_CONFLICT))
        assertEquals(UpdateProblem.INSTALL_INCOMPATIBLE, installProblem(PackageInstaller.STATUS_FAILURE_INCOMPATIBLE))
        assertEquals(UpdateProblem.INSTALL_INVALID, installProblem(PackageInstaller.STATUS_FAILURE_INVALID))
        assertEquals(UpdateProblem.STORAGE, installProblem(PackageInstaller.STATUS_FAILURE_STORAGE))
        assertEquals(UpdateProblem.INSTALL_FAILED, installProblem(PackageInstaller.STATUS_FAILURE))
        assertEquals(UpdateProblem.INSTALL_UNVERIFIED, installProblem(PackageInstaller.STATUS_FAILURE_ABORTED, developerCheckFailed = true))
    }
}

class UpdateFilesTest {
    @get:Rule
    val tmp = TemporaryFolder()
    private val dir get() = File(tmp.root, "updates")
    private val files by lazy { UpdateFiles(dir) }

    private fun names() = dir.list().orEmpty().toList()

    @Test
    fun `a good download is kept and an older one cleared`() = runBlocking {
        files.fetch(release("0.3.9")) { it.writeBytes(APK) }
        files.fetch(release()) { it.writeBytes(APK) }
        assertEquals(listOf("update-0.4.0.apk"), names())
        assertTrue(files.has(release()) && files.verify(release()))
        files.prune(keep = null)
        assertEquals(emptyList(), names())
    }

    @Test
    fun `short, altered and interrupted downloads leave nothing behind`() = runBlocking {
        suspend fun problem(bytes: ByteArray) = assertFailsWith<UpdateException> { files.fetch(release()) { it.writeBytes(bytes) } }.problem
        assertEquals(UpdateProblem.DAMAGED, problem(APK.copyOf(10)))
        assertEquals(UpdateProblem.DAMAGED, problem(APK.copyOf().also { it[5] = 1 }))
        assertFailsWith<UpdateException> {
            files.fetch(release()) { it.writeBytes(APK); throw UpdateException(UpdateProblem.CONNECTION_LOST) }
        }
        assertEquals(emptyList(), names())
    }

    @Test
    fun `without a digest the size decides`() = runBlocking {
        files.fetch(release().copy(sha256 = null)) { it.writeBytes(ByteArray(APK.size)) }
        assertTrue(files.verify(release().copy(sha256 = null)))
        assertFalse(files.verify(release()))
    }
}
