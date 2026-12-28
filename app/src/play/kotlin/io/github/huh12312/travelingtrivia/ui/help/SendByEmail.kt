package io.github.huh12312.travelingtrivia.ui.help

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import io.github.huh12312.travelingtrivia.data.FlagReport
import io.github.huh12312.travelingtrivia.data.FlaggedQuestion
import io.github.huh12312.travelingtrivia.data.REPORT_ADDRESS
import io.github.huh12312.travelingtrivia.data.mailLink

/** Opens a draft in the player's email app. Without one, the report goes to the share sheet, addressed in case they pick an email app there. */
internal fun sendByEmail(context: Context, report: FlagReport, flagged: List<FlaggedQuestion>) = try {
    context.startActivity(Intent(Intent.ACTION_SENDTO, report.mailLink(flagged).toUri()))
} catch (_: ActivityNotFoundException) {
    shareReport(context, report.title, report.text(flagged, emptyMap()), to = REPORT_ADDRESS)
}
