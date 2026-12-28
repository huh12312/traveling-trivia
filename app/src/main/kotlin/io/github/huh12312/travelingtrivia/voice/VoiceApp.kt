package io.github.huh12312.travelingtrivia.voice

import android.content.Context
import androidx.compose.runtime.Composable
import io.github.huh12312.travelingtrivia.data.SettingsStore
import io.github.huh12312.travelingtrivia.installed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The better voice: Traveling Trivia Voice, an app of its own with Kokoro in it. It is kept apart from this one because part of it
 * is under the GPL. The two only meet through Android: once it is installed, this app speaks with it as with any other
 * text-to-speech engine. Under which package name it goes and how the player gets it is up to the [edition][io.github.huh12312.travelingtrivia.Edition].
 * See docs/VOICE.md. Main-thread only.
 *
 * @param versionOf the version of an installed app, or null; replaced in tests
 */
abstract class VoiceApp(
    protected val packageName: String,
    private val scope: CoroutineScope,
    private val settings: SettingsStore,
    private val voice: () -> HostVoice,
    private val versionOf: (packageName: String) -> String?,
) {
    private val _version by lazy { MutableStateFlow(find()) }

    /** The installed version; null when it is not installed. */
    val version: StateFlow<String?> get() = _version.asStateFlow()

    fun engine(context: Context): VoiceEngine = AndroidVoiceEngine(context, ENGINE_ID, packageName, { find() != null }, ::nameOf)

    /** Looks whether it has come or gone, and with it its voices. */
    fun refresh() {
        val found = find()
        if (found != version.value) voice().enginesChanged()
        _version.value = found
        scope.launch {
            if (found == null) forgetVoice(settings)
            voice().refresh()
        }
    }

    protected fun find(): String? = versionOf(packageName)?.takeIf { isTrusted() }

    /** Whether the app under [packageName] is ours, as far as this edition can tell. One that is not counts as not installed. */
    protected open fun isTrusted(): Boolean = true

    /** Its place in Settings: how to get it, or what to do with it. Its voices are in the picker, with the others. */
    @Composable
    abstract fun Card(inUse: Boolean, onUse: () -> Unit)

    companion object {
        const val ENGINE_ID = "kokoro"

        /** The voice to suggest once it is installed: Kokoro's best. */
        const val FIRST_VOICE = "$ENGINE_ID/af_heart"

        private val KokoroName = Regex("[ab][fm]_([a-z]+)")

        /** "af_heart" is Heart. Null for a voice that is not Kokoro's. */
        fun nameOf(voiceId: String): String? = KokoroName.matchEntire(voiceId)?.groupValues?.get(1)?.replaceFirstChar(Char::uppercaseChar)

        fun installedVersion(context: Context): (String) -> String? = { context.packageManager.installed(it)?.versionName }

        /** Back to Automatic if one of its voices was chosen. */
        internal suspend fun forgetVoice(settings: SettingsStore) {
            if (VoiceRef.parse(settings.current().voice)?.engineId == ENGINE_ID) settings.setVoice("")
        }
    }
}
