package io.github.huh12312.travelingtrivia.ui.game

import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import kotlin.test.Test
import kotlin.test.assertEquals

class StandingsTest {
    private fun player(id: String, score: Int, gained: Int) =
        PlayerState(id = id, name = id, score = score, lastRound = RoundResult(correct = gained > 0, answer = "x", points = gained))

    private fun room(vararg players: PlayerState) =
        RoomSnapshot(roomCode = "ABCD", phase = RoomPhase.REVEAL, youId = players.first().id, hostId = players.first().id, players = players.toList())

    @Test
    fun `rows are ranked by score with movement since the last round`() {
        // Before: ann 300, bob 200, cy 250. After: bob jumps to the top.
        val rows = Standings.rows(room(player("ann", 300, 0), player("bob", 500, 300), player("cy", 250, 0)))
        assertEquals(listOf("bob", "ann", "cy"), rows.map { it.player.id })
        assertEquals(listOf(1, 2, 3), rows.map { it.rank })
        assertEquals(listOf(2, -1, -1), rows.map { it.rankChange })
        assertEquals(listOf(300, 0, 0), rows.map { it.delta })
        assertEquals(listOf(false, true, false), rows.map { it.isYou })
    }

    @Test
    fun `the old order is what the board shows before points are added`() {
        val old = Standings.rowsInOldOrder(room(player("ann", 300, 0), player("bob", 500, 300), player("cy", 250, 0)))
        assertEquals(listOf("ann", "cy", "bob"), old.map { it.player.id })
    }

    @Test
    fun `players level on points share a place and keep join order`() {
        val ranked = Standings.ranked(listOf(player("ann", 200, 0), player("bob", 200, 0), player("cy", 100, 0))) { it.score }
        assertEquals(listOf("ann" to 1, "bob" to 1, "cy" to 3), ranked.map { it.first.id to it.second })
    }

    @Test
    fun `nobody drops a place on the first question`() {
        val rows = Standings.rows(room(player("ann", 0, 0), player("bob", 150, 150)))
        assertEquals(listOf(0, 0), rows.map { it.rankChange })
    }
}
