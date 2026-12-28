package io.github.huh12312.travelingtrivia.data

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class ThemePromptTest {
    @Test
    fun `the prompt the app copies is the one in the guide`() {
        val guide = File("../docs/MAKE_A_THEME.md").readText().split("```")
        assertEquals(guide[3].trim(), File("src/main/res/raw/theme_prompt.txt").readText().trim())
    }
}
