package io.github.huh12312.travelingtrivia.game

import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot

/**
 * The finished questions of one game, as this device saw them. Fed every snapshot of a session, it works out by
 * itself where one game ends and the next begins, so the log never mixes two. A new session needs [clear].
 *
 * The old log stays readable until the next game's first question, for a player still looking at it.
 */
class GameLog {
    var entries: List<ReviewEntry> = emptyList()
        private set

    /** The game in [entries] is over: the next round belongs to another one. */
    private var over = false

    /** The last snapshot that had a round. */
    private var last: RoomSnapshot? = null

    /** For a different room, or none. */
    fun clear() {
        entries = emptyList()
        over = false
        last = null
    }

    /** @return the entry added, when [room] is the first to show a question's answer */
    fun record(room: RoomSnapshot): ReviewEntry? {
        if (room.phase == RoomPhase.LOBBY || room.phase == RoomPhase.FINISHED) over = true
        val round = room.round ?: return null
        // The lobby in between can be missed, by a slow reader or during a dropped connection.
        if (over || last?.let { startedAfresh(it, room) } == true) clear()
        last = room
        val reveal = round.reveal ?: return null
        if (room.phase != RoomPhase.REVEAL || entries.any { it.index == round.index }) return null
        val entry = ReviewEntry(
            index = round.index,
            questionId = round.questionId.ifBlank { null },
            prompt = round.prompt,
            kind = round.kind,
            options = round.options,
            packId = round.packId,
            packName = round.packName,
            difficulty = round.difficulty,
            yourAnswer = round.yourAnswer,
            correctAnswer = reveal.correctAnswer,
            explanation = reveal.explanation,
            result = room.you?.lastRound,
            tieBreakNumber = round.tieBreakNumber,
            results = room.players.mapNotNull { p -> p.lastRound?.let { p.id to it } }.toMap(),
        )
        entries += entry
        return entry
    }

    /** Within one game questions only move forward, scores only rise and the settings stay put. */
    private fun startedAfresh(before: RoomSnapshot, now: RoomSnapshot): Boolean {
        val old = before.round ?: return false
        val new = now.round ?: return false
        val scores = before.players.associate { it.id to it.score }
        return new.index < old.index ||
            new.index == old.index && (new.questionId != old.questionId || new.prompt != old.prompt || old.reveal != null && new.reveal == null) ||
            // The question count is left out: it changes when a tie-break begins.
            now.game?.config != before.game?.config || now.game?.packNames != before.game?.packNames ||
            now.players.any { p -> scores[p.id]?.let { p.score < it } == true }
    }
}
