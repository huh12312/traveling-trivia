package io.github.huh12312.travelingtrivia.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** See content/SCHEMA.md for the pack file format these classes mirror. */
@Serializable
enum class Difficulty {
    @SerialName("easy") EASY,
    @SerialName("medium") MEDIUM,
    @SerialName("hard") HARD,
    @SerialName("expert") EXPERT,
}

@Serializable
data class Question(
    val id: String,
    val difficulty: Difficulty,
    val prompt: String,
    /** Canonical correct answer; also the correct multiple-choice option. */
    val answer: String,
    /** Other strings accepted in fill-in mode. */
    val aliases: List<String> = emptyList(),
    /** Exactly three wrong multiple-choice options. */
    val distractors: List<String>,
    /** False when the answer is unfair to type; such questions are always multiple choice. */
    val fillIn: Boolean = true,
    val explanation: String = "",
    val tags: List<String> = emptyList(),
)

@Serializable
data class Pack(
    val id: String,
    val name: String,
    val description: String = "",
    val version: Int = 1,
    val questions: List<Question>,
)
