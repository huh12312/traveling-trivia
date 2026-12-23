package io.github.huh12312.travelingtrivia.game

import io.github.huh12312.travelingtrivia.core.model.AnswerMode
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.data.LoadedPack
import io.github.huh12312.travelingtrivia.data.PackOrigin
import io.github.huh12312.travelingtrivia.data.QuestionProgress
import io.github.huh12312.travelingtrivia.data.pack
import io.github.huh12312.travelingtrivia.data.question
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QuickPlayTest {
    private val alpha = LoadedPack(pack("alpha", *(1..20).map { question("a-e-%03d".format(it)) }.toTypedArray(), name = "Alpha"), PackOrigin.BUNDLED)
    private val beta = LoadedPack(pack("beta", question("b-h-001", difficulty = Difficulty.HARD), name = "Beta"), PackOrigin.USER)
    private val last = GameConfig(listOf("alpha", "beta"), questionCount = 12, difficulties = setOf(Difficulty.EASY, Difficulty.HARD), answerMode = AnswerMode.MIXED, secondsPerQuestion = 30)

    @Test
    fun `the last settings come back as they were`() {
        assertEquals(QuickPlay(last, listOf("Alpha", "Beta"), 12), QuickPlay.from(last, listOf(alpha, beta), emptySet()))
    }

    @Test
    fun `themes that are gone are left out`() {
        val quick = QuickPlay.from(last, listOf(alpha), emptySet())!!
        assertEquals(listOf("alpha"), quick.config.packIds)
        assertEquals(listOf("Alpha"), quick.themeNames)
    }

    @Test
    fun `nothing to go by means no quick play`() {
        assertNull(QuickPlay.from(null, listOf(alpha), emptySet()))
        assertNull(QuickPlay.from(last, null, emptySet()))
        assertNull(QuickPlay.from(GameConfig(packIds = emptyList()), listOf(alpha), emptySet()))
        assertNull(QuickPlay.from(last.copy(packIds = listOf("gone")), listOf(alpha), emptySet()))
        assertNull(QuickPlay.from(last.copy(difficulties = setOf(Difficulty.EXPERT)), listOf(alpha, beta), emptySet()))
    }

    @Test
    fun `it promises only as many questions as there are`() {
        val flagged = (1..15).map { QuestionProgress.key("alpha", "a-e-%03d".format(it)) }.toSet()
        assertEquals(6, QuickPlay.from(last, listOf(alpha, beta), flagged)!!.questions)
        assertEquals(GameConfig.MAX_QUESTIONS, QuickPlay.from(last.copy(questionCount = 99), listOf(alpha, beta), emptySet())!!.config.questionCount)
    }

    @Test
    fun `theme names are listed by name whatever order they were picked in`() {
        val quick = QuickPlay.from(last.copy(packIds = listOf("beta", "alpha")), listOf(alpha, beta), emptySet())
        assertEquals(listOf("Alpha", "Beta"), quick?.themeNames)
        assertEquals(listOf("beta", "alpha"), quick?.config?.packIds)
    }
}
