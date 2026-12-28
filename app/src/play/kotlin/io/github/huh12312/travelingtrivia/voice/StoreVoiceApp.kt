package io.github.huh12312.travelingtrivia.voice

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.data.SettingsStore
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.flushStart
import io.github.huh12312.travelingtrivia.ui.components.openOutside
import io.github.huh12312.travelingtrivia.ui.settings.VoiceAppCard
import kotlinx.coroutines.CoroutineScope

/** The [VoiceApp] as this edition gets it: from its own page on Google Play, which also updates and removes it. */
class StoreVoiceApp(
    app: Context,
    scope: CoroutineScope,
    settings: SettingsStore,
    voice: () -> HostVoice,
    versionOf: (packageName: String) -> String? = installedVersion(app),
) : VoiceApp(PACKAGE, scope, settings, voice, versionOf) {
    /**
     * By its name only: Google Play signs every app with a key of its own, so it does not have this app's. Once the voice app
     * is published, the SHA-256 of its certificate (Play Console > App integrity) can be compared with here, using
     * `PackageManager.hasSigningCertificate` (Android 9 and later).
     */
    override fun isTrusted(): Boolean = true

    @Composable
    override fun Card(inUse: Boolean, onUse: () -> Unit) {
        val context = LocalContext.current
        val installed by version.collectAsStateWithLifecycle()
        VoiceAppCard(installed, inUse, onUse) {
            if (installed == null) {
                TriviaButton(
                    stringResource(R.string.better_voice_store), { openStore(context) }, Modifier.fillMaxWidth(),
                    kind = ButtonKind.TONAL, icon = Icons.AutoMirrored.Rounded.OpenInNew,
                )
            } else {
                TextButton(onClick = { openDetails(context) }, modifier = Modifier.flushStart().heightIn(min = 48.dp)) { Text(stringResource(R.string.better_voice_details)) }
            }
        }
    }

    private fun openStore(context: Context) = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, STORE.toUri()))
    } catch (_: ActivityNotFoundException) {
        openOutside(context, Intent(Intent.ACTION_VIEW, STORE_PAGE.toUri()))
    }

    /** Android's page about it, where it can be removed. */
    private fun openDetails(context: Context) =
        openOutside(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))

    companion object {
        const val PACKAGE = "org.thebrutus.travelingtrivia.voice"
        const val STORE = "market://details?id=$PACKAGE"
        const val STORE_PAGE = "https://play.google.com/store/apps/details?id=$PACKAGE"
    }
}
