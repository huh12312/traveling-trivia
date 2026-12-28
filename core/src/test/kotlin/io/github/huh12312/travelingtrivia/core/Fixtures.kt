package io.github.huh12312.travelingtrivia.core

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import java.io.File

fun question(
    id: String,
    difficulty: Difficulty = Difficulty.MEDIUM,
    answer: String = "Right $id",
    aliases: List<String> = emptyList(),
    distractors: List<String> = listOf("Wrong A $id", "Wrong B $id", "Wrong C $id"),
    fillIn: Boolean = true,
) = Question(
    id = id,
    difficulty = difficulty,
    prompt = "What is the answer to $id?",
    answer = answer,
    aliases = aliases,
    distractors = distractors,
    fillIn = fillIn,
    explanation = "Because $id.",
)

/** A pack with [perLevel] questions at each of [levels]; ids look like `<id>-EASY-3`. */
fun pack(
    id: String,
    perLevel: Int,
    levels: List<Difficulty> = Difficulty.entries,
    fillIn: (Int) -> Boolean = { true },
) = Pack(
    id = id,
    name = "Pack $id",
    questions = levels.flatMap { level -> (0 until perLevel).map { i -> question("$id-$level-$i", level, fillIn = fillIn(i)) } },
)

fun multipleChoice(q: Question, packId: String = "p") =
    GameQuestion(q, packId, "Pack $packId", QuestionKind.MULTIPLE_CHOICE, (q.distractors + q.answer).sorted())

fun typed(q: Question, packId: String = "p") = GameQuestion(q, packId, "Pack $packId", QuestionKind.FILL_IN)

/** The packs that ship with the app, from both folders: content/packs and content/more/packs. */
object BundledPacks {
    val folders: List<File> = property("packs.dirs").split(File.pathSeparator).map(::File)

    /** By name. */
    val files: List<File> = folders.flatMap(::packsIn).sortedBy { it.name }

    /** The ids allowed in the Google Play edition. */
    val playList: List<String> = File(property("packs.play")).readLines().filter { it.isNotBlank() }

    fun packsIn(folder: File): List<File> = folder.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty().toList()

    private fun property(name: String) = System.getProperty(name) ?: error("system property $name is not set")
}
