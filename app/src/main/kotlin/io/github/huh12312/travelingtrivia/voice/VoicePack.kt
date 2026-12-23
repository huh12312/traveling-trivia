package io.github.huh12312.travelingtrivia.voice

import android.content.Context
import android.net.ConnectivityManager
import io.github.huh12312.travelingtrivia.data.SettingsStore
import io.github.huh12312.travelingtrivia.update.AppUpdater
import io.github.huh12312.travelingtrivia.update.GitHubClient
import io.github.huh12312.travelingtrivia.update.PackageReader
import io.github.huh12312.travelingtrivia.update.Product
import io.github.huh12312.travelingtrivia.update.SessionInstaller
import io.github.huh12312.travelingtrivia.update.UpdateFiles
import io.github.huh12312.travelingtrivia.update.installed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * The better voice: Traveling Trivia Voice, an app of its own with Kokoro in it. It is kept apart from this one because part of it
 * is under the GPL. The two only meet through Android: this app downloads it, hands it to Android to install, and then
 * speaks with it as with any other text-to-speech engine. See docs/VOICE.md. Main-thread only.
 */
class VoicePack(private val app: Context, private val scope: CoroutineScope, private val settings: SettingsStore, private val voice: HostVoice, busy: () -> Boolean) {
    private val _version = MutableStateFlow(find())

    /** The installed version; null when it is not installed. */
    val version: StateFlow<String?> = _version.asStateFlow()

    /** Downloads and installs it. Unlike the app's own, it only ever looks for a new version when asked to. */
    val updater = AppUpdater(
        scope = scope,
        installedVersion = { find().orEmpty() },
        server = GitHubClient(Product.VOICE_PACK),
        files = UpdateFiles(File(app.cacheDir, "voice-pack")),
        reader = PackageReader(app, PACKAGE),
        installer = SessionInstaller(app, PACKAGE),
        memory = settings.voicePackMemory,
        busy = busy,
        onDone = ::refresh,
    )

    /** Looks whether it has come or gone, and with it its voices. */
    fun refresh() {
        val found = find()
        if (found != version.value) voice.enginesChanged()
        _version.value = found
        scope.launch {
            if (version.value == null && VoiceRef.parse(settings.current().voice)?.engineId == ENGINE_ID) settings.setVoice("")
            voice.refresh()
        }
    }

    /** True when downloading may cost money, such as over mobile data. */
    fun onMeteredNetwork(): Boolean = app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    private fun find(): String? = app.packageManager.installed(PACKAGE)?.versionName

    companion object {
        const val PACKAGE = "io.github.huh12312.travelingtrivia.voice"
        const val ENGINE_ID = "kokoro"

        /** The voice to suggest once it is installed: Kokoro's best. */
        const val FIRST_VOICE = "$ENGINE_ID/af_heart"

        private val KokoroName = Regex("[ab][fm]_([a-z]+)")

        /** "af_heart" is Heart. Null for a voice that is not Kokoro's. */
        fun nameOf(voiceId: String): String? = KokoroName.matchEntire(voiceId)?.groupValues?.get(1)?.replaceFirstChar(Char::uppercaseChar)
    }
}
