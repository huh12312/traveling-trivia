package io.github.huh12312.travelingtrivia.ui.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.game.GameUi
import io.github.huh12312.travelingtrivia.ui.create.CreateThemeScreen
import io.github.huh12312.travelingtrivia.ui.game.GameRoute
import io.github.huh12312.travelingtrivia.ui.game.ReviewScreen
import io.github.huh12312.travelingtrivia.ui.help.FlaggedScreen
import io.github.huh12312.travelingtrivia.ui.help.HowToPlayScreen
import io.github.huh12312.travelingtrivia.ui.home.HomeScreen
import io.github.huh12312.travelingtrivia.ui.motion.Motion
import io.github.huh12312.travelingtrivia.ui.multiplayer.JoinScreen
import io.github.huh12312.travelingtrivia.ui.settings.SettingsScreen
import io.github.huh12312.travelingtrivia.ui.settings.SettingsSection
import io.github.huh12312.travelingtrivia.ui.setup.GameSetupScreen
import io.github.huh12312.travelingtrivia.ui.setup.SetupPurpose
import io.github.huh12312.travelingtrivia.ui.themes.ImportFrom
import io.github.huh12312.travelingtrivia.ui.themes.ImportScreen
import io.github.huh12312.travelingtrivia.ui.themes.PickerPurpose
import io.github.huh12312.travelingtrivia.ui.themes.ThemePickerScreen
import kotlinx.coroutines.launch

private object Routes {
    const val HOME = "home"
    const val GAME = "game"
    const val JOIN = "join"
    const val REVIEW = "review?index={index}"
    const val HOW_TO_PLAY = "how-to-play"
    const val FLAGGED = "flagged"
    const val THEMES = "themes/{purpose}"
    const val SETUP = "setup/{purpose}"
    const val SETTINGS = "settings?section={section}"
    const val CREATE = "create?packId={packId}"
    const val IMPORT = "import/{from}"

    /** [purpose] is solo, host, edit or browse. */
    fun themes(purpose: String) = "themes/$purpose"
    fun setup(purpose: String) = "setup/$purpose"
    fun settings(section: SettingsSection? = null) = if (section == null) "settings" else "settings?section=${section.name}"
    fun review(index: Int?) = if (index == null) "review" else "review?index=$index"
    fun create(packId: String?) = if (packId == null) "create" else "create?packId=$packId"
    fun import(from: ImportFrom) = "import/${from.name}"
}

private const val SOLO = "solo"
private const val HOST = "host"
private const val EDIT = "edit"
private const val BROWSE = "browse"

private typealias Change = AnimatedContentTransitionScope<NavBackStackEntry>

/** Only a hint of a slide: far enough to say which way, too short for the edge of a screen to be seen. */
private const val SLIDE = 14

private fun arrive(side: Int): EnterTransition =
    fadeIn(Motion.appear(Motion.MEDIUM, delay = Motion.LEAVE / 2)) + slideInHorizontally(Motion.enter(Motion.LARGE, delay = Motion.LEAVE / 2)) { side * it / SLIDE }

private fun depart(side: Int): ExitTransition =
    fadeOut(Motion.leave()) + slideOutHorizontally(Motion.leave(Motion.LEAVE * 2)) { side * it / SLIDE }

/** Into a game: the setup passes by and the road opens up ahead. */
private val intoGame: EnterTransition =
    fadeIn(Motion.appear(Motion.LARGE, delay = Motion.LEAVE / 2)) + scaleIn(Motion.enter(Motion.LARGE + Motion.LEAVE, delay = Motion.LEAVE / 2), initialScale = 0.92f)
private val awayToGame: ExitTransition =
    fadeOut(Motion.leave(Motion.SMALL)) + scaleOut(Motion.leave(Motion.SMALL * 2), targetScale = 1.12f)

private val Change.towardsGame: Boolean get() = targetState.destination.route == Routes.GAME

/** One activity, one graph. The game itself is a single destination that redraws from the session state. */
@Composable
fun AppNav(container: AppContainer, navController: NavHostController = rememberNavController()) {
    fun openGame() = navController.navigate(Routes.GAME) {
        // Setup screens leave the stack: Back from a game goes to where the player started.
        popUpTo(Routes.HOME)
        launchSingleTop = true
    }

    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
        // The old screen is all but gone before the new one shows, and both move the same way: on, or back.
        enterTransition = { if (towardsGame) intoGame else arrive(+1) },
        exitTransition = { if (towardsGame) awayToGame else depart(-1) },
        popEnterTransition = { arrive(-1) },
        popExitTransition = { depart(+1) },
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                container = container,
                onQuickPlay = { config ->
                    container.game.startSolo(config)
                    openGame()
                },
                onSolo = {
                    container.beginSetup(multiplayer = false)
                    navController.navigate(Routes.themes(SOLO))
                },
                onHost = {
                    container.beginSetup(multiplayer = true)
                    navController.navigate(Routes.themes(HOST))
                },
                onJoin = { navController.navigate(Routes.JOIN) },
                onJoinNearby = { game ->
                    container.game.join(game)
                    openGame()
                },
                onThemes = { navController.navigate(Routes.themes(BROWSE)) },
                onSettings = { navController.navigate(Routes.settings()) },
                onOpenGeneration = { navController.navigate(Routes.create(null)) },
            )
        }

        composable(Routes.THEMES) { entry ->
            val purpose = entry.arguments?.getString("purpose") ?: SOLO
            ThemePickerScreen(
                container = container,
                purpose = when (purpose) {
                    BROWSE -> PickerPurpose.BROWSE
                    EDIT -> PickerPurpose.EDIT
                    else -> PickerPurpose.PLAY
                },
                onBack = { navController.popBackStack() },
                onNext = {
                    if (purpose == EDIT) navController.popBackStack() else navController.navigate(Routes.setup(purpose))
                },
                onCreate = { packId -> navController.navigate(Routes.create(packId)) },
                onImport = { from ->
                    container.imports.reset()
                    navController.navigate(Routes.import(from))
                },
            )
        }

        composable(Routes.SETUP) { entry ->
            val purpose = entry.arguments?.getString("purpose") ?: SOLO
            GameSetupScreen(
                container = container,
                purpose = when (purpose) {
                    HOST -> SetupPurpose.HOST
                    EDIT -> SetupPurpose.EDIT
                    else -> SetupPurpose.SOLO
                },
                onBack = { navController.popBackStack() },
                onChangeThemes = {
                    if (purpose == EDIT) navController.navigate(Routes.themes(EDIT)) else navController.popBackStack()
                },
                onConfirm = { config ->
                    when (purpose) {
                        EDIT -> {
                            container.game.updateConfig(config)
                            navController.popBackStack()
                        }
                        HOST -> {
                            val server = container.hostServerDraft.value
                            if (server.enabled) {
                                val address = server.address.trim()
                                container.scope.launch { container.settings.setLastServerAddress(address) }
                                container.game.host(config, serverAddress = address)
                            } else {
                                container.game.host(config)
                            }
                            openGame()
                        }
                        else -> {
                            container.game.startSolo(config)
                            openGame()
                        }
                    }
                },
            )
        }

        composable(Routes.JOIN) {
            JoinScreen(
                container = container,
                onBack = { navController.popBackStack() },
                onJoining = { navController.navigate(Routes.GAME) { launchSingleTop = true } },
            )
        }

        composable(Routes.GAME) {
            GameRoute(
                container = container,
                onExit = {
                    // Only leave if the game screen is still the one on top (a "new game" may have navigated already).
                    if (navController.currentDestination?.route == Routes.GAME) navController.popBackStack()
                },
                onReview = { index -> navController.navigate(Routes.review(index)) },
                onEditSettings = {
                    container.game.config.value?.let { container.setupDraft.value = it }
                    navController.navigate(Routes.setup(EDIT))
                },
                onNewSoloGame = {
                    container.beginSetup(multiplayer = false)
                    navController.navigate(Routes.themes(SOLO)) { popUpTo(Routes.HOME) }
                },
            )
        }

        composable(
            Routes.REVIEW,
            arguments = listOf(navArgument("index") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { entry ->
            // The host has moved everyone on: go back to the game, which shows the lobby or the question.
            val game by container.game.ui.collectAsStateWithLifecycle()
            val movedOn = (game as? GameUi.Active)?.let { it.room.phase != RoomPhase.FINISHED } == true
            LaunchedEffect(movedOn) {
                if (movedOn) navController.popBackStack(Routes.GAME, inclusive = false)
            }
            ReviewScreen(container, startAt = entry.arguments?.getString("index")?.toIntOrNull(), onBack = { navController.popBackStack() })
        }

        composable(
            Routes.SETTINGS,
            arguments = listOf(navArgument("section") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { entry ->
            val section = entry.arguments?.getString("section")?.let { name -> SettingsSection.entries.firstOrNull { it.name == name } }
            SettingsScreen(
                container,
                initialSection = section,
                onBack = { navController.popBackStack() },
                onHowToPlay = { navController.navigate(Routes.HOW_TO_PLAY) },
                onFlagged = { navController.navigate(Routes.FLAGGED) },
            )
        }

        composable(Routes.HOW_TO_PLAY) { HowToPlayScreen(onBack = { navController.popBackStack() }) }

        composable(Routes.FLAGGED) { FlaggedScreen(container, onBack = { navController.popBackStack() }) }

        composable(
            Routes.CREATE,
            arguments = listOf(navArgument("packId") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { entry ->
            CreateThemeScreen(
                container = container,
                packId = entry.arguments?.getString("packId"),
                onBack = { navController.popBackStack() },
                onOpenAiSettings = { navController.navigate(Routes.settings(SettingsSection.AI)) },
            )
        }

        composable(Routes.IMPORT) { entry ->
            val from = ImportFrom.entries.firstOrNull { it.name == entry.arguments?.getString("from") } ?: ImportFrom.LINK
            ImportScreen(container, from, onBack = { navController.popBackStack() })
        }
    }
}
