package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.core.model.Pack
import kotlinx.serialization.Serializable

/** Where the player's own themes were fetched from, by theme id. A theme from a file or from pasted text is not in it. */
@Serializable
data class ThemeSources(val themes: Map<String, ThemeSource> = emptyMap())

@Serializable
data class ThemeSource(
    /** The address of the text of the theme. */
    val link: String,
    /** Ids of questions added to the theme here since. They stay when a new version takes the place of the rest. */
    val added: Set<String> = emptySet(),
)

/** What adding a theme that somebody wrote came to. */
sealed interface ImportedTheme {
    val id: String
    val name: String

    /** A theme of its own, with this many questions. */
    data class New(override val id: String, override val name: String, val questions: Int) : ImportedTheme

    /** It took the place of what the same link gave before. */
    data class Updated(override val id: String, override val name: String, val change: ThemeChange) : ImportedTheme

    /** It comes with the app, which gained the [questions] it did not have; perhaps none. */
    data class Joined(override val id: String, override val name: String, val questions: Int) : ImportedTheme
}

/** How two versions of a theme differ. */
data class ThemeChange(
    val added: Int,
    val removed: Int,
    /** Questions that ask the same and differ in something else. */
    val changed: Int,
    /** Its name, the sentence about it or its category. */
    val heading: Boolean,
) {
    val any: Boolean get() = added > 0 || removed > 0 || changed > 0 || heading

    companion object {
        fun between(before: Pack, after: Pack): ThemeChange {
            val old = before.questions.associateBy { it.id }
            val new = after.questions.associateBy { it.id }
            return ThemeChange(
                added = (new.keys - old.keys).size,
                removed = (old.keys - new.keys).size,
                changed = new.count { (id, q) -> id in old && old[id] != q },
                heading = before.name != after.name || before.description != after.description || before.category != after.category,
            )
        }
    }
}
