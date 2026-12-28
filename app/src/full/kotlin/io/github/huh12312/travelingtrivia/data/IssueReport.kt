package io.github.huh12312.travelingtrivia.data

private const val ISSUE_URL = "https://github.com/huh12312/traveling-trivia/issues/new"

/** A link that opens a new GitHub issue with the flagged questions filled in. */
fun FlagReport.issueUrl(flagged: List<FlaggedQuestion>): String = link(ISSUE_URL, "title", flagged)
