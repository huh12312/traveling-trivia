package io.github.huh12312.travelingtrivia.voice

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.runtime.Composable
import io.github.huh12312.travelingtrivia.data.FullSettings
import io.github.huh12312.travelingtrivia.data.SettingsStore
import io.github.huh12312.travelingtrivia.ui.settings.BetterVoiceCard
import io.github.huh12312.travelingtrivia.update.AppUpdater
import io.github.huh12312.travelingtrivia.update.GitHubClient
import io.github.huh12312.travelingtrivia.update.PackageReader
import io.github.huh12312.travelingtrivia.update.Product
import io.github.huh12312.travelingtrivia.update.SessionInstaller
import io.github.huh12312.travelingtrivia.update.UpdateFiles
import kotlinx.coroutines.CoroutineScope
import java.io.File

/** The [VoiceApp] as this edition gets it: downloaded from GitHub and handed to Android to install. */
class VoicePack(
    private val app: Context,
    scope: CoroutineScope,
    settings: SettingsStore,
    memory: FullSettings,
    voice: () -> HostVoice,
    busy: () -> Boolean,
) : VoiceApp(PACKAGE, scope, settings, voice, installedVersion(app)) {
    /** Downloads and installs it. Unlike the app's own, it only ever looks for a new version when asked to. */
    val updater = AppUpdater(
        scope = scope,
        installedVersion = { find().orEmpty() },
        server = GitHubClient(Product.VOICE_PACK),
        files = UpdateFiles(File(app.cacheDir, "voice-pack")),
        reader = PackageReader(app, PACKAGE),
        installer = SessionInstaller(app, PACKAGE),
        memory = memory.voicePackMemory,
        busy = busy,
        onDone = ::refresh,
    )

    /** True when downloading may cost money, such as over mobile data. */
    fun onMeteredNetwork(): Boolean = app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    @Composable
    override fun Card(inUse: Boolean, onUse: () -> Unit) = BetterVoiceCard(this, inUse, onUse)

    companion object {
        const val PACKAGE = "io.github.huh12312.travelingtrivia.voice"
    }
}
