package io.github.huh12312.travelingtrivia.ui.game

import androidx.annotation.ArrayRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringArrayResource
import io.github.huh12312.travelingtrivia.R

/** Which pool of verdict wordings a reveal draws from. */
enum class PhrasePool(@param:ArrayRes val res: Int) {
    CORRECT(R.array.phrases_correct),
    CLOSE(R.array.phrases_close),
    STREAK(R.array.phrases_streak),
    WRONG(R.array.phrases_wrong),
    TIME_UP(R.array.phrases_time_up),
    WATCHED(R.array.phrases_watched),
}

object Phrases {
    fun poolFor(verdict: Verdict, streak: Int, close: Boolean): PhrasePool = when (verdict) {
        Verdict.CORRECT -> when {
            close -> PhrasePool.CLOSE
            streak >= STREAK_FROM -> PhrasePool.STREAK
            else -> PhrasePool.CORRECT
        }
        Verdict.WRONG -> PhrasePool.WRONG
        Verdict.NO_ANSWER -> PhrasePool.TIME_UP
        Verdict.WATCHED -> PhrasePool.WATCHED
    }

    /**
     * Which of [size] phrases goes with a question. It depends on nothing but the question and the pool (string
     * hashes are the same on every device), so a room agrees on it and redrawing the screen never changes it.
     */
    fun index(questionId: String, pool: PhrasePool, size: Int): Int =
        if (size <= 0) 0 else Math.floorMod("${pool.name}/$questionId".hashCode(), size)
}

@Composable
fun verdictPhrase(questionId: String, pool: PhrasePool): String {
    val phrases = stringArrayResource(pool.res)
    return phrases[Phrases.index(questionId, pool, phrases.size)]
}
