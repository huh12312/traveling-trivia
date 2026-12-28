package io.github.huh12312.travelingtrivia.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.net.PlayerIds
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
import kotlin.random.Random

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Apart from the settings because it is left out of backups; see res/xml/backup_rules.xml, which has its file name. */
private val Context.identityDataStore: DataStore<Preferences> by preferencesDataStore(name = "identity")

data class AppSettings(
    val playerName: String,
    /** The options used for the last solo game; Quick play repeats them and the solo setup screen starts from them. */
    val lastSetup: GameConfig,
    /** The options used for the last hosted game, which the host setup screen starts from; null before the first. */
    val lastHostSetup: GameConfig? = null,
    val haptics: Boolean = true,
    val sound: Boolean = true,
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
    /** Hosting: read the questions aloud on this device. */
    val readAloud: Boolean = false,
    /** The chosen voice, as `VoiceRef` writes it; empty for the best there is. */
    val voice: String = "",
    val voiceSpeed: Float = 1f,
    /** At the reveal, say which answer was right. The voice never reads the options. */
    val sayAnswers: Boolean = false,
    /** At the reveal, read the explanation. */
    val readExplanations: Boolean = false,
    val appearance: Appearance = Appearance.NEON,
)

/** Dark neon unless the player says otherwise, whatever the system is set to. */
enum class Appearance { NEON, LIGHT, SYSTEM }

/** Tips shown once each, at the moment they first matter. */
enum class Hint { SPEED_BONUS, STREAK_BONUS, TYPED_ANSWERS, JOINING }

/** The seat of a room this device opened on a room server. [key] is the `seatKey` of the session, [server] the address it connected to. */
data class HostedSeat(val server: String, val roomCode: String, val key: String)

class SettingsStore internal constructor(
    /** Editions keep settings of their own in it as well: a file can only be open once. */
    internal val store: DataStore<Preferences>,
    scope: CoroutineScope,
    private val identity: DataStore<Preferences> = store,
) {
    constructor(context: Context, scope: CoroutineScope) :
        this(context.applicationContext.settingsDataStore, scope, context.applicationContext.identityDataStore)

    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val name = stringPreferencesKey("player_name")
        /** Up to version 0.8.0: an id that was sent to every room, and so is known to strangers. */
        val oldId = stringPreferencesKey("player_id")
        val secret = stringPreferencesKey("install_secret")
        val hostedServer = stringPreferencesKey("hosted_server")
        val hostedCode = stringPreferencesKey("hosted_code")
        val hostedKey = stringPreferencesKey("hosted_key")
        val setup = stringPreferencesKey("last_setup")
        val hostSetup = stringPreferencesKey("last_host_setup")
        val haptics = booleanPreferencesKey("haptics")
        val sound = booleanPreferencesKey("sound")
        val joinAddress = stringPreferencesKey("join_address")
        val serverAddress = stringPreferencesKey("server_address")
        val hints = stringSetPreferencesKey("hints_seen")
        val bluetoothHosting = booleanPreferencesKey("bluetooth_hosting")
        val shareThemes = booleanPreferencesKey("share_themes")
        val readAloud = booleanPreferencesKey("voice_on")
        val voice = stringPreferencesKey("voice")
        val voiceSpeed = floatPreferencesKey("voice_speed")
        val readExplanations = booleanPreferencesKey("voice_explanations")
        val sayAnswers = booleanPreferencesKey("voice_answers")
        val appearance = stringPreferencesKey("appearance")
    }

    /** Null until the first read finishes (a few milliseconds after launch). */
    val settings: StateFlow<AppSettings?> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map(::read)
        .stateIn(scope, SharingStarted.Eagerly, null)

    init {
        // Give a first-run install its default name.
        scope.launch {
            store.edit { p ->
                p.remove(Keys.oldId)
                if (p[Keys.name].isNullOrBlank()) p[Keys.name] = NameGenerator.random(Random.Default)
            }
        }
    }

    suspend fun current(): AppSettings = settings.first { it != null && it.playerName.isNotBlank() }!!

    /** If storage fails: better a player who loses their seat when the app restarts than one who cannot play. */
    private val makeshiftSecret by lazy { PlayerIds.newInstallSecret() }

    /**
     * What this install proves to a room with that it has been there before. Made up here and never sent anywhere: rooms
     * get an id derived from it, see [PlayerIds]. Not part of [AppSettings], so that it does not end up in a log by accident.
     */
    suspend fun installSecret(): String = try {
        identity.edit { if (it[Keys.secret].isNullOrBlank()) it[Keys.secret] = PlayerIds.newInstallSecret() }[Keys.secret]!!
    } catch (_: IOException) {
        makeshiftSecret
    }

    /** Remembers the latest room opened on a room server, so that its host can return to it if the app was closed meanwhile. */
    suspend fun rememberHostedSeat(seat: HostedSeat) {
        try {
            identity.edit {
                it[Keys.hostedServer] = seat.server
                it[Keys.hostedCode] = seat.roomCode
                it[Keys.hostedKey] = seat.key
            }
        } catch (_: IOException) {
            // Only matters if the app is closed in the middle of this game.
        }
    }

    /** The key to the host's seat, for that room on that server only: nobody else gets to see it. */
    suspend fun hostedSeatKey(server: String, roomCode: String): String? {
        val p = identity.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }.first()
        return p[Keys.hostedKey]?.takeIf { p[Keys.hostedServer] == server && p[Keys.hostedCode] == roomCode.trim().uppercase() }
    }

    private fun read(p: Preferences): AppSettings = AppSettings(
        playerName = p[Keys.name].orEmpty(),
        lastSetup = p[Keys.setup]
            ?.let { runCatching { json.decodeFromString(GameConfig.serializer(), it) }.getOrNull() }
            ?: GameConfig(packIds = emptyList()),
        lastHostSetup = p[Keys.hostSetup]?.let { runCatching { json.decodeFromString(GameConfig.serializer(), it) }.getOrNull() },
        haptics = p[Keys.haptics] ?: true,
        sound = p[Keys.sound] ?: true,
        lastJoinAddress = p[Keys.joinAddress].orEmpty(),
        lastServerAddress = p[Keys.serverAddress].orEmpty(),
        hintsSeen = p[Keys.hints].orEmpty(),
        bluetoothHosting = p[Keys.bluetoothHosting] ?: false,
        shareThemes = p[Keys.shareThemes] ?: true,
        readAloud = p[Keys.readAloud] ?: false,
        voice = p[Keys.voice].orEmpty(),
        voiceSpeed = p[Keys.voiceSpeed] ?: 1f,
        readExplanations = p[Keys.readExplanations] ?: false,
        sayAnswers = p[Keys.sayAnswers] ?: false,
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
    suspend fun setLastJoinAddress(address: String) = store.edit { it[Keys.joinAddress] = address.trim() }.let { }
    suspend fun setLastServerAddress(address: String) = store.edit { it[Keys.serverAddress] = address.trim() }.let { }

    suspend fun setBluetoothHosting(on: Boolean) = store.edit { it[Keys.bluetoothHosting] = on }.let { }
    suspend fun setShareThemes(on: Boolean) = store.edit { it[Keys.shareThemes] = on }.let { }

    suspend fun setReadAloud(on: Boolean) = store.edit { it[Keys.readAloud] = on }.let { }
    suspend fun setVoice(voice: String) = store.edit { it[Keys.voice] = voice }.let { }
    suspend fun setVoiceSpeed(speed: Float) = store.edit { it[Keys.voiceSpeed] = speed }.let { }
    suspend fun setReadExplanations(on: Boolean) = store.edit { it[Keys.readExplanations] = on }.let { }
    suspend fun setSayAnswers(on: Boolean) = store.edit { it[Keys.sayAnswers] = on }.let { }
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
