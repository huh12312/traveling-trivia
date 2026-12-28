package io.github.huh12312.travelingtrivia.data

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MailReportTest {
    private val report = FlagReport(
        FlagReport.Labels(
            title = "Question report", questionId = "Question", reason = "Reason", typed = "Typed", unknownReason = "No reason",
            stats = { seen, correct -> "Seen $seen, right $correct" }, allStats = "All stats:", more = { "...and $it more" }, reasonName = { it.name },
        ),
    )
    private val flagged = listOf(FlaggedQuestion("alpha/a-1", "alpha", "a-1", "Alpha", "Who is it?", FlagReason.MINE_COUNTS, "Bob", QuestionStats(3, 1)))

    @Test
    fun `the report is an email to the project`() {
        val link = report.mailLink(flagged)
        assertTrue(link.startsWith("mailto:trivia@thebrutus.org?subject=Question%20report&body="), link)
        assertContains(link, "alpha%2Fa-1")
        assertFalse(link.contains('+'), "a mail app shows a plus as a plus")
    }
}
