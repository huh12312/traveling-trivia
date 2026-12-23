package io.github.huh12312.travelingtrivia.update

import java.io.IOException

/** Everything that can stop an update. Each has one short message in strings.xml. */
enum class UpdateProblem {
    // Reaching GitHub
    OFFLINE,
    TIMEOUT,
    CONNECTION_LOST,
    RATE_LIMITED,
    SERVER,

    // What GitHub answered
    NO_RELEASES,
    BAD_ANSWER,
    NO_APK,

    // The download
    UNTRUSTED_ADDRESS,
    DAMAGED,
    STORAGE,

    // The downloaded app
    NOT_OUR_APP,
    NOT_NEWER,
    OTHER_SIGNER,

    // Android's installer
    INSTALL_CANCELLED,
    INSTALL_BLOCKED,
    INSTALL_CONFLICT,
    INSTALL_INCOMPATIBLE,
    INSTALL_INVALID,
    INSTALL_UNVERIFIED,
    INSTALL_FAILED,
}

class UpdateException(val problem: UpdateProblem, cause: Throwable? = null) : IOException(problem.name, cause)
