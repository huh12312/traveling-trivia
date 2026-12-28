package io.github.huh12312.travelingtrivia

import android.content.pm.PackageInfo
import android.content.pm.PackageManager

/** Null when there is no such app, or it is hidden from this one. */
fun PackageManager.installed(packageName: String): PackageInfo? = try {
    getPackageInfo(packageName, 0)
} catch (_: PackageManager.NameNotFoundException) {
    null
}
