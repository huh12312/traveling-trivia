package io.github.huh12312.travelingtrivia.core.pack

import io.github.huh12312.travelingtrivia.core.model.PackCategory
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** Every pack shipped in content/packs must load and pass the validator. */
class BundledPacksTest {
    private val dir = File(System.getProperty("packs.dir") ?: error("system property packs.dir is not set"))

    @Test
    fun `sports and leisure is a sports theme`() {
        assertEquals(PackCategory.SPORTS, PackCategory.of(PackJson.decode(File(dir, "sports-and-leisure.json").readText()).category))
    }

    @Test
    fun `every bundled pack is valid`() {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }
        assertTrue(files.isNotEmpty(), "no packs found in $dir")
        val problems = mutableListOf<String>()
        for (file in files) {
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
