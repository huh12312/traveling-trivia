package io.github.huh12312.travelingtrivia.ui.theme

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayLooksTest {
    private fun ids(folder: String) = File("../content/$folder").listFiles()!!.filter { it.extension == "json" }.map { it.nameWithoutExtension }

    @Test
    fun `there is a look for each theme in this edition and for no other`() =
        assertEquals(File("../content/play-packs.txt").readLines().filter { it.isNotBlank() }.toSet(), ThemePalettes.curatedIds)

    @Test
    fun `a theme that only the other edition comes with looks like any imported one`() {
        val more = ids("more/packs")
        assertEquals(35, more.size)
        val palettes = ThemePalettes.of((ids("packs") + more).map { it to it })
        for (id in more) assertNull(palettes[id].icon, id)
    }
}
