package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuestionProgressTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val direct = Executor { it.run() }
    private fun store(file: File = File(tmp.root, "progress.json")) = QuestionProgress(file, direct)

    @Test
    fun `flags and seen questions survive a restart`() {
        val file = File(tmp.root, "progress.json")
        store(file).apply {
            flag("alpha", "a-e-001", FlagNote(FlagReason.UNCLEAR, "What is one?"))
            markSeen("alpha", "a-e-002")
        }
        val again = store(file)
        assertTrue(again.isFlagged("alpha", "a-e-001", "What is one?"))
        assertEquals(setOf("alpha/a-e-002"), again.seen)
    }

    @Test
    fun `a corrupt file starts empty instead of crashing`() {
        val file = File(tmp.root, "progress.json").apply { writeText("not json at all") }
        val s = store(file)
        assertTrue(s.flagged.isEmpty())
        s.markSeen("alpha", "a-e-001")
        assertEquals(setOf("alpha/a-e-001"), store(file).seen)
    }

    @Test
    fun `flagging by prompt works when the question id is unknown`() {
        val s = store()
        s.flag("friends-pack", null, FlagNote(FlagReason.UNCLEAR, "Who painted the Mona Lisa?"))
        assertTrue(s.isFlagged("friends-pack", null, "who painted the mona lisa"))
        assertTrue(s.isFlagged("friends-pack", "x-e-009", "Who painted the Mona Lisa?"))
        assertFalse(s.isFlagged("other-pack", null, "Who painted the Mona Lisa?"))

        s.unflag("friends-pack", null, "Who painted the Mona Lisa?")
        assertFalse(s.isFlagged("friends-pack", null, "Who painted the Mona Lisa?"))
    }

    @Test
    fun `unflagging clears a flag however it was recorded`() {
        val s = store()
        s.flag("alpha", null, FlagNote(FlagReason.UNCLEAR, "What is one?"))
        s.unflag("alpha", "a-e-001", "What is one?")
        assertTrue(s.flagged.isEmpty())
    }

    @Test
    fun `flagged questions are removed from the pack by id or by prompt`() {
        val p = pack("alpha", question("a-e-001"), question("a-e-002", prompt = "Who painted the Mona Lisa?"), question("a-e-003"))
        val flagged = setOf(QuestionProgress.key("alpha", "a-e-001"), QuestionProgress.promptKey("alpha", "who painted the mona lisa"))
        assertEquals(listOf("a-e-003"), QuestionProgress.withoutFlagged(p, flagged).questions.map { it.id })
        assertEquals(3, QuestionProgress.withoutFlagged(p, emptySet()).questions.size)
        // A flag on another pack's question with the same id does not leak across.
        assertEquals(3, QuestionProgress.withoutFlagged(p, setOf(QuestionProgress.key("beta", "a-e-001"))).questions.size)
    }

    @Test
    fun `seen ids pass through while enough fresh questions remain`() {
        val p = pack("alpha", *(1..10).map { question("a-e-%03d".format(it)) }.toTypedArray())
        val pool = QuestionProgress.pool(listOf(p), setOf(Difficulty.EASY))
        val seen = (1..5).map { QuestionProgress.key("alpha", "a-e-%03d".format(it)) }.toSet()

        val plan = QuestionProgress.planSeen(pool, seen, wanted = 5)
        assertEquals(seen, plan.seenKeys)
        assertTrue(plan.forget.isEmpty())
    }

    @Test
    fun `an exhausted selection is reset after this game`() {
        val p = pack("alpha", *(1..10).map { question("a-e-%03d".format(it)) }.toTypedArray())
        val pool = QuestionProgress.pool(listOf(p), setOf(Difficulty.EASY))
        val seen = (1..8).map { QuestionProgress.key("alpha", "a-e-%03d".format(it)) }.toSet() + "beta/b-e-001"

        val plan = QuestionProgress.planSeen(pool, seen, wanted = 5)
        // Still told what was seen, so the two fresh ones are drawn first...
        assertEquals(8, plan.seenKeys.size)
        // ...and only this selection's history is wiped; other themes keep theirs.
        assertEquals(plan.seenKeys, plan.forget)
        assertFalse("beta/b-e-001" in plan.forget)
    }

    @Test
    fun `asking for more than the pool holds is not treated as exhaustion`() {
        val p = pack("alpha", question("a-e-001"), question("a-e-002"), question("a-e-003"))
        val pool = QuestionProgress.pool(listOf(p), setOf(Difficulty.EASY))
        assertTrue(QuestionProgress.planSeen(pool, emptySet(), wanted = 30).forget.isEmpty())
        val allButOne = setOf("alpha/a-e-001", "alpha/a-e-002")
        assertEquals(allButOne, QuestionProgress.planSeen(pool, allButOne, wanted = 30).forget)
    }

    @Test
    fun `the pool only holds the chosen difficulties`() {
        val p = pack("alpha", question("a-e-001"), question("a-h-001", difficulty = Difficulty.HARD))
        assertEquals(listOf("a-h-001"), QuestionProgress.pool(listOf(p), setOf(Difficulty.HARD)).map { it.second.id })
    }

    @Test
    fun `forgetting a pack removes its flags and history only`() {
        val s = store()
        s.flag("alpha", "a-e-001", FlagNote(FlagReason.UNCLEAR, "One?"))
        s.markSeen("alpha", "a-e-002")
        s.markSeen("alphabet", "ab-e-001")
        s.forgetPack("alpha")
        assertTrue(s.flagged.isEmpty())
        assertEquals(setOf("alphabet/ab-e-001"), s.seen)
    }

    @Test
    fun `the reason, the typed answer and the numbers survive a restart`() {
        val file = File(tmp.root, "progress.json")
        val note = FlagNote(FlagReason.MINE_COUNTS, "One?", "Alpha", typed = "uno")
        store(file).apply {
            flag("alpha", "a-e-001", note)
            markSeen("alpha", "a-e-001", correct = false)
            markSeen("alpha", "a-e-001", correct = true)
            markSeen("alpha", "a-e-002") // only watched
        }
        val again = store(file).state.value
        assertEquals(mapOf("alpha/a-e-001" to note), again.notes)
        assertEquals(mapOf("alpha/a-e-001" to QuestionStats(seen = 2, correct = 1)), again.stats)
        assertEquals(setOf("alpha/a-e-001", "alpha/a-e-002"), again.seen)
    }

    @Test
    fun `files from before reasons and numbers still load`() {
        val file = File(tmp.root, "progress.json").apply { writeText("""{"flagged":["alpha/a-e-001"],"seen":["alpha/a-e-002"]}""") }
        val s = store(file)
        assertEquals(setOf("alpha/a-e-001"), s.flagged)
        assertEquals(setOf("alpha/a-e-002"), s.seen)
        assertTrue(s.state.value.notes.isEmpty())
    }

    @Test
    fun `starting a new cycle keeps the numbers, taking a flag back drops its reason`() {
        val s = store()
        s.markSeen("alpha", "a-e-001", correct = true)
        s.forgetSeen(setOf("alpha/a-e-001"))
        assertEquals(QuestionStats(1, 1), s.state.value.stats["alpha/a-e-001"])
        s.flag("alpha", "a-e-001", FlagNote(FlagReason.UNCLEAR, "One?"))
        s.unflag("alpha", "a-e-001", "One?")
        assertTrue(s.state.value.notes.isEmpty())
    }
}
