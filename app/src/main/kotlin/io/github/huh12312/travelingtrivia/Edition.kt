package io.github.huh12312.travelingtrivia

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import io.github.huh12312.travelingtrivia.data.FlagReport
import io.github.huh12312.travelingtrivia.data.FlaggedQuestion
import io.github.huh12312.travelingtrivia.data.LoadedPack
import io.github.huh12312.travelingtrivia.ui.settings.SettingsSection
import io.github.huh12312.travelingtrivia.ui.theme.ThemeLook
import io.github.huh12312.travelingtrivia.voice.VoiceApp

/** The pages of the project's site that the app may open. */
object Site {
    private const val HOME = "https://huh12312.github.io/traveling-trivia"
    const val PRIVACY = "$HOME/privacy.html"
    const val GUIDE = "$HOME/make-a-theme.html"
}

/** A section of Settings that only some editions have. [id] is also what a route to it carries. */
class ExtraSettings(
    val id: String,
    @param:StringRes val title: Int,
    val icon: ImageVector,
    /** The section it stands above. */
    val before: SettingsSection,
    val content: @Composable () -> Unit,
)

/**
 * What the edition of the app that this is does in its own way, and what it has on top of the others. There is one for each place the
 * app is handed out, in src/full (GitHub) and src/play (Google Play), each with a `createEdition` of its own. The code here
 * knows nothing about what an edition adds: a part that must not be in an app is not in its source set, rather than switched off.
 *
 * Whatever makes games work together is not up to an edition: see `Net` and `CastChannel`.
 */
interface Edition {
    /** The app with the better voice, under the name this edition knows it by. */
    val voiceApp: VoiceApp

    /** Where "How to write a theme" leads. */
    val guide: String

    /** Looks for bundled themes that not every edition has, by theme id. */
    val looks: Map<String, ThemeLook> get() = emptyMap()

    val extraSettings: List<ExtraSettings> get() = emptyList()

    /** Whether "Share report" ends with the numbers of every question asked, or keeps to the flagged ones. */
    val reportsEveryQuestion: Boolean

    /** The button under "Share report": opens something with [flagged] filled in, for the player to send. */
    fun sendReport(context: Context, report: FlagReport, flagged: List<FlaggedQuestion>)

    fun onForeground() = Unit
    fun onBackground() = Unit

    /** Screens of its own. */
    fun NavGraphBuilder.screens(nav: NavHostController) = Unit

    /** What to say about Home's Settings button when something is waiting there; it then has a mark. */
    @Composable
    fun settingsNote(): String? = null

    /** Above the buttons on Home. [open] takes a route. */
    @Composable
    fun HomeBanner(open: (route: String) -> Unit) = Unit

    /** Above all of Settings. [selected] is the id of the section on screen, if there is only one; [open] takes an id. */
    @Composable
    fun SettingsBanner(selected: String?, modifier: Modifier, open: (id: String) -> Unit) = Unit

    /** Further ways to add a theme, first in the list. [open] takes a route. */
    @Composable
    fun AddThemeChoices(open: (route: String) -> Unit) = Unit

    /** Further things to do with a theme, on its details. [open] takes a route. */
    @Composable
    fun ThemeActions(pack: LoadedPack, open: (route: String) -> Unit) = Unit
}
