package io.github.huh12312.travelingtrivia.core.model

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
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

/** What kind of theme a bundled pack is, by the key its file uses. Listed in the order the app shows them. */
enum class PackCategory(val key: String) {
    ANIMATION("animation"),
    MOVIES("movies"),
    TV("tv"),
    GAMES("games"),
    MUSIC("music"),
    SPORTS("sports"),
    KNOWLEDGE("knowledge"),
    BUSINESS("business"),
    ;

    companion object {
        /** Null for no category, and for one that only a newer version of the app knows. */
        fun of(key: String?): PackCategory? = entries.firstOrNull { it.key == key }
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Pack(
    val id: String,
    val name: String,
    /**
     * A [PackCategory] key. Text, so that a pack with a key this build does not know still loads. Themes made on a device
     * have none, and are then written exactly as they were before this field existed.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val category: String? = null,
    val description: String = "",
    val version: Int = 1,
    val questions: List<Question>,
)
