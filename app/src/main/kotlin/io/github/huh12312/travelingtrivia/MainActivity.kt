package io.github.huh12312.travelingtrivia

import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.data.Appearance
import io.github.huh12312.travelingtrivia.game.GameUi
import io.github.huh12312.travelingtrivia.ui.nav.AppNav
import io.github.huh12312.travelingtrivia.ui.theme.LocalThemePalettes
import io.github.huh12312.travelingtrivia.ui.theme.ThemePalettes
import io.github.huh12312.travelingtrivia.ui.theme.TravelingTriviaTheme
import io.github.huh12312.travelingtrivia.ui.theme.WindowLayout
import io.github.huh12312.travelingtrivia.ui.theme.isDark

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The volume keys always adjust what the game's sounds follow.
        volumeControlStream = AudioManager.STREAM_MUSIC
        val container = appContainer
        setContent {
            val layout = WindowLayout.of(calculateWindowSizeClass(this))
            val packs by container.packs.packs.collectAsStateWithLifecycle()
            val palettes = remember(packs) { ThemePalettes.of(packs.orEmpty().map { it.id to it.name }) }
            val game by container.game.ui.collectAsStateWithLifecycle()

            // Keep the screen awake for the whole game, including while hosting a lobby.
            val inGame = game !is GameUi.Idle
            DisposableEffect(inGame) {
                if (inGame) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }

            val settings by container.settings.settings.collectAsStateWithLifecycle()
            val appearance = settings?.appearance ?: Appearance.NEON
            // The icons in the system bars follow the app's colours, not the system's.
            val dark = appearance.isDark()
            DisposableEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
                onDispose { }
            }

            TravelingTriviaTheme(layout = layout, appearance = appearance) {
                CompositionLocalProvider(LocalThemePalettes provides palettes) {
                    // The Surface sets the default content colour, so bare text and icons are legible in dark theme too.
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        AppNav(container)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        appContainer.updater.onForeground()
        appContainer.voicePack.updater.onForeground()
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            appContainer.updater.onBackground()
            appContainer.voicePack.updater.onBackground()
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        appContainer.sounds.resume()
        appContainer.voice.phone.setInFront(true)
    }

    override fun onPause() {
        appContainer.sounds.pause(cutOff = !isChangingConfigurations)
        if (!isChangingConfigurations) appContainer.voice.phone.setInFront(false)
        super.onPause()
    }
}
