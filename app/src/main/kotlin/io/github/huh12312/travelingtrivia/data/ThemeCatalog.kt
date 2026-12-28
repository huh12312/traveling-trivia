package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.core.model.PackCategory
import java.text.Normalizer
import java.util.Locale

/** The headings themes are listed under, in the order they are shown. */
enum class ThemeGroup(val category: PackCategory? = null) {
    /** Everything made or saved on this device, except a theme whose author named one of the headings below. */
    MINE,
    ANIMATION(PackCategory.ANIMATION),
    MOVIES(PackCategory.MOVIES),
    TV(PackCategory.TV),
    GAMES(PackCategory.GAMES),
    MUSIC(PackCategory.MUSIC),
    SPORTS(PackCategory.SPORTS),
    KNOWLEDGE(PackCategory.KNOWLEDGE),
    BUSINESS(PackCategory.BUSINESS),

    /** A bundled theme without a category this build knows. The tests keep that from shipping. */
    OTHER,
}

data class ThemeSection(val group: ThemeGroup, val packs: List<LoadedPack>)

/** Sorting, grouping and searching themes. Pure, so it can be tested without a screen. */
object ThemeCatalog {
    private val marks = Regex("\\p{M}+")
    private val apostrophes = Regex("['\u2018\u2019]")
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    /** By name, ignoring case, accents and a leading "The". */
    val byName: Comparator<LoadedPack> = compareBy<LoadedPack>({ sortKey(it.name) }, { it.name }, { it.id })

    fun groupOf(pack: LoadedPack): ThemeGroup = groupOf(pack.pack.category) ?: when (pack.origin) {
        PackOrigin.USER -> ThemeGroup.MINE
        PackOrigin.BUNDLED -> ThemeGroup.OTHER
    }

    /** The heading of a [PackCategory] key; null for none, or one this build does not know. */
    fun groupOf(category: String?): ThemeGroup? = PackCategory.of(category)?.let { c -> ThemeGroup.entries.first { it.category == c } }

    /** Every group that has a theme, in display order, each sorted by name. */
    fun sections(packs: List<LoadedPack>): List<ThemeSection> =
        packs.groupBy(::groupOf).toSortedMap().map { (group, themes) -> ThemeSection(group, themes.sortedWith(byName)) }

    /** Where [group]'s heading is in a list of every section's heading and themes, when [collapsed] ones show no themes. */
    fun headerIndex(sections: List<ThemeSection>, collapsed: Set<ThemeGroup>, group: ThemeGroup): Int =
        sections.takeWhile { it.group != group }.sumOf { 1 + if (it.group in collapsed) 0 else it.packs.size }

    /** False for a query with nothing to look for in it, such as spaces. */
    fun isSearch(query: String): Boolean = words(query).isNotEmpty()

    /**
     * The themes matching [query], by name. Every word typed has to start a word of the theme's name or of its group's
     * [label], or be the name's initials ("ai", "lotr").
     */
    fun search(packs: List<LoadedPack>, query: String, label: (ThemeGroup) -> String): List<LoadedPack> {
        val wanted = words(query)
        return packs.filter { pack ->
            val name = words(pack.name)
            val targets = name + words(label(groupOf(pack)))
            val initials = setOf(name, withoutArticle(name)).filter { it.size > 1 }.map { w -> w.joinToString("") { it.take(1) } }
            wanted.all { typed -> targets.any { it.startsWith(typed) } || typed in initials }
        }.sortedWith(byName)
    }

    private fun sortKey(name: String): String = withoutArticle(words(name)).joinToString(" ")

    private fun withoutArticle(words: List<String>) = if (words.size > 1 && words[0] == "the") words.drop(1) else words

    private fun words(text: String): List<String> =
        Normalizer.normalize(text, Normalizer.Form.NFKD)
            .replace(marks, "")
            .replace(apostrophes, "")
            .lowercase(Locale.ROOT)
            .split(separators)
            .filter { it.isNotEmpty() }
}
