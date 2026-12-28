package io.github.huh12312.travelingtrivia.core.pack

import io.github.huh12312.travelingtrivia.core.BundledPacks
import io.github.huh12312.travelingtrivia.core.model.PackCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/** Every pack that ships with an edition of the app must load and pass the validator. */
class BundledPacksTest {
    private val packs = BundledPacks.files

    @Test
    fun `sports and leisure is a sports theme`() {
        assertEquals(PackCategory.SPORTS, PackCategory.of(PackJson.decode(packs.single { it.name == "sports-and-leisure.json" }.readText()).category))
    }

    /** Raise the number along with a new pack. */
    @Test
    fun `the two folders hold all the packs, each once`() {
        assertEquals(69, packs.size)
        assertEquals(packs.size, packs.map { it.name }.toSet().size)
    }

    @Test
    fun `the first folder holds what the Google Play edition may contain, and nothing else`() {
        assertEquals(BundledPacks.playList, BundledPacks.packsIn(BundledPacks.folders.first()).map { it.nameWithoutExtension }.sorted())
        assertEquals(34, BundledPacks.playList.size)
    }

    @Test
    fun `every bundled pack is valid`() {
        val problems = mutableListOf<String>()
        for (file in packs) {
            val pack = try {
                PackJson.decode(file.readText())
            } catch (e: Exception) {
                problems += "${file.name}: does not parse: ${e.message?.lineSequence()?.firstOrNull()}"
                continue
            }
            if (pack.id != file.nameWithoutExtension) problems += "${file.name}: pack id '${pack.id}' does not match the file name"
            if (pack.questions.isEmpty()) problems += "${file.name}: no questions"
            if (PackCategory.of(pack.category) == null) problems += "${file.name}: missing or unknown category '${pack.category}'"
            PackValidator.validate(pack).forEach { problems += "${file.name}: ${it.questionId}: ${it.message}" }
        }
        if (problems.isNotEmpty()) fail("${problems.size} problem(s) in bundled packs:\n" + problems.take(60).joinToString("\n"))
    }
}
