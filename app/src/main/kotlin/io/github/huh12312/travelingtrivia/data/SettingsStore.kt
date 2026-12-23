package io.github.huh12312.travelingtrivia.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.llm.LlmProvider
import io.github.huh12312.travelingtrivia.update.Release
import io.github.huh12312.travelingtrivia.update.UpdateMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.UUID
import kotlin.random.Random

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class AppSettings(
    val playerName: String,
    /** Stable id for this install, so a player who drops and rejoins a room keeps their score. */
    val playerId: String,
    /** The options used for the last solo game; Quick play repeats them and the solo setup screen starts from them. */
    val lastSetup: GameConfig,
    /** The options used for the last hosted game, which the host setup screen starts from; null before the first. */
    val lastHostSetup: GameConfig? = null,
    val haptics: Boolean = true,
    val sound: Boolean = true,
    val provider: LlmProvider = LlmProvider.ANTHROPIC,
    /** Model id per provider; a missing entry means the provider's default. */
    val models: Map<LlmProvider, String> = emptyMap(),
    /** The last address typed on the Join screen, to save retyping it. */
    val lastJoinAddress: String = "",
    /** The last external room server used for hosting. */
    val lastServerAddress: String = "",
    /** One-time hints that have already been shown, by [Hint] name. */
    val hintsSeen: Set<String> = emptySet(),
    /** Hosting: also let friends join over Bluetooth. */
    val bluetoothHosting: Boolean = false,
    /** Hosting: let friends keep the themes made on this device. */
    val shareThemes: Boolean = true,
    /** Look for a new version of the app once a day. */
    val automaticUpdateCheck: Boolean = true,
    /** Wall-clock time of the last update check; 0 before the first. */
    val lastUpdateCheck: Long = 0,
    /** The newer version found by the last check, if there was one. */
    val knownUpdate: Release? = null,
    /** Hosting: read the questions aloud on this device. */
    val readAloud: Boolean = false,
    /** The chosen voice, as `VoiceRef` writes it; empty for the best there is. */
    val voice: String = "",
    val voiceSpeed: Float = 1f,
    /** Also read the explanation after the answer. */
    val readExplanations: Boolean = false,
    /** Start the clock of a question only once it has been read. */
    val clockWaitsForVoice: Boolean = true,
    val appearance: Appearance = Appearance.NEON,
) {
    fun modelFor(provider: LlmProvider): String = models[provider].orEmpty()
}

/** Dark neon unless the player says otherwise, whatever the system is set to. */
enum class Appearance { NEON, LIGHT, SYSTEM }

/** Tips shown once each, at the moment they first matter. */
enum class Hint { SPEED_BONUS, STREAK_BONUS, TYPED_ANSWERS, JOINING }

class SettingsStore internal constructor(private val store: DataStore<Preferences>, scope: CoroutineScope) : UpdateMemory {
    constructor(context: Context, scope: CoroutineScope) : this(context.applicationContext.settingsDataStore, scope)

    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val name = stringPreferencesKey("player_name")
        val id = stringPreferencesKey("player_id")
        val setup = stringPreferencesKey("last_setup")
        val hostSetup = stringPreferencesKey("last_host_setup")
        val haptics = booleanPreferencesKey("haptics")
        val sound = booleanPreferencesKey("sound")
        val provider = stringPreferencesKey("ai_provider")
        val joinAddress = stringPreferencesKey("join_address")
        val serverAddress = stringPreferencesKey("server_address")
        val hints = stringSetPreferencesKey("hints_seen")
        val bluetoothHosting = booleanPreferencesKey("bluetooth_hosting")
        val shareThemes = booleanPreferencesKey("share_themes")
        val updateAuto = booleanPreferencesKey("update_auto_check")
        val updateLastCheck = longPreferencesKey("update_last_check")
        val updateKnown = stringPreferencesKey("update_known")
        val voicePackKnown = stringPreferencesKey("voice_pack_known")
        val readAloud = booleanPreferencesKey("voice_on")
        val voice = stringPreferencesKey("voice")
        val voiceSpeed = floatPreferencesKey("voice_speed")
        val readExplanations = booleanPreferencesKey("voice_explanations")
        val clockWaits = booleanPreferencesKey("voice_clock_waits")
        val appearance = stringPreferencesKey("appearance")
        fun model(p: LlmProvider) = stringPreferencesKey("ai_model_${p.name.lowercase()}")
    }

    /** Null until the first read finishes (a few milliseconds after launch). */
    val settings: StateFlow<AppSettings?> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map(::read)
        .stateIn(scope, SharingStarted.Eagerly, null)

    init {
        // Give a first-run install its identity and default name.
        scope.launch {
            store.edit { p ->
                if (p[Keys.id].isNullOrBlank()) p[Keys.id] = UUID.randomUUID().toString()
                if (p[Keys.name].isNullOrBlank()) p[Keys.name] = NameGenerator.random(Random.Default)
            }
        }
    }

    suspend fun current(): AppSettings = settings.first { it != null && it.playerId.isNotBlank() }!!

    private fun read(p: Preferences): AppSettings = AppSettings(
        playerName = p[Keys.name].orEmpty(),
        playerId = p[Keys.id].orEmpty(),
        lastSetup = p[Keys.setup]
            ?.let { runCatching { json.decodeFromString(GameConfig.serializer(), it) }.getOrNull() }
            ?: GameConfig(packIds = emptyList()),
        lastHostSetup = p[Keys.hostSetup]?.let { runCatching { json.decodeFromString(GameConfig.serializer(), it) }.getOrNull() },
        haptics = p[Keys.haptics] ?: true,
        sound = p[Keys.sound] ?: true,
        provider = p[Keys.provider]?.let { runCatching { LlmProvider.valueOf(it) }.getOrNull() } ?: LlmProvider.ANTHROPIC,
        models = LlmProvider.entries.mapNotNull { prov -> p[Keys.model(prov)]?.takeIf { it.isNotBlank() }?.let { prov to it } }.toMap(),
        lastJoinAddress = p[Keys.joinAddress].orEmpty(),
        lastServerAddress = p[Keys.serverAddress].orEmpty(),
        hintsSeen = p[Keys.hints].orEmpty(),
        bluetoothHosting = p[Keys.bluetoothHosting] ?: false,
        shareThemes = p[Keys.shareThemes] ?: true,
        automaticUpdateCheck = p[Keys.updateAuto] ?: true,
        lastUpdateCheck = p[Keys.updateLastCheck] ?: 0,
        knownUpdate = p[Keys.updateKnown]?.let { runCatching { json.decodeFromString(Release.serializer(), it) }.getOrNull() },
        readAloud = p[Keys.readAloud] ?: false,
        voice = p[Keys.voice].orEmpty(),
        voiceSpeed = p[Keys.voiceSpeed] ?: 1f,
        readExplanations = p[Keys.readExplanations] ?: false,
        clockWaitsForVoice = p[Keys.clockWaits] ?: true,
        appearance = Appearance.entries.firstOrNull { it.name == p[Keys.appearance] } ?: Appearance.NEON,
    )

    suspend fun setPlayerName(name: String) {
        val clean = NameGenerator.clean(name)
        if (clean.isNotEmpty()) store.edit { it[Keys.name] = clean }
    }

    /** Called when a game starts. Solo and hosted games are kept apart: a hosted game is always timed, for one. */
    suspend fun rememberSetup(config: GameConfig, solo: Boolean) {
        store.edit { it[if (solo) Keys.setup else Keys.hostSetup] = json.encodeToString(GameConfig.serializer(), config) }
    }

    suspend fun setSecondsPerQuestion(seconds: Int) {
        store.edit { p ->
            val current = read(p)
            p[Keys.setup] = json.encodeToString(GameConfig.serializer(), current.lastSetup.copy(secondsPerQuestion = seconds))
            current.lastHostSetup?.let { p[Keys.hostSetup] = json.encodeToString(GameConfig.serializer(), it.copy(secondsPerQuestion = seconds)) }
        }
    }

    suspend fun setHaptics(on: Boolean) = store.edit { it[Keys.haptics] = on }.let { }
    suspend fun setSound(on: Boolean) = store.edit { it[Keys.sound] = on }.let { }
    suspend fun markHintSeen(hint: Hint) = store.edit { it[Keys.hints] = it[Keys.hints].orEmpty() + hint.name }.let { }
    suspend fun setAppearance(appearance: Appearance) = store.edit { it[Keys.appearance] = appearance.name }.let { }
    suspend fun setProvider(provider: LlmProvider) = store.edit { it[Keys.provider] = provider.name }.let { }
    suspend fun setLastJoinAddress(address: String) = store.edit { it[Keys.joinAddress] = address.trim() }.let { }
    suspend fun setLastServerAddress(address: String) = store.edit { it[Keys.serverAddress] = address.trim() }.let { }

    suspend fun setBluetoothHosting(on: Boolean) = store.edit { it[Keys.bluetoothHosting] = on }.let { }
    suspend fun setShareThemes(on: Boolean) = store.edit { it[Keys.shareThemes] = on }.let { }
    suspend fun setAutomaticUpdateCheck(on: Boolean) = store.edit { it[Keys.updateAuto] = on }.let { }

    suspend fun setReadAloud(on: Boolean) = store.edit { it[Keys.readAloud] = on }.let { }
    suspend fun setVoice(voice: String) = store.edit { it[Keys.voice] = voice }.let { }
    suspend fun setVoiceSpeed(speed: Float) = store.edit { it[Keys.voiceSpeed] = speed }.let { }
    suspend fun setReadExplanations(on: Boolean) = store.edit { it[Keys.readExplanations] = on }.let { }
    suspend fun setClockWaitsForVoice(on: Boolean) = store.edit { it[Keys.clockWaits] = on }.let { }

    override suspend fun load(): UpdateMemory.Saved =
        settings.filterNotNull().first().let { UpdateMemory.Saved(it.automaticUpdateCheck, it.lastUpdateCheck, it.knownUpdate) }

    override suspend fun saveCheck(at: Long, release: Release?) {
        store.edit { p ->
            p[Keys.updateLastCheck] = at
            if (release == null) p.remove(Keys.updateKnown) else p[Keys.updateKnown] = json.encodeToString(Release.serializer(), release)
        }
    }

    /** The same for the voice pack, which is only looked for when the player asks. */
    val voicePackMemory = object : UpdateMemory {
        override suspend fun load(): UpdateMemory.Saved {
            val known = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }.first()[Keys.voicePackKnown]
            return UpdateMemory.Saved(automatic = false, lastCheck = 0, known?.let { runCatching { json.decodeFromString(Release.serializer(), it) }.getOrNull() })
        }

        override suspend fun saveCheck(at: Long, release: Release?) {
            store.edit { p ->
                if (release == null) p.remove(Keys.voicePackKnown) else p[Keys.voicePackKnown] = json.encodeToString(Release.serializer(), release)
            }
        }
    }

    suspend fun setModel(provider: LlmProvider, model: String) {
        store.edit { p ->
            if (model.isBlank()) p.remove(Keys.model(provider)) else p[Keys.model(provider)] = model.trim()
        }
    }
}

/** Friendly default nicknames: adjective + animal. */
object NameGenerator {
    const val MAX_LENGTH = 16

    private val adjectives = listOf(
        "Brave", "Clever", "Cosmic", "Daring", "Gentle", "Jolly", "Lucky", "Mighty", "Nimble", "Plucky",
        "Quick", "Quiet", "Sunny", "Swift", "Witty", "Zesty", "Merry", "Bold", "Calm", "Keen",
    )
    private val animals = listOf(
        "Otter", "Falcon", "Badger", "Lynx", "Heron", "Fox", "Panda", "Koala", "Owl", "Tiger",
        "Wombat", "Gecko", "Marten", "Puffin", "Raven", "Seal", "Stoat", "Wren", "Yak", "Moose",
    )

    fun random(random: Random): String = "${adjectives.random(random)} ${animals.random(random)}"

    /** Trims, collapses whitespace and caps the length so names fit on every scoreboard row. */
    fun clean(name: String): String =
        name.replace(Regex("\\s+"), " ").trim().take(MAX_LENGTH).trim()
}
