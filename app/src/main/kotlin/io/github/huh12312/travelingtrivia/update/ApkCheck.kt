package io.github.huh12312.travelingtrivia.update

import java.io.File

/** What matters about an app package, whether installed or still a file. */
data class ApkFacts(
    val packageName: String,
    val versionCode: Long,
    /** SHA-256 of each signing certificate. */
    val signers: Set<String>,
)

/** Reads [ApkFacts] from the installed app and from a file. */
interface ApkReader {
    /** What an update has to go with. For an app that is not installed yet: its name, this app's signers and version 0. */
    fun installed(): ApkFacts

    /** Null when [file] is not a readable app package. */
    fun read(file: File): ApkFacts?
}

object ApkCheck {
    /** What stops [candidate] from replacing [installed], or null when nothing does. */
    fun problem(installed: ApkFacts, candidate: ApkFacts?): UpdateProblem? = when {
        candidate == null || candidate.signers.isEmpty() -> UpdateProblem.INSTALL_INVALID
        candidate.packageName != installed.packageName -> UpdateProblem.NOT_OUR_APP
        // Before the version: a development build's number says nothing about a release's.
        candidate.signers != installed.signers -> UpdateProblem.OTHER_SIGNER
        candidate.versionCode <= installed.versionCode -> UpdateProblem.NOT_NEWER
        else -> null
    }
}
