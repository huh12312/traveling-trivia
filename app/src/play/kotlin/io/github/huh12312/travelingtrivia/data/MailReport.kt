package io.github.huh12312.travelingtrivia.data

const val REPORT_ADDRESS = "trivia@thebrutus.org"

/** A link that opens an email to the project with the flagged questions filled in. */
fun FlagReport.mailLink(flagged: List<FlaggedQuestion>): String = link("mailto:$REPORT_ADDRESS", "subject", flagged)
