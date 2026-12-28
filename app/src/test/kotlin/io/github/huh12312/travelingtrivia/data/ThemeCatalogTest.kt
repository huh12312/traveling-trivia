package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.core.model.PackCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThemeCatalogTest {
    private fun bundled(name: String, category: String?) =
        LoadedPack(pack(PackMerge.slug(name), question("q-e-001"), name = name).copy(category = category), PackOrigin.BUNDLED)

    private fun own(name: String, category: String? = null) =
        LoadedPack(pack(PackMerge.slug(name), question("q-e-001"), name = name).copy(category = category), PackOrigin.USER)

    private val installed = listOf(
        bundled("The Matrix", "movies"),
        bundled("Marvel Movies", "movies"),
        bundled("Lord of the Rings", "movies"),
        bundled("Pokémon", "games"),
        bundled("Super Mario", "games"),
        bundled("The Legend of Zelda", "games"),
        bundled("Futurama", "animation"),
        bundled("The Big Bang Theory", "tv"),
        bundled("Classic Rock", "music"),
        bundled("Sports & Leisure", "sports"),
        bundled("Artificial Intelligence", "knowledge"),
        bundled("Corporate America", "business"),
        own("grandma's kitchen"),
        own("Birds"),
    )
    private val labels = mapOf(
        ThemeGroup.MINE to "My themes", ThemeGroup.ANIMATION to "Animation", ThemeGroup.MOVIES to "Movies & pop culture",
        ThemeGroup.TV to "TV shows", ThemeGroup.GAMES to "Video games",
        ThemeGroup.MUSIC to "Music", ThemeGroup.SPORTS to "Sports", ThemeGroup.KNOWLEDGE to "Knowledge",
        ThemeGroup.BUSINESS to "Business & money", ThemeGroup.OTHER to "More themes",
    )

    private fun search(query: String) = ThemeCatalog.search(installed, query, labels::getValue).map { it.name }

    @Test
    fun `sections come in a fixed order with own themes first and empty ones left out`() {
        val sections = ThemeCatalog.sections(installed.shuffled())
        assertEquals(
            listOf(
                ThemeGroup.MINE, ThemeGroup.ANIMATION, ThemeGroup.MOVIES, ThemeGroup.TV, ThemeGroup.GAMES, ThemeGroup.MUSIC, ThemeGroup.SPORTS,
                ThemeGroup.KNOWLEDGE, ThemeGroup.BUSINESS,
            ),
            sections.map { it.group },
        )
        assertEquals(installed.size, sections.sumOf { it.packs.size })
        assertFalse(ThemeCatalog.sections(installed.filter { it.origin == PackOrigin.BUNDLED }).any { it.group == ThemeGroup.MINE })
        assertEquals(emptyList(), ThemeCatalog.sections(emptyList()))
    }

    @Test
    fun `every category has a heading, in the same order`() {
        assertEquals(PackCategory.entries.toList(), ThemeGroup.entries.mapNotNull { it.category })
    }

    @Test
    fun `a category without themes has no section`() {
        val groups = ThemeCatalog.sections(installed.filter { it.pack.category != "music" }).map { it.group }
        assertFalse(ThemeGroup.MUSIC in groups)
        assertTrue(ThemeGroup.SPORTS in groups)
    }

    @Test
    fun `themes sort by name without case, accents or a leading The`() {
        val sections = ThemeCatalog.sections(installed).associate { it.group to it.packs.map(LoadedPack::name) }
        assertEquals(listOf("Birds", "grandma's kitchen"), sections[ThemeGroup.MINE])
        assertEquals(listOf("Lord of the Rings", "Marvel Movies", "The Matrix"), sections[ThemeGroup.MOVIES])
        assertEquals(listOf("The Legend of Zelda", "Pokémon", "Super Mario"), sections[ThemeGroup.GAMES])
        val names = listOf("The", "Éclairs", "Theatre", "Eagles").map { own(it) }.sortedWith(ThemeCatalog.byName).map { it.name }
        assertEquals(listOf("Eagles", "Éclairs", "The", "Theatre"), names)
    }

    @Test
    fun `an own theme is under My themes unless it names a heading, and an unknown category still shows`() {
        assertEquals(ThemeGroup.MINE, ThemeCatalog.groupOf(own("Birds")))
        assertEquals(ThemeGroup.MINE, ThemeCatalog.groupOf(own("From the future", "podcasts")))
        assertEquals(ThemeGroup.KNOWLEDGE, ThemeCatalog.groupOf(own("Rivers of the world", "knowledge")))
        assertEquals(ThemeGroup.OTHER, ThemeCatalog.groupOf(bundled("From the future", "podcasts")))
        assertEquals(ThemeGroup.OTHER, ThemeCatalog.groupOf(bundled("No category", null)))
    }

    @Test
    fun `a heading comes after the headings and unfolded themes before it`() {
        val sections = ThemeCatalog.sections(installed)
        fun index(group: ThemeGroup, vararg collapsed: ThemeGroup) = ThemeCatalog.headerIndex(sections, collapsed.toSet(), group)
        assertEquals(0, index(ThemeGroup.MINE))
        assertEquals(3, index(ThemeGroup.ANIMATION))
        assertEquals(5, index(ThemeGroup.MOVIES))
        assertEquals(3, index(ThemeGroup.MOVIES, ThemeGroup.MINE))
        // Its own state and that of later sections make no difference.
        assertEquals(5, index(ThemeGroup.MOVIES, ThemeGroup.MOVIES, ThemeGroup.GAMES))
        assertEquals(sections.size - 1, index(ThemeGroup.BUSINESS, *ThemeGroup.entries.toTypedArray()))
    }

    @Test
    fun `search ignores case and accents and finds any word`() {
        assertEquals(listOf("Pokémon"), search("POKEMON"))
        assertEquals(listOf("Pokémon"), search("poké"))
        assertEquals(listOf("Lord of the Rings"), search("rings"))
        assertEquals(listOf("The Big Bang Theory"), search("  theory  big "))
        assertEquals(listOf("grandma's kitchen"), search("grandmas"))
        assertEquals(listOf("grandma's kitchen"), search("grandma’s"))
        assertEquals(emptyList(), search("big zelda"))
        assertEquals(emptyList(), search("podcast"))
    }

    @Test
    fun `search matches from the start of a word`() {
        // "Animation" has "mat" in it.
        assertEquals(listOf("The Matrix"), search("mat"))
        assertEquals(listOf("Super Mario", "Marvel Movies").sorted(), search("mar").sorted())
    }

    @Test
    fun `search finds categories and initials`() {
        assertEquals(listOf("The Legend of Zelda", "Pokémon", "Super Mario"), search("video"))
        assertEquals(listOf("The Big Bang Theory"), search("tv"))
        assertEquals(listOf("Classic Rock"), search("music"))
        assertEquals(listOf("Sports & Leisure"), search("sports"))
        assertEquals(listOf("The Legend of Zelda"), search("games zelda"))
        assertEquals(listOf("Artificial Intelligence"), search("ai"))
        assertEquals(listOf("Lord of the Rings"), search("LOTR"))
        assertEquals(listOf("The Big Bang Theory"), search("bbt"))
        assertEquals(listOf("The Big Bang Theory"), search("tbbt"))
    }

    @Test
    fun `nothing to search for matches everything`() {
        for (query in listOf("", "   ", "&!")) {
            assertFalse(ThemeCatalog.isSearch(query))
            assertEquals(installed.size, search(query).size)
        }
        assertTrue(ThemeCatalog.isSearch("a"))
    }
}
