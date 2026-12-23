package io.github.huh12312.travelingtrivia.update

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import io.github.huh12312.travelingtrivia.appContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** [ApkInstaller] for [packageName] on top of `PackageInstaller` sessions. Outcomes come back through [InstallResultReceiver]. */
class SessionInstaller(private val context: Context, private val packageName: String = context.packageName) : ApkInstaller {
    private val installer get() = context.packageManager.packageInstaller

    override suspend fun stage(apk: File): Int = withContext(Dispatchers.IO) {
        try {
            // A session left over from a run that was cut short still takes up the space of a whole app.
            installer.mySessions.forEach { if (it.appPackageName == packageName) abandon(it.sessionId) }
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(packageName)
                setSize(apk.length())
                setInstallReason(PackageManager.INSTALL_REASON_USER)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
                }
            }
            val id = installer.createSession(params)
            try {
                installer.openSession(id).use { session ->
                    session.openWrite("app.apk", 0, apk.length()).use { out ->
                        apk.inputStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n)
                            }
                        }
                        session.fsync(out)
                    }
                }
            } catch (e: Exception) {
                abandon(id)
                throw e
            }
            id
        } catch (e: IOException) {
            throw UpdateException(UpdateProblem.STORAGE, e)
        } catch (e: SecurityException) {
            throw UpdateException(UpdateProblem.INSTALL_BLOCKED, e)
        }
    }

    override fun commit(sessionId: Int) {
        // Android fills in the outcome, so the intent has to be mutable (Android 15 insists); it names its receiver.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val result = PendingIntent.getBroadcast(
            context,
            sessionId,
            Intent(context, InstallResultReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or mutable,
        )
        try {
            installer.openSession(sessionId).use { it.commit(result.intentSender) }
        } catch (e: IOException) {
            throw UpdateException(UpdateProblem.INSTALL_FAILED, e)
        } catch (e: SecurityException) {
            throw UpdateException(UpdateProblem.INSTALL_BLOCKED, e)
        }
    }

    override fun abandon(sessionId: Int) {
        // Already finished or gone is fine.
        runCatching { installer.abandonSession(sessionId) }
    }
}

/** Hears from Android how an install is going. Not exported: only the system holds the intent that reaches it. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val updater = context.appContainer.run { listOf(updater, voicePack.updater) }.firstOrNull { it.isInstalling(sessionId) } ?: return
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> updater.onInstalled(sessionId)
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                updater.onConfirmationNeeded(sessionId) {
                    confirm != null && runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                }
            }
            else -> updater.onInstallFailed(sessionId, installProblem(status, intent.hasExtra(EXTRA_DEVELOPER_CHECK)))
        }
    }

    private companion object {
        /** `PackageInstaller.EXTRA_DEVELOPER_VERIFICATION_FAILURE_REASON`, from Android 16's second release. */
        const val EXTRA_DEVELOPER_CHECK = "android.content.pm.extra.DEVELOPER_VERIFICATION_FAILURE_REASON"
    }
}

/** Null when there is no such app, or it is hidden from this one. */
fun PackageManager.installed(packageName: String): PackageInfo? = try {
    getPackageInfo(packageName, 0)
} catch (_: PackageManager.NameNotFoundException) {
    null
}

/** What a `PackageInstaller.STATUS_FAILURE…` code means to the player. */
internal fun installProblem(status: Int, developerCheckFailed: Boolean = false): UpdateProblem = when {
    developerCheckFailed -> UpdateProblem.INSTALL_UNVERIFIED
    status == PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateProblem.INSTALL_CANCELLED
    status == PackageInstaller.STATUS_FAILURE_BLOCKED -> UpdateProblem.INSTALL_BLOCKED
    status == PackageInstaller.STATUS_FAILURE_CONFLICT -> UpdateProblem.INSTALL_CONFLICT
    status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> UpdateProblem.INSTALL_INCOMPATIBLE
    status == PackageInstaller.STATUS_FAILURE_INVALID -> UpdateProblem.INSTALL_INVALID
    status == PackageInstaller.STATUS_FAILURE_STORAGE -> UpdateProblem.STORAGE
    else -> UpdateProblem.INSTALL_FAILED
}

/** [ApkReader] for [packageName] on top of `PackageManager`. */
class PackageReader(private val context: Context, private val packageName: String = context.packageName) : ApkReader {
    private val packages get() = context.packageManager

    /** Whatever goes on this device has to be signed like this app, no matter what is installed under [packageName] now. */
    override fun installed(): ApkFacts {
        val own = facts { packages.getPackageInfo(context.packageName, it) }!!
        if (packageName == context.packageName) return own
        return ApkFacts(packageName, packages.installed(packageName)?.let(PackageInfoCompat::getLongVersionCode) ?: 0, own.signers)
    }

    override fun read(file: File): ApkFacts? = facts { packages.getPackageArchiveInfo(file.path, it) }

    /**
     * Android 9 and later describe signers in `signingInfo`, but some of those versions leave it empty for a file,
     * so the older field is the fallback. The known trick against that field (Android 4.4 and older) does not
     * apply here, and Android checks the signature itself when installing.
     */
    @Suppress("DEPRECATION")
    @SuppressLint("PackageManagerGetSignatures")
    private fun facts(load: (flags: Int) -> PackageInfo?): ApkFacts? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = load(PackageManager.GET_SIGNING_CERTIFICATES)
            val signers = info?.signingInfo?.apkContentsSigners
            if (info != null && !signers.isNullOrEmpty()) return facts(info, signers)
        }
        val info = load(PackageManager.GET_SIGNATURES) ?: return null
        return facts(info, info.signatures.orEmpty())
    }

    private fun facts(info: PackageInfo, signers: Array<out Signature>) = ApkFacts(
        packageName = info.packageName,
        versionCode = PackageInfoCompat.getLongVersionCode(info),
        signers = signers.map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }.toSet(),
    )
}
