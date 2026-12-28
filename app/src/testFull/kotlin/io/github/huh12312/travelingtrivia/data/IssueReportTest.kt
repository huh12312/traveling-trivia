package io.github.huh12312.travelingtrivia.data

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue

class IssueReportTest {
    private val report = FlagReport(
        FlagReport.Labels(
            title = "Question report", questionId = "Question", reason = "Reason", typed = "Typed", unknownReason = "No reason",
            stats = { seen, correct -> "Seen $seen, right $correct" }, allStats = "All stats:", more = { "...and $it more" }, reasonName = { it.name },
        ),
    )
    private val flagged = listOf(FlaggedQuestion("alpha/a-1", "alpha", "a-1", "Alpha", "Who is it?", FlagReason.MINE_COUNTS, "Bob", QuestionStats(3, 1)))

    @Test
    fun `the report is a new issue in the project`() {
        val link = report.issueUrl(flagged)
        assertTrue(link.startsWith("https://github.com/huh12312/traveling-trivia/issues/new?title=Question%20report&body="), link)
        assertContains(link, "alpha%2Fa-1")
    }
}
