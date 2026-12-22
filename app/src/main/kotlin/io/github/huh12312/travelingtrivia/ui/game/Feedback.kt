package io.github.huh12312.travelingtrivia.ui.game

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView

/**
 * Short, optional feedback for lock-in and verdicts (docs/DESIGN.md section 5): a key-press tick, the
 * system's confirm / reject haptics, and plain tones when sound is on. Never a long buzz.
 */
class Feedback internal constructor(
    private val view: View,
    private val haptics: () -> Boolean,
    private val sound: () -> Boolean,
) {
    private var tones: ToneGenerator? = null

    fun lockIn() {
        if (haptics()) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (sound()) tone(ToneGenerator.TONE_PROP_BEEP, 60)
    }

    fun correct() {
        if (haptics()) {
            view.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK,
            )
        }
        if (sound()) tone(ToneGenerator.TONE_PROP_ACK, 180)
    }

    fun wrong() {
        if (haptics()) {
            view.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS,
            )
        }
        if (sound()) tone(ToneGenerator.TONE_PROP_NACK, 180)
    }

    private fun tone(type: Int, ms: Int) {
        runCatching {
            val generator = tones ?: ToneGenerator(AudioManager.STREAM_MUSIC, 55).also { tones = it }
            generator.startTone(type, ms)
        }
    }

    internal fun release() {
        runCatching { tones?.release() }
        tones = null
    }
}

@Composable
fun rememberFeedback(haptics: Boolean, sound: Boolean): Feedback {
    val view = LocalView.current
    val hapticsOn = rememberUpdatedState(haptics)
    val soundOn = rememberUpdatedState(sound)
    val feedback = remember(view) { Feedback(view, { hapticsOn.value }, { soundOn.value }) }
    DisposableEffect(feedback) { onDispose { feedback.release() } }
    return feedback
}
