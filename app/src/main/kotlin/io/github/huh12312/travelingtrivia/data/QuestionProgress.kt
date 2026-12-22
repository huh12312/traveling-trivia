package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executor

/** Why a player flagged a question. Stored by name, so do not rename. */
enum class FlagReason { WRONG_ANSWER, SEVERAL_RIGHT, UNCLEAR, OUT_OF_DATE, MINE_COUNTS }

/** What was recorded with a flag. */
@Serializable
data class FlagNote(
    val reason: FlagReason,
    val prompt: String,
    val packName: String = "",
    /** What the player typed, when they feel it should have counted. */
    val typed: String? = null,
)

/** How often a question has come up on this device, and how often it was answered right. */
@Serializable
data class QuestionStats(val seen: Int = 0, val correct: Int = 0)

/**
 * Per-device memory of questions: which ones the player flagged (never asked again here) and which
 * ones they have already seen (so new games prefer fresh ones).
 *
 * Keys are `packId/questionId`. A question flagged on a device that does not have its pack (a joiner
 * in a friend's custom theme) is remembered by its prompt instead: `packId/~normalised prompt`.
 */
class QuestionProgress(
    private val file: File,
    /** Runs the disk writes; pass a direct executor in tests. */
    private val writer: Executor,
) {
    @Serializable
    data class State(
        val flagged: Set<String> = emptySet(),
        val seen: Set<String> = emptySet(),
        /** Why each question was flagged, by the same key. Flags from before reasons were asked for have none. */
        val notes: Map<String, FlagNote> = emptyMap(),
        /** Kept for good, unlike [seen], which is wiped whenever a selection has been played through. */
        val stats: Map<String, QuestionStats> = emptyMap(),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(load())
    val state: StateFlow<State> = _state.asStateFlow()

    val flagged: Set<String> get() = _state.value.flagged
    val seen: Set<String> get() = _state.value.seen

    private fun load(): State = runCatching {
        if (!file.isFile) return State()
        json.decodeFromString(State.serializer(), file.readText())
    }.getOrDefault(State())

    private fun change(transform: (State) -> State) {
        _state.update(transform)
        val snapshot = _state.value
        writer.execute {
            runCatching {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(json.encodeToString(State.serializer(), snapshot))
                if (!tmp.renameTo(file)) {
                    file.delete()
                    tmp.renameTo(file)
                }
            }
        }
    }

    fun isFlagged(packId: String, questionId: String?, prompt: String): Boolean = isFlagged(flagged, packId, questionId, prompt)

    /** Flags a question, or changes the reason. [questionId] may be null when this device does not know it. */
    fun flag(packId: String, questionId: String?, note: FlagNote) = change { s ->
        val key = questionId?.let { key(packId, it) } ?: promptKey(packId, note.prompt)
        s.copy(flagged = s.flagged + key, notes = s.notes + (key to note))
    }

    fun unflag(packId: String, questionId: String?, prompt: String) =
        unflag(setOfNotNull(questionId?.let { key(packId, it) }, promptKey(packId, prompt)))

    fun unflag(keys: Set<String>) = change { it.copy(flagged = it.flagged - keys, notes = it.notes - keys) }

    /** @param correct whether it was answered right, or null when the player only watched (which is not counted) */
    fun markSeen(packId: String, questionId: String, correct: Boolean? = null) = change { s ->
        val key = key(packId, questionId)
        val seen = s.copy(seen = s.seen + key)
        if (correct == null) return@change seen
        val old = s.stats[key] ?: QuestionStats()
        seen.copy(stats = s.stats + (key to QuestionStats(old.seen + 1, old.correct + if (correct) 1 else 0)))
    }

    fun forgetSeen(keys: Set<String>) {
        if (keys.isEmpty()) return
        change { it.copy(seen = it.seen - keys) }
    }

    /** Drops everything remembered about a deleted theme. */
    fun forgetPack(packId: String) = change { s ->
        val prefix = "$packId/"
        s.copy(
            flagged = s.flagged.filterNot { it.startsWith(prefix) }.toSet(),
            seen = s.seen.filterNot { it.startsWith(prefix) }.toSet(),
            notes = s.notes.filterKeys { !it.startsWith(prefix) },
            stats = s.stats.filterKeys { !it.startsWith(prefix) },
        )
    }

    fun flaggedCount(packId: String): Int = flagged.count { it.startsWith("$packId/") }

    fun clearFlags(packId: String) = change { s ->
        val prefix = "$packId/"
        s.copy(flagged = s.flagged.filterNot { it.startsWith(prefix) }.toSet(), notes = s.notes.filterKeys { !it.startsWith(prefix) })
    }

    companion object {
        fun key(packId: String, questionId: String): String = "$packId/$questionId"
        fun promptKey(packId: String, prompt: String): String = "$packId/~${PackValidator.normalize(prompt)}"

        fun isFlagged(flagged: Set<String>, packId: String, questionId: String?, prompt: String): Boolean =
            (questionId != null && key(packId, questionId) in flagged) || promptKey(packId, prompt) in flagged

        /** The pack without the questions flagged on this device. */
        fun withoutFlagged(pack: Pack, flagged: Set<String>): Pack {
            if (flagged.isEmpty()) return pack
            return pack.copy(
                questions = pack.questions.filterNot {
                    key(pack.id, it.id) in flagged || promptKey(pack.id, it.prompt) in flagged
                },
            )
        }

        /**
         * Decides what "already seen" means for the next game.
         *
         * [pool] is every question the game could draw. While enough unseen ones remain, the seen set is
         * passed through unchanged. Once fewer than [wanted] are left the pool is exhausted: the game is
         * still told which ones were seen (so the last fresh ones come first), and [SeenPlan.forget] lists
         * the keys to wipe so the following game starts a new cycle.
         */
        fun planSeen(pool: List<Pair<String, Question>>, seen: Set<String>, wanted: Int): SeenPlan {
            val poolKeys = pool.map { (packId, q) -> key(packId, q.id) }
            val seenInPool = poolKeys.filter { it in seen }.toSet()
            val unseen = poolKeys.size - seenInPool.size
            val exhausted = unseen < minOf(wanted, poolKeys.size)
            return SeenPlan(seenKeys = seenInPool, forget = if (exhausted) seenInPool else emptySet())
        }

        fun pool(packs: List<Pack>, difficulties: Set<Difficulty>): List<Pair<String, Question>> =
            packs.flatMap { p -> p.questions.filter { it.difficulty in difficulties }.map { p.id to it } }
    }

    data class SeenPlan(val seenKeys: Set<String>, val forget: Set<String>)
}
