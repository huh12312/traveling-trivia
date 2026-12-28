package io.github.huh12312.travelingtrivia

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import io.github.huh12312.travelingtrivia.data.ApiKeyStore
import io.github.huh12312.travelingtrivia.data.FlagReport
import io.github.huh12312.travelingtrivia.data.FlaggedQuestion
import io.github.huh12312.travelingtrivia.data.FullSettings
import io.github.huh12312.travelingtrivia.data.LoadedPack
import io.github.huh12312.travelingtrivia.data.issueUrl
import io.github.huh12312.travelingtrivia.game.GameUi
import io.github.huh12312.travelingtrivia.game.GenerationHolder
import io.github.huh12312.travelingtrivia.game.GenerationUi
import io.github.huh12312.travelingtrivia.llm.LlmClient
import io.github.huh12312.travelingtrivia.llm.QuestionGenerators
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.openOutside
import io.github.huh12312.travelingtrivia.ui.create.CreateThemeScreen
import io.github.huh12312.travelingtrivia.ui.home.GenerationBanner
import io.github.huh12312.travelingtrivia.ui.nav.Routes
import io.github.huh12312.travelingtrivia.ui.settings.AiSection
import io.github.huh12312.travelingtrivia.ui.settings.SettingsSection
import io.github.huh12312.travelingtrivia.ui.settings.UpdateBanner
import io.github.huh12312.travelingtrivia.ui.settings.UpdatesSection
import io.github.huh12312.travelingtrivia.ui.theme.MoreLooks
import io.github.huh12312.travelingtrivia.ui.themes.AddThemeChoice
import io.github.huh12312.travelingtrivia.update.AppUpdater
import io.github.huh12312.travelingtrivia.update.GitHubClient
import io.github.huh12312.travelingtrivia.update.PackageReader
import io.github.huh12312.travelingtrivia.update.SessionInstaller
import io.github.huh12312.travelingtrivia.update.UpdateFiles
import io.github.huh12312.travelingtrivia.voice.VoicePack
import java.io.File

fun createEdition(app: Application, container: AppContainer): Edition = FullEdition(app, container)

/** For the parts of this edition that Android or a screen starts, and that have to find it. */
internal val AppContainer.full: FullEdition get() = edition as FullEdition

/** The edition from GitHub: updates itself, writes questions with AI, fetches the voice pack, and comes with every theme. */
class FullEdition(app: Application, private val container: AppContainer) : Edition {
    internal val scope = container.scope
    val settings = FullSettings(container.settings.store, scope)

    /** Lazy: touching the Android Keystore is not free, and most launches never need it. */
    val apiKeys: ApiKeyStore by lazy { ApiKeyStore.create(app) }
    val llmClient: LlmClient by lazy { QuestionGenerators.client() }
    private val generator by lazy { QuestionGenerators.create() }
    val generation = GenerationHolder(scope, { generator }, settings, { apiKeys }, container.packs)

    /** Closing the app would spoil it. */
    private fun busy() = container.game.ui.value !is GameUi.Idle || generation.ui.value is GenerationUi.Running

    val installedVersion: String = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
    val updater = AppUpdater(
        scope = scope,
        installedVersion = { installedVersion },
        server = GitHubClient(),
        files = UpdateFiles(File(app.cacheDir, "updates")),
        reader = PackageReader(app),
        installer = SessionInstaller(app),
        memory = settings,
        busy = ::busy,
    )
    val voicePack = VoicePack(app, scope, container.settings, settings, voice = { container.voice }, busy = ::busy)

    override val voiceApp get() = voicePack
    override val guide = "https://github.com/huh12312/traveling-trivia/blob/main/docs/MAKE_A_THEME.md"
    override val looks get() = MoreLooks
    override val extraSettings = listOf(
        ExtraSettings(AI, R.string.settings_ai, Icons.Rounded.AutoAwesome, before = SettingsSection.HELP) { AiSection(this) },
        ExtraSettings(UPDATES, R.string.settings_updates, Icons.Rounded.SystemUpdate, before = SettingsSection.ABOUT) { UpdatesSection(this) },
    )
    override val reportsEveryQuestion = true

    /** A new issue on GitHub. */
    override fun sendReport(context: Context, report: FlagReport, flagged: List<FlaggedQuestion>) =
        openOutside(context, Intent(Intent.ACTION_VIEW, report.issueUrl(flagged).toUri()))

    override fun onForeground() {
        updater.onForeground()
        voicePack.updater.onForeground()
    }

    override fun onBackground() {
        updater.onBackground()
        voicePack.updater.onBackground()
    }

    override fun NavGraphBuilder.screens(nav: NavHostController) {
        composable(
            CREATE,
            arguments = listOf(navArgument("packId") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { entry ->
            CreateThemeScreen(
                container = container,
                packId = entry.arguments?.getString("packId"),
                onBack = { nav.popBackStack() },
                onOpenAiSettings = { nav.navigate(Routes.settings(AI)) },
            )
        }
    }

    @Composable
    override fun settingsNote(): String? {
        val update by updater.state.collectAsStateWithLifecycle()
        return if (update.release == null) null else stringResource(R.string.update_badge)
    }

    @Composable
    override fun HomeBanner(open: (route: String) -> Unit) {
        val state by generation.ui.collectAsStateWithLifecycle()
        GenerationBanner(state) { open(create(null)) }
    }

    @Composable
    override fun SettingsBanner(selected: String?, modifier: Modifier, open: (id: String) -> Unit) {
        val update by updater.state.collectAsStateWithLifecycle()
        update.release?.takeIf { selected != UPDATES }?.let { UpdateBanner(it.version, modifier) { open(UPDATES) } }
    }

    @Composable
    override fun AddThemeChoices(open: (route: String) -> Unit) =
        AddThemeChoice(stringResource(R.string.theme_create), stringResource(R.string.theme_create_hint), Icons.Rounded.AutoAwesome) { open(create(null)) }

    @Composable
    override fun ThemeActions(pack: LoadedPack, open: (route: String) -> Unit) =
        TriviaButton(stringResource(R.string.theme_add_questions), { open(create(pack.id)) }, Modifier.fillMaxWidth(), kind = ButtonKind.TONAL, icon = Icons.Rounded.AutoAwesome)

    private companion object {
        const val AI = "AI"
        const val UPDATES = "UPDATES"
        const val CREATE = "create?packId={packId}"

        /** Null = a brand-new theme; otherwise add questions to that one. */
        fun create(packId: String?) = if (packId == null) "create" else "create?packId=$packId"
    }
}
