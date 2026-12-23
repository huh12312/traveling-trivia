package io.github.huh12312.travelingtrivia.game

import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.share.SharedTheme
import io.github.huh12312.travelingtrivia.core.share.ThemeRefusal
import io.github.huh12312.travelingtrivia.core.share.ThemeReply
import io.github.huh12312.travelingtrivia.core.share.ThemeSharing
import io.github.huh12312.travelingtrivia.data.LoadedPack
import io.github.huh12312.travelingtrivia.data.PackMerge
import io.github.huh12312.travelingtrivia.data.PackOrigin
import io.github.huh12312.travelingtrivia.data.PackRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** A theme the host lets this player keep, and how far that has got. */
data class ThemeOffer(val theme: SharedTheme, val status: Status) {
    sealed interface Status {
        /** Not on this device yet. */
        data object New : Status

        /** The theme is here, but not all of the questions. [count] is null while (or if) that could not be looked up. */
        data class More(val count: Int?) : Status
        data object Saving : Status
        data object Saved : Status

        /** Everything in it was here already. */
        data object Have : Status
        data object TooLarge : Status
        data class Failed(val problem: Problem) : Status
    }

    enum class Problem { NO_ANSWER, TOO_SOON, UNUSABLE, STORAGE }

    val canSave: Boolean get() = status == Status.New || status is Status.More || status is Status.Failed
}

/**
 * Passing themes on between the players of a room. On the host: tells the room which themes friends may keep. On a
 * guest: what is on offer, and saving it. Main-thread only.
 *
 * @param sharing the host's switch
 */
class ThemeExchange(
    private val scope: CoroutineScope,
    private val packs: PackRepository,
    sharing: Flow<Boolean>,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    private data class Hosting(val session: GameSession, val packIds: List<String>)
    private data class Visit(val session: GameSession, val hostName: String, val themes: List<SharedTheme>, val open: Boolean)

    /** What has happened to the offers in this room, by [SharedTheme.fingerprint]. */
    internal data class Progress(
        /** Content that is here and has been checked, saved or not. In memory only. */
        val fetched: Map<String, Pack> = emptyMap(),
        val saving: Set<String> = emptySet(),
        val saved: Set<String> = emptySet(),
        val failed: Map<String, ThemeOffer.Problem> = emptyMap(),
    )

    private val hosting = MutableStateFlow<Hosting?>(null)
    private val visit = MutableStateFlow<Visit?>(null)
    private val progress = MutableStateFlow(Progress())

    /** The offers, by fingerprint, that have been compared with the version here, those that differ, and those then asked for. */
    private val compared = mutableSetOf<String>()
    private val different = mutableSetOf<String>()
    private val lookedUp = mutableSetOf<String>()

    /** For guests: the host's themes, in the host's order. Empty for everyone else. */
    val offers: StateFlow<List<ThemeOffer>> = combine(visit, packs.packs, progress) { v, installed, p ->
        if (v == null || installed == null) emptyList() else v.themes.map { ThemeOffer(it, status(it, installed, p)) }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    init {
        scope.launch {
            combine(hosting, packs.packs.filterNotNull(), sharing) { h, installed, on ->
                h?.let { it.session to if (on) it.packIds.mapNotNull { id -> installed.firstOrNull { p -> p.id == id } }.filter(::isShareable) else emptyList() }
            }.distinctUntilChanged().filterNotNull().collectLatest { (session, chosen) ->
                val themes = withContext(worker) {
                    chosen.take(ThemeSharing.MAX_THEMES).mapNotNull { p ->
                        PackMerge.shareable(p)?.let { ThemeSharing.outgoing(it, added = p.origin == PackOrigin.BUNDLED) }
                    }
                }
                session.shareThemes(themes)
            }
        }
        scope.launch { combine(visit, packs.packs) { v, installed -> v to installed }.collect { (v, installed) -> lookUp(v, installed.orEmpty()) } }
    }

    /** A new snapshot. [packIds]: the host's chosen themes. */
    fun onRoom(session: GameSession, room: RoomSnapshot, packIds: List<String>) {
        if (room.solo) return
        if (room.isHost) {
            hosting.value = Hosting(session, packIds)
        } else {
            visit.value = Visit(
                session,
                hostName = room.players.firstOrNull { it.id == room.hostId }?.name.orEmpty(),
                themes = room.sharedThemes.orEmpty(),
                open = room.you?.connected == true && (room.phase == RoomPhase.LOBBY || room.phase == RoomPhase.FINISHED),
            )
        }
    }

    /** The host chose other themes. */
    fun hosting(packIds: List<String>) = hosting.update { it?.copy(packIds = packIds) }

    /** Out of the room. */
    fun closed() {
        hosting.value = null
        visit.value = null
        progress.value = Progress()
        compared.clear()
        different.clear()
        lookedUp.clear()
    }

    /** Guest: keep these themes, by id. */
    fun save(ids: List<String>) {
        val v = visit.value ?: return
        val chosen = offers.value.filter { it.theme.id in ids && it.canSave }.map { it.theme }
        val keys = chosen.map { it.fingerprint }
        progress.update { it.copy(saving = it.saving + keys, failed = it.failed - keys.toSet()) }
        scope.launch {
            for (theme in chosen) {
                val problem = keep(v, theme)
                if (visit.value?.session !== v.session) return@launch
                val key = theme.fingerprint
                progress.update {
                    it.copy(
                        saving = it.saving - key,
                        saved = if (problem == null) it.saved + key else it.saved,
                        failed = if (problem == null) it.failed else it.failed + (key to problem),
                    )
                }
            }
        }
    }

    private suspend fun keep(v: Visit, theme: SharedTheme): ThemeOffer.Problem? {
        val pack = progress.value.fetched[theme.fingerprint] ?: when (val got = fetch(v.session, theme)) {
            is Fetched.Content -> got.pack
            is Fetched.Failed -> return got.problem
        }
        return try {
            packs.saveShared(pack, theme.added, v.hostName)
            null
        } catch (_: IOException) {
            ThemeOffer.Problem.STORAGE
        } catch (_: IllegalStateException) {
            ThemeOffer.Problem.STORAGE
        }
    }

    private sealed interface Fetched {
        data class Content(val pack: Pack) : Fetched
        data class Failed(val problem: ThemeOffer.Problem) : Fetched
    }

    /** Gets a theme and checks it: it comes from another device and may be anything. */
    private suspend fun fetch(session: GameSession, theme: SharedTheme): Fetched = when (val reply = session.requestTheme(theme.id)) {
        is ThemeReply.Refused -> Fetched.Failed(if (reply.reason == ThemeRefusal.TOO_SOON) ThemeOffer.Problem.TOO_SOON else ThemeOffer.Problem.NO_ANSWER)
        is ThemeReply.Content -> {
            val fine = reply.pack.id == theme.id && withContext(worker) { ThemeSharing.problem(reply.pack) == null }
            if (fine) {
                if (visit.value?.session === session) progress.update { it.copy(fetched = it.fetched + (theme.fingerprint to reply.pack)) }
                Fetched.Content(reply.pack)
            } else {
                Fetched.Failed(ThemeOffer.Problem.UNUSABLE)
            }
        }
    }

    /** For a theme that is here already: says so if nothing has changed, and otherwise gets the host's version to count what is new. */
    private fun lookUp(v: Visit?, installed: List<LoadedPack>) {
        if (v == null) return
        for (theme in v.themes) {
            if (!theme.available || theme.fingerprint in progress.value.fetched) continue
            val here = PackMerge.sharedTarget(installed, theme.id, theme.name, theme.added) ?: continue
            val mine = PackMerge.shareable(here) ?: continue
            val key = theme.fingerprint
            if (key in different) {
                if (v.open && lookedUp.add(key)) scope.launch { fetch(v.session, theme) }
            } else if (compared.add(key)) {
                scope.launch {
                    val same = withContext(worker) { ThemeSharing.outgoing(mine, theme.added).summary.fingerprint } == key
                    if (visit.value?.session !== v.session) return@launch
                    if (same) {
                        progress.update { it.copy(fetched = it.fetched + (key to mine)) }
                    } else {
                        different += key
                        lookUp(visit.value, packs.packs.value.orEmpty())
                    }
                }
            }
        }
    }

    companion object {
        fun isShareable(pack: LoadedPack): Boolean = pack.origin == PackOrigin.USER || pack.addedIds.isNotEmpty()

        internal fun status(theme: SharedTheme, installed: List<LoadedPack>, progress: Progress): ThemeOffer.Status {
            val key = theme.fingerprint
            if (!theme.available) return ThemeOffer.Status.TooLarge
            if (key in progress.saving) return ThemeOffer.Status.Saving
            progress.failed[key]?.let { return ThemeOffer.Status.Failed(it) }
            val here = PackMerge.sharedTarget(installed, theme.id, theme.name, theme.added)
            val content = progress.fetched[key]
            val fresh = if (here != null && content != null) PackMerge.newQuestions(here.pack, content).size else null
            return when {
                here == null -> ThemeOffer.Status.New
                // A theme just as it came with the app: anything a friend added to it is new.
                fresh == null && !isShareable(here) -> ThemeOffer.Status.New
                fresh == 0 -> if (key in progress.saved) ThemeOffer.Status.Saved else ThemeOffer.Status.Have
                else -> ThemeOffer.Status.More(fresh)
            }
        }
    }
}
