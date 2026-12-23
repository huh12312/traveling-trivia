package io.github.huh12312.travelingtrivia.core.pack

import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.PackCategory
import io.github.huh12312.travelingtrivia.core.net.Protocol
import io.github.huh12312.travelingtrivia.core.pack
import io.github.huh12312.travelingtrivia.core.share.ThemeSharing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class PackCategoryTest {
    private val theme = pack("studio-ghibli", 2)

    @Test
    fun `a category is read and written back`() {
        val text = PackJson.encode(theme.copy(category = "tv"))
        assertEquals("tv", PackJson.decode(text).category)
        assertEquals(PackCategory.TV, PackCategory.of("tv"))
        assertEquals(PackCategory.MUSIC, PackCategory.of(PackJson.decode(PackJson.encode(theme.copy(category = "music"))).category))
        assertEquals(PackCategory.SPORTS, PackCategory.of(PackJson.decode(PackJson.encode(theme.copy(category = "sports"))).category))
    }

    @Test
    fun `categories are listed in the order the app shows them`() {
        assertEquals(listOf("animation", "movies", "tv", "games", "music", "sports", "knowledge", "business"), PackCategory.entries.map { it.key })
    }

    @Test
    fun `packs without one, or with one from a newer version, still load`() {
        assertNull(PackJson.decode("""{"id":"a","name":"A","questions":[]}""").category)
        val newer = PackJson.decode("""{"id":"a","name":"A","category":"podcasts","questions":[]}""")
        assertEquals("podcasts", newer.category)
        assertNull(PackCategory.of(newer.category))
        assertNull(PackCategory.of(null))
    }

    @Test
    fun `a theme without one looks the same as before to files, friends and old builds`() {
        assertFalse("category" in PackJson.encode(theme))
        assertFalse("category" in Protocol.json.encodeToString(Pack.serializer(), theme))
    }

    @Test
    fun `a category does not stop a theme from being shared`() {
        assertNull(ThemeSharing.problem(theme.copy(category = "tv")))
        assertNull(ThemeSharing.problem(theme.copy(category = "podcasts")))
    }
}
