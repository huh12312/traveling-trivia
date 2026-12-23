package io.github.huh12312.travelingtrivia.game

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.data.LoadedPack
import io.github.huh12312.travelingtrivia.data.QuestionProgress
import io.github.huh12312.travelingtrivia.data.ThemeCatalog

/** What "Quick play" on Home would start. */
data class QuickPlay(val config: GameConfig, val themeNames: List<String>, val questions: Int) {
    companion object {
        /**
         * Restores the last-used settings, or null when there are none to go by: nothing has been played yet,
         * every theme used last time is gone, or nothing is left to ask.
         */
        fun from(last: GameConfig?, installed: List<LoadedPack>?, flagged: Set<String>): QuickPlay? {
            if (last == null || installed == null) return null
            val packs = last.packIds.distinct().mapNotNull { id -> installed.firstOrNull { it.id == id } }
            if (packs.isEmpty()) return null
            val config = last.copy(
                packIds = packs.map { it.id },
                questionCount = last.questionCount.coerceIn(GameConfig.MIN_QUESTIONS, GameConfig.MAX_QUESTIONS),
            )
            val available = availableQuestions(packs, config.difficulties, flagged)
            if (available == 0) return null
            return QuickPlay(config, packs.sortedWith(ThemeCatalog.byName).map { it.name }, minOf(available, config.questionCount))
        }
    }
}

/** Questions these themes can supply at [difficulties] on this device, leaving out the flagged ones. */
fun availableQuestions(packs: List<LoadedPack>, difficulties: Set<Difficulty>, flagged: Set<String>): Int {
    val levels = difficulties.ifEmpty { Difficulty.entries.toSet() }
    return packs.sumOf { p -> QuestionProgress.withoutFlagged(p.pack, flagged).questions.count { it.difficulty in levels } }
}
