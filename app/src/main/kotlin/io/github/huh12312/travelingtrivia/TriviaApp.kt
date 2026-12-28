package io.github.huh12312.travelingtrivia

import android.app.Application
import android.content.Context
import android.os.SystemClock
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.pack.PackJson
import io.github.huh12312.travelingtrivia.data.ApiKeyStore
import io.github.huh12312.travelingtrivia.data.OkHttpThemes
import io.github.huh12312.travelingtrivia.data.PackRepository
import io.github.huh12312.travelingtrivia.data.QuestionProgress
import io.github.huh12312.travelingtrivia.data.SettingsStore
import io.github.huh12312.travelingtrivia.data.ThemeFetcher
import io.github.huh12312.travelingtrivia.game.GameHolder
import io.github.huh12312.travelingtrivia.game.GameUi
import io.github.huh12312.travelingtrivia.game.GenerationHolder
import io.github.huh12312.travelingtrivia.game.GenerationUi
import io.github.huh12312.travelingtrivia.game.ImportHolder
import io.github.huh12312.travelingtrivia.game.ThemeExchange
import io.github.huh12312.travelingtrivia.llm.LlmClient
import io.github.huh12312.travelingtrivia.llm.QuestionGenerators
import io.github.huh12312.travelingtrivia.net.LanDiscovery
import io.github.huh12312.travelingtrivia.net.nearby.BluetoothPlay
import io.github.huh12312.travelingtrivia.net.nearby.GmsNearbyRadio
import io.github.huh12312.travelingtrivia.net.nearby.NearbyAccess
import io.github.huh12312.travelingtrivia.tv.GmsCast
import io.github.huh12312.travelingtrivia.tv.TvShow
import io.github.huh12312.travelingtrivia.ui.game.SoundEffects
import io.github.huh12312.travelingtrivia.update.AppUpdater
import io.github.huh12312.travelingtrivia.update.GitHubClient
import io.github.huh12312.travelingtrivia.update.PackageReader
import io.github.huh12312.travelingtrivia.update.SessionInstaller
import io.github.huh12312.travelingtrivia.update.UpdateFiles
import io.github.huh12312.travelingtrivia.voice.HostVoice
import io.github.huh12312.travelingtrivia.voice.VoicePack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors

class TriviaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

val Context.appContainer: AppContainer get() = (applicationContext as TriviaApp).container

data class HostServerDraft(val enabled: Boolean = false, val address: String = "")

/** Everything that outlives a screen: storage, the active game, a running AI generation. */
class AppContainer(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val packs = PackRepository(
        bundledSource = ::readBundledPacks,
        userDir = File(app.filesDir, "packs"),
        additionsDir = File(app.filesDir, "pack-additions"),
    )
    val progress = QuestionProgress(File(app.filesDir, "progress.json"), Executors.newSingleThreadExecutor())
    val settings = SettingsStore(app, scope)

    /** Lazy: touching the Android Keystore is not free, and most launches never need it. */
    val apiKeys: ApiKeyStore by lazy { ApiKeyStore.create(app) }

    val sounds = SoundEffects(app)
    val discovery = LanDiscovery(app)
    private val nearbyAccess = NearbyAccess(app, scope)
    val bluetooth = BluetoothPlay(
        radio = GmsNearbyRadio(app),
        readiness = nearbyAccess.readiness,
        refresh = nearbyAccess::refresh,
        enabled = settings.settings.map { it?.bluetoothHosting == true },
        setEnabled = { on -> scope.launch { settings.setBluetoothHosting(on) } },
        scope = scope,
    )
    val themeExchange = ThemeExchange(scope, packs, sharing = settings.settings.mapNotNull { it?.shareThemes })
    /** Reading hosted games aloud. */
    val voice = HostVoice(app, scope, settings)
    val game = GameHolder(scope, packs, settings, progress, discovery, SystemClock::elapsedRealtime, bluetooth, themeExchange, voice.narrator)

    /** The TVs showing the game this device hosts. `tv.audio` plays a clip on them. */
    val tv = TvShow(GmsCast(app), game.hosting, scope).also { voice.tv.attach(it.audio) }

    val llmClient: LlmClient by lazy { QuestionGenerators.client() }
    private val generator by lazy { QuestionGenerators.create() }
    val generation = GenerationHolder(scope, { generator }, settings, { apiKeys }, packs)

    /** Themes from a link, a file or pasted text. */
    val imports = ImportHolder(scope, packs, ThemeFetcher(OkHttpThemes()))

    val installedVersion: String = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
    val updater = AppUpdater(
        scope = scope,
        installedVersion = { installedVersion },
        server = GitHubClient(),
        files = UpdateFiles(File(app.cacheDir, "updates")),
        reader = PackageReader(app),
        installer = SessionInstaller(app),
        memory = settings,
        busy = { game.ui.value !is GameUi.Idle || generation.ui.value is GenerationUi.Running },
    )

    /** The better voice, an app of its own. */
    val voicePack = VoicePack(app, scope, settings, voice, busy = { game.ui.value !is GameUi.Idle || generation.ui.value is GenerationUi.Running })

    /** The game being set up on the theme-picker and setup screens; shared so both edit the same draft. */
    val setupDraft = MutableStateFlow(GameConfig(packIds = emptyList()))

    /** Host setup only: whether to create the room on an external room server, and where that is. */
    val hostServerDraft = MutableStateFlow(HostServerDraft())

    init {
        scope.launch { packs.reload() }
        scope.launch { voice.narrator.speaking.collect { sounds.underVoice = it } }
        scope.launch {
            // collectLatest: starting another game right away cancels the release instead of racing it.
            game.ui.map { it is GameUi.Idle }.distinctUntilChanged().collectLatest { idle ->
                if (idle) {
                    delay(SOUND_TAIL_MS)
                    sounds.release()
                    voice.rest()
                } else {
                    sounds.load()
                }
            }
        }
    }

    /**
     * Starts a fresh setup from the options used last time (hosting for the first time: the last solo ones). Themes that are no longer installed are
     * dropped; multiplayer is always timed.
     */
    fun beginSetup(multiplayer: Boolean) {
        val stored = settings.settings.value
        val last = stored?.lastHostSetup.takeIf { multiplayer } ?: stored?.lastSetup ?: GameConfig(packIds = emptyList())
        val installed = packs.packs.value?.map { it.id }?.toSet()
        // Hosting on this device is always the default; only the address is remembered.
        hostServerDraft.value = HostServerDraft(enabled = false, address = settings.settings.value?.lastServerAddress.orEmpty())
        setupDraft.value = last.copy(
            packIds = if (installed == null) last.packIds else last.packIds.filter { it in installed },
            questionCount = last.questionCount.coerceIn(GameConfig.MIN_QUESTIONS, GameConfig.MAX_QUESTIONS),
            secondsPerQuestion = if (multiplayer && last.secondsPerQuestion <= 0) GameConfig.DEFAULT_SECONDS else last.secondsPerQuestion,
        )
    }

    /** Every `packs/<id>.json` in the APK's assets. A file that fails to parse is skipped, not fatal. */
    private fun readBundledPacks(): List<Pack> {
        val names = app.assets.list(BUNDLED_DIR).orEmpty().filter { it.endsWith(".json") }.sorted()
        return names.mapNotNull { name ->
            runCatching {
                app.assets.open("$BUNDLED_DIR/$name").bufferedReader().use { PackJson.decode(it.readText()) }
            }.getOrNull()
        }
    }

    private companion object {
        const val BUNDLED_DIR = "packs"
        const val SOUND_TAIL_MS = 2_000L
    }
}
