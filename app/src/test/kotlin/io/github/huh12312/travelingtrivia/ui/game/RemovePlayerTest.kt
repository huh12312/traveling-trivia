package io.github.huh12312.travelingtrivia.ui.game

import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals

class RemovePlayerTest {
    private val players = listOf(PlayerState("h", "Host"), PlayerState("a", "Ann"), PlayerState("b", "Bob", connected = false))

    private fun removable(you: String, players: List<PlayerState> = this.players, solo: Boolean = false) =
        removablePlayers(RoomSnapshot("ABCD", RoomPhase.REVEAL, youId = you, hostId = "h", players = players, solo = solo)).map { it.id }

    @Test
    fun `the host may remove everyone else, connected or not`() = assertEquals(listOf("a", "b"), removable("h"))

    @Test
    fun `guests may remove nobody`() = assertEquals(emptyList(), removable("a"))

    @Test
    fun `there is nobody to remove alone, in a solo game or while offline`() {
        assertEquals(emptyList(), removable("h", players.take(1)))
        assertEquals(emptyList(), removable("h", solo = true))
        assertEquals(emptyList(), removable("h", players.map { if (it.id == "h") it.copy(connected = false) else it }))
    }
}
