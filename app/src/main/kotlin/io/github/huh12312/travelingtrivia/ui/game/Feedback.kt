package io.github.huh12312.travelingtrivia.ui.game

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView

/**
 * Every sound and vibration in a game (docs/DESIGN.md section 5), each behind its own switch. One call makes at
 * most one sound, so cues never pile up. Vibrations are the system's short taps, never a long buzz. Nothing is
 * heard or felt while the app is not in front ([SoundEffects.inFront]).
 */
class Feedback internal constructor(
    private val view: View,
    private val sounds: SoundEffects,
    private val haptics: () -> Boolean,
    private val sound: () -> Boolean,
) {
    fun tap() = play(Sfx.TAP)

    fun lockIn() {
        buzz(HapticFeedbackConstants.KEYBOARD_TAP)
        play(Sfx.LOCK)
    }

    /** The answers are on screen and the clock has started. */
    fun questionOpen() = play(Sfx.QUESTION)

    /** One of the last seconds is passing and this player has not answered. */
    fun tick() {
        buzz(HapticFeedbackConstants.CLOCK_TICK)
        play(Sfx.TICK)
    }

    fun reveal(cue: RevealCue) = when (cue) {
        RevealCue.CORRECT -> correct(Sfx.CORRECT)
        RevealCue.STREAK -> correct(Sfx.STREAK)
        RevealCue.WRONG -> wrong()
        RevealCue.TIME_UP -> timeUp()
        RevealCue.NONE -> Unit
    }

    private fun correct(sfx: Sfx) {
        buzz(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)
        play(sfx)
    }

    private fun wrong() {
        buzz(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
        play(Sfx.WRONG)
    }

    /** Two light taps, so running out of time does not feel like getting it wrong. */
    fun timeUp() {
        buzz(HapticFeedbackConstants.VIRTUAL_KEY)
        view.postDelayed({ buzz(HapticFeedbackConstants.VIRTUAL_KEY) }, 160)
        play(Sfx.TIME_UP)
    }

    fun playerJoined() = play(Sfx.JOIN)

    fun gameOver(won: Boolean) = play(if (won) Sfx.WIN else Sfx.FINISH)

    private fun buzz(constant: Int) {
        if (haptics() && sounds.inFront) view.performHapticFeedback(constant)
    }

    private fun play(sfx: Sfx) {
        if (sound()) sounds.play(sfx)
    }
}

@Composable
fun rememberFeedback(sounds: SoundEffects, haptics: Boolean, sound: Boolean): Feedback {
    val view = LocalView.current
    val hapticsOn = rememberUpdatedState(haptics)
    val soundOn = rememberUpdatedState(sound)
    return remember(view, sounds) { Feedback(view, sounds, { hapticsOn.value }, { soundOn.value }) }
}
