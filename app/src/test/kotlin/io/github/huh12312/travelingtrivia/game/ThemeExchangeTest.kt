package io.github.huh12312.travelingtrivia.game

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.SessionState
import io.github.huh12312.travelingtrivia.core.share.OutgoingTheme
import io.github.huh12312.travelingtrivia.core.share.SharedTheme
import io.github.huh12312.travelingtrivia.core.share.ThemeRefusal
import io.github.huh12312.travelingtrivia.core.share.ThemeReply
import io.github.huh12312.travelingtrivia.core.share.ThemeSharing
import io.github.huh12312.travelingtrivia.data.PackRepository
import io.github.huh12312.travelingtrivia.data.pack
import io.github.huh12312.travelingtrivia.data.question
import io.github.huh12312.travelingtrivia.game.ThemeOffer.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the host's lobby shares and what a guest is offered. Everything runs in place, on the test's thread. */
class ThemeExchangeTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private class FakeSession(val held: Map<String, Pack> = emptyMap()) : GameSession {
        val shared = mutableListOf<List<OutgoingTheme>>()
        val requests = mutableListOf<String>()
        var refusal: ThemeRefusal? = null
        override val state = MutableStateFlow<SessionState>(SessionState.Connecting)
        override fun startGame(config: GameConfig, questions: List<GameQuestion>) = Unit
        override fun submitAnswer(answer: String) = Unit
        override fun next() = Unit
        override fun backToLobby() = Unit
        override fun leave() = Unit
        override fun shareThemes(themes: List<OutgoingTheme>) { shared += themes }
        override suspend fun requestTheme(id: String): ThemeReply {
            requests += id
            return refusal?.let { ThemeReply.Refused(it) } ?: held[id]?.let { ThemeReply.Content(it) } ?: ThemeReply.Refused(ThemeRefusal.NOT_SHARED)
        }
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val bundled = pack("alpha", question("a-e-001"), name = "Alpha")
    private val films = pack("films", question("f-e-001"), question("f-e-002"), name = "Films")
    private val sharing = MutableStateFlow(true)
    private val packs by lazy {
        PackRepository({ listOf(bundled) }, tmp.newFolder("packs"), tmp.newFolder("additions"), Dispatchers.Unconfined).also { runBlocking { it.reload() } }
    }
    private val exchange by lazy { ThemeExchange(scope, packs, sharing, Dispatchers.Unconfined) }

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun summary(pack: Pack, added: Boolean = false) = ThemeSharing.outgoing(pack, added).summary

    private fun room(themes: List<SharedTheme>?, phase: RoomPhase = RoomPhase.LOBBY, you: String = "g") = RoomSnapshot(
        "BCDF", phase, youId = you, hostId = "h", players = listOf(PlayerState("h", "Quiet Tiger"), PlayerState("g", "Ann")), sharedThemes = themes,
    )

    private fun visit(session: GameSession, vararg themes: SharedTheme, phase: RoomPhase = RoomPhase.LOBBY) =
        exchange.onRoom(session, room(themes.toList(), phase), emptyList())

    private fun status() = exchange.offers.value.single().status

    @Test
    fun `a host shares its own themes and additions, and never what came with the app`() = runBlocking {
        val id = packs.saveNewTheme("Films", "", films.questions)
        val session = FakeSession()
        exchange.onRoom(session, room(emptyList(), you = "h"), listOf("alpha", id))
        assertEquals(listOf("films" to false), session.shared.last().map { it.summary.id to it.summary.added })
        assertTrue(exchange.offers.value.isEmpty(), "a host is not offered its own themes")

        packs.addQuestions("alpha", listOf(question("a-e-101")))
        val (alpha, own) = session.shared.last()
        assertEquals(listOf("a-e-101"), alpha.pack?.questions?.map { it.id })
        assertTrue(alpha.summary.added)
        assertEquals(2, own.summary.questionCount)

        exchange.hosting(listOf("alpha"))
        assertEquals(listOf("alpha"), session.shared.last().map { it.summary.id })
        sharing.value = false
        assertEquals(emptyList(), session.shared.last())
        val calls = session.shared.size
        exchange.onRoom(session, room(emptyList(), you = "h"), listOf("alpha"))
        assertEquals(calls, session.shared.size, "a snapshot alone is no reason to share again")
    }

    @Test
    fun `nothing is fetched or saved until the guest asks`() = runBlocking {
        val session = FakeSession(mapOf("films" to films))
        visit(session, summary(films))
        assertEquals(Status.New, status())
        assertTrue(session.requests.isEmpty())
        exchange.save(listOf("films"))
        assertEquals(Status.Saved, status())
        assertEquals("Quiet Tiger", packs.find("films")?.sharedFrom)
        exchange.save(listOf("films"))
        assertEquals(1, session.requests.size)

        // The next evening, in another room.
        exchange.closed()
        assertTrue(exchange.offers.value.isEmpty())
        val later = FakeSession(mapOf("films" to films))
        visit(later, summary(films), phase = RoomPhase.QUESTION)
        assertEquals(Status.Have, status())
        assertTrue(later.requests.isEmpty(), "the same version is recognised without sending for it")
    }

    @Test
    fun `a theme that has grown offers the difference`() = runBlocking {
        packs.saveShared(films, added = false, from = "Quiet Tiger")
        val grown = films.copy(questions = films.questions + question("f-e-003") + question("f-e-004"))
        visit(FakeSession(mapOf("films" to grown)), summary(grown))
        assertEquals(Status.More(2), status())
        exchange.save(listOf("films"))
        assertEquals(Status.Saved, status())
        assertEquals(4, packs.find("films")?.pack?.questions?.size)
    }

    @Test
    fun `during a game nothing is asked for`() = runBlocking {
        packs.saveShared(films, added = false, from = "Quiet Tiger")
        val grown = films.copy(questions = films.questions + question("f-e-003"))
        val session = FakeSession(mapOf("films" to grown))
        visit(session, summary(grown), phase = RoomPhase.REVEAL)
        assertEquals(Status.More(null), status())
        assertTrue(session.requests.isEmpty())
        visit(session, summary(grown), phase = RoomPhase.FINISHED)
        assertEquals(Status.More(1), status())
    }

    @Test
    fun `additions to a bundled theme are new until saved`() = runBlocking {
        val extra = pack("alpha", question("a-e-101"), name = "Alpha")
        visit(FakeSession(mapOf("alpha" to extra)), summary(extra, added = true))
        assertEquals(Status.New, status())
        exchange.save(listOf("alpha"))
        assertEquals(Status.Saved, status())
        assertEquals(setOf("a-e-101"), packs.find("alpha")?.addedIds)
    }

    @Test
    fun `one bad theme does not hold up the others, and can be tried again`() = runBlocking {
        val broken = pack("broken", question("b-e-001").copy(distractors = listOf("one")), name = "Broken")
        val session = FakeSession(mapOf("films" to films, "broken" to broken, "swapped" to films))
        fun offer(id: String) = SharedTheme(id, id, 1, 100, fingerprint = id)
        visit(session, offer("broken"), offer("swapped"), offer("gone"), summary(films))
        exchange.save(listOf("broken", "swapped", "gone", "films"))
        assertEquals(
            listOf(Status.Failed(ThemeOffer.Problem.UNUSABLE), Status.Failed(ThemeOffer.Problem.UNUSABLE), Status.Failed(ThemeOffer.Problem.NO_ANSWER), Status.Saved),
            exchange.offers.value.map { it.status },
        )
        assertEquals(listOf("alpha", "films"), packs.packs.value?.map { it.id })

        session.refusal = ThemeRefusal.TOO_SOON
        exchange.save(listOf("gone"))
        assertEquals(Status.Failed(ThemeOffer.Problem.TOO_SOON), exchange.offers.value[2].status)
        assertTrue(exchange.offers.value[2].canSave)
    }

    @Test
    fun `too large a theme cannot be saved, and an old host offers nothing`() {
        val session = FakeSession()
        visit(session, SharedTheme("films", "Films", 5_000, available = false))
        assertEquals(Status.TooLarge, status())
        assertFalse(exchange.offers.value.single().canSave)
        exchange.save(listOf("films"))
        assertTrue(session.requests.isEmpty())
        exchange.onRoom(session, room(themes = null), emptyList())
        assertTrue(exchange.offers.value.isEmpty())
    }
}
