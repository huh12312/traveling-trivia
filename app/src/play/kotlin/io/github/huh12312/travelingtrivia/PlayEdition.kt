package io.github.huh12312.travelingtrivia

import android.app.Application
import android.content.Context
import io.github.huh12312.travelingtrivia.data.FlagReport
import io.github.huh12312.travelingtrivia.data.FlaggedQuestion
import io.github.huh12312.travelingtrivia.ui.help.sendByEmail
import io.github.huh12312.travelingtrivia.voice.StoreVoiceApp

fun createEdition(app: Application, container: AppContainer): Edition = PlayEdition(app, container)

/** The edition from Google Play. It gets everything through the store, and opens no pages but the project's own. */
class PlayEdition(app: Application, container: AppContainer) : Edition {
    override val voiceApp = StoreVoiceApp(app, container.scope, container.settings, voice = { container.voice })
    override val guide = Site.GUIDE

    /** The privacy policy says that a report is about the flagged questions. */
    override val reportsEveryQuestion = false

    override fun sendReport(context: Context, report: FlagReport, flagged: List<FlaggedQuestion>) = sendByEmail(context, report, flagged)
}
