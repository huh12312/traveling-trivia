package io.github.huh12312.travelingtrivia.core.share

import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.net.Protocol
import io.github.huh12312.travelingtrivia.core.pack
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A pack that takes just over [bytes] on the wire. */
internal fun bulky(id: String, bytes: Int): Pack {
    var size = 0
    val questions = generateSequence(0) { it + 1 }
        .map { question("$id-e-$it").copy(explanation = "x".repeat(170)) }
        .takeWhile { q -> (size <= bytes).also { size += Protocol.json.encodeToString(Question.serializer(), q).length + 1 } }
    return Pack(id, "Bulky $id", questions = questions.toList())
}

/** Keeping the host's themes, as [RoomEngine] and [ThemeSharing] see it. */
@OptIn(ExperimentalCoroutinesApi::class)
class RoomThemesTest {
    private class Seat : RoomEngine.Sink {
        val snapshots = mutableListOf<RoomSnapshot>()
        val replies = mutableListOf<Pair<String, ThemeReply>>()
        val last: RoomSnapshot get() = snapshots.last()
        override fun snapshot(room: RoomSnapshot) { snapshots += room }
        override fun theme(id: String, reply: ThemeReply) { replies += id to reply }
        override fun closed(message: String?) = Unit
        fun refusal() = (replies.last().second as ThemeReply.Refused).reason
    }

    private val ghibli = pack("studio-ghibli", 5)
    private val config = GameConfig(packIds = listOf("studio-ghibli"), questionCount = 1, secondsPerQuestion = 20)
    private val q = multipleChoice(ghibli.questions.first(), "studio-ghibli")

    private fun TestScope.room(solo: Boolean = false) =
        RoomEngine(backgroundScope, "BCDF", solo = solo, clock = { testScheduler.currentTime }, leadIn = { 0 })

    private fun RoomEngine.seat(id: String) = Seat().also { join(id, id, it) }

    private fun RoomEngine.share(from: String, pack: Pack, added: Boolean = false) =
        shareTheme(from, pack.id, pack.name, pack.questions.size, added, pack)

    @Test
    fun `what the host shares is summarised for everyone, late arrivals included`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        assertEquals(emptyList(), ann.last.sharedThemes)
        engine.share("h", ghibli)
        engine.share("h", pack("harry-potter", 1), added = true)
        val bob = engine.seat("b")
        for (seat in listOf(host, ann, bob)) {
            val (own, added) = assertNotNull(seat.last.sharedThemes)
            assertEquals(ThemeSharing.outgoing(ghibli, added = false).summary, own)
            assertEquals(20, own.questionCount)
            assertTrue(own.available && own.bytes > 1_000 && own.fingerprint.isNotEmpty())
            assertFalse(own.added)
            assertTrue(added.added)
        }
    }

    @Test
    fun `only the host may share or stop sharing`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        engine.seat("a")
        engine.share("a", ghibli)
        engine.share("stranger", ghibli)
        assertEquals(emptyList(), host.last.sharedThemes)
        engine.share("h", ghibli)
        engine.keepShared("a", emptyList())
        assertEquals(1, host.last.sharedThemes?.size)
    }

    @Test
    fun `a theme can be had in the lobby and after the game but not during it`() = runTest {
        val engine = room()
        engine.seat("h")
        val ann = engine.seat("a")
        engine.share("h", ghibli)

        engine.requestTheme("a", ghibli.id)
        assertEquals(ghibli.id to ThemeReply.Content(ghibli), ann.replies.last())

        engine.startGame("h", config, listOf(q))
        assertEquals(1, ann.last.sharedThemes?.size, "the offer itself stays visible")
        engine.requestTheme("a", ghibli.id)
        assertEquals(ThemeRefusal.IN_GAME, ann.refusal())
        engine.submitAnswer("h", "x")
        engine.submitAnswer("a", "x")
        assertEquals(RoomPhase.REVEAL, ann.last.phase)
        engine.requestTheme("a", ghibli.id)
        assertEquals(ThemeRefusal.IN_GAME, ann.refusal())

        engine.next("h")
        assertEquals(RoomPhase.FINISHED, ann.last.phase)
        engine.requestTheme("a", ghibli.id)
        assertEquals(ThemeReply.Content(ghibli), ann.replies.last().second)
    }

    @Test
    fun `the host changing its mind takes the offer away`() = runTest {
        val engine = room()
        engine.seat("h")
        val ann = engine.seat("a")
        engine.share("h", ghibli)
        engine.share("h", pack("other", 1))
        engine.keepShared("h", listOf("other", "never-shared"))
        assertEquals(listOf("other"), ann.last.sharedThemes?.map { it.id })
        engine.keepShared("h", emptyList())
        assertEquals(emptyList(), ann.last.sharedThemes)
        engine.requestTheme("a", ghibli.id)
        assertEquals(ThemeRefusal.NOT_SHARED, ann.refusal())
    }

    @Test
    fun `sharing the same again is not news, and a changed theme replaces the old one`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        engine.share("h", ghibli)
        val seen = host.snapshots.size
        engine.share("h", ghibli)
        assertEquals(seen, host.snapshots.size)
        val before = host.last.sharedThemes?.single()
        engine.share("h", ghibli.copy(questions = ghibli.questions + question("new")))
        val after = host.last.sharedThemes?.single()
        assertEquals(21, after?.questionCount)
        assertNotEquals(before?.fingerprint, after?.fingerprint)
    }

    @Test
    fun `a theme that is too large is listed but cannot be had`() = runTest {
        val large = bulky("large", ThemeSharing.MAX_THEME_BYTES)
        val outgoing = ThemeSharing.outgoing(large, added = false)
        assertNull(outgoing.pack)
        assertFalse(outgoing.summary.available)

        val engine = room()
        engine.seat("h")
        val ann = engine.seat("a")
        engine.share("h", large) // a host that ignores the limit gets nowhere
        assertEquals(emptyList(), ann.last.sharedThemes)
        engine.shareTheme("h", large.id, large.name, large.questions.size, false, null)
        assertEquals(outgoing.summary, ann.last.sharedThemes?.single())
        engine.requestTheme("a", "large")
        assertEquals(ThemeRefusal.NOT_SHARED, ann.refusal())
    }

    @Test
    fun `a room holds only so many themes and bytes`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        repeat(ThemeSharing.MAX_THEMES + 3) { engine.share("h", pack("theme-$it", 1)) }
        assertEquals(ThemeSharing.MAX_THEMES, host.last.sharedThemes?.size)

        engine.keepShared("h", emptyList())
        repeat(7) { engine.share("h", bulky("big-$it", 200 * 1024)) }
        val listed = assertNotNull(host.last.sharedThemes)
        assertEquals(7, listed.size)
        assertEquals(5, listed.count { it.available })
        assertTrue(listed.sumOf { it.bytes } <= ThemeSharing.MAX_ROOM_BYTES)
        // Room again once something else goes.
        engine.keepShared("h", listOf("big-5"))
        engine.share("h", bulky("big-5", 200 * 1024))
        assertEquals(listOf(true), host.last.sharedThemes?.map { it.available })
    }

    @Test
    fun `asking over and over is refused for a while, for that player only`() = runTest {
        val engine = room()
        engine.seat("h")
        val ann = engine.seat("a")
        val bob = engine.seat("b")
        engine.share("h", ghibli)
        repeat(RoomEngine.THEME_REQUESTS) { engine.requestTheme("a", ghibli.id) }
        assertTrue(ann.replies.all { it.second is ThemeReply.Content })
        engine.requestTheme("a", ghibli.id)
        assertEquals(ThemeRefusal.TOO_SOON, ann.refusal())
        engine.requestTheme("b", ghibli.id)
        assertTrue(bob.replies.single().second is ThemeReply.Content)
        advanceTimeBy(RoomEngine.THEME_REQUEST_WINDOW_MS + 1)
        engine.requestTheme("a", ghibli.id)
        assertTrue(ann.replies.last().second is ThemeReply.Content)
    }

    @Test
    fun `malformed themes are turned away`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val one = ghibli.questions.first()
        val bad = listOf(
            ghibli.copy(id = "../../settings"),
            ghibli.copy(id = "a".repeat(65)),
            ghibli.copy(name = " "),
            ghibli.copy(name = "Line\nbreak"),
            ghibli.copy(name = "back\u202Ewards"),
            ghibli.copy(name = "n".repeat(81)),
            ghibli.copy(questions = emptyList()),
            ghibli.copy(questions = listOf(one, one)),
            ghibli.copy(questions = listOf(one.copy(distractors = listOf("one")))),
            ghibli.copy(questions = listOf(one.copy(aliases = List(51) { "alias $it" }))),
            ghibli.copy(questions = listOf(one.copy(tags = listOf("t".repeat(201))))),
        )
        for (pack in bad) {
            assertNotNull(ThemeSharing.problem(pack), pack.id + pack.name)
            engine.share("h", pack)
        }
        engine.shareTheme("h", "other-id", "Other", 1, false, ghibli)
        engine.shareTheme("h", "BAD ID", "Other", 1, false, null)
        assertEquals(emptyList(), host.last.sharedThemes)
        assertNull(ThemeSharing.problem(ghibli))
    }

    @Test
    fun `solo games share nothing`() = runTest {
        val engine = room(solo = true)
        val me = engine.seat("h")
        engine.share("h", ghibli)
        assertNull(me.last.sharedThemes)
    }

    @Test
    fun `a full size bundled theme fits`() {
        // 200 questions of ordinary length.
        assertNotNull(ThemeSharing.outgoing(pack("full", 50, Difficulty.entries), added = false).pack)
    }
}
