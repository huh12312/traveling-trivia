package io.github.huh12312.travelingtrivia.ui.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.data.AppSettings
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.ChipRow
import io.github.huh12312.travelingtrivia.ui.components.ChoiceChip
import io.github.huh12312.travelingtrivia.ui.components.SwitchRow
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaDialog
import io.github.huh12312.travelingtrivia.ui.components.flushStart
import io.github.huh12312.travelingtrivia.voice.SpeakingStyle
import io.github.huh12312.travelingtrivia.voice.VoiceList
import io.github.huh12312.travelingtrivia.voice.VoiceOption
import io.github.huh12312.travelingtrivia.voice.VoicePack
import io.github.huh12312.travelingtrivia.voice.VoiceProblem
import io.github.huh12312.travelingtrivia.voice.VoiceTest
import kotlinx.coroutines.launch

private val Speeds = listOf(0.8f to R.string.voice_speed_slow, 1f to R.string.voice_speed_normal, 1.25f to R.string.voice_speed_fast)

/** Reading questions aloud: whether, in which voice and how. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceSection(container: AppContainer, settings: AppSettings) {
    val voice = container.voice
    val list by voice.voices.collectAsStateWithLifecycle()
    val test by voice.test.collectAsStateWithLifecycle()
    val tooSlow by voice.tooSlow.collectAsStateWithLifecycle()
    var choosing by rememberSaveable { mutableStateOf(false) }
    val options = (list as? VoiceList.Loaded)?.options.orEmpty()
    fun save(block: suspend () -> Unit) {
        container.scope.launch { block() }
    }

    // Also when coming back from installing a voice.
    LifecycleResumeEffect(Unit) {
        container.voicePack.refresh()
        onPauseOrDispose { voice.stopTest() }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TriviaCard(Modifier.fillMaxWidth()) {
            SwitchRow(stringResource(R.string.read_aloud_title), stringResource(R.string.read_aloud_hint), settings.readAloud) { on ->
                save { container.settings.setReadAloud(on) }
            }
            SwitchRow(stringResource(R.string.voice_answer_title), stringResource(R.string.voice_answer_hint), settings.sayAnswers) { on ->
                save { container.settings.setSayAnswers(on) }
            }
            SwitchRow(stringResource(R.string.voice_explanation_title), stringResource(R.string.voice_explanation_hint), settings.readExplanations) { on ->
                save { container.settings.setReadExplanations(on) }
            }
        }

        TriviaCard(Modifier.fillMaxWidth()) {
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            Text(stringResource(R.string.voice_title), style = MaterialTheme.typography.titleMedium)
            when (val state = list) {
                VoiceList.Loading -> Text(stringResource(R.string.loading), style = MaterialTheme.typography.bodyLarge, color = muted)
                is VoiceList.Unusable -> VoiceProblemNote(state.problem)
                is VoiceList.Loaded -> {
                    val chosen = options.firstOrNull { it.ref.toString() == settings.voice }
                    if (options.isEmpty()) {
                        Text(stringResource(R.string.voice_only_one), style = MaterialTheme.typography.bodyLarge, color = muted)
                    } else {
                        Text(chosen?.name ?: stringResource(R.string.voice_automatic), style = MaterialTheme.typography.bodyLarge)
                        if (chosen == null) Text(stringResource(R.string.voice_automatic_hint), style = MaterialTheme.typography.bodyMedium, color = muted)
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        val busy = test == VoiceTest.PREPARING || test == VoiceTest.SPEAKING
                        TriviaButton(
                            stringResource(if (busy) R.string.voice_test_stop else R.string.voice_test),
                            onClick = { if (busy) voice.stopTest() else voice.test(SpeakingStyle(settings.voice, settings.voiceSpeed)) },
                            kind = ButtonKind.TONAL,
                            minHeight = 48.dp,
                        )
                        if (options.size > 1) {
                            TextButton(onClick = { choosing = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.voice_choose)) }
                        }
                        if (test == VoiceTest.PREPARING) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                    VoiceSettingsButton(R.string.voice_system_settings, install = false)
                    if (test == VoiceTest.FAILED) {
                        Text(
                            stringResource(R.string.voice_test_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    if (tooSlow != null && tooSlow == settings.voice) {
                        Text(
                            stringResource(R.string.voice_too_slow),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.voice_speed), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            ChipRow {
                Speeds.forEach { (speed, label) ->
                    ChoiceChip(stringResource(label), selected = settings.voiceSpeed == speed) { save { container.settings.setVoiceSpeed(speed) } }
                }
            }
        }

        BetterVoiceCard(container.voicePack, inUse = settings.voice.startsWith(VoicePack.ENGINE_ID + "/")) {
            save { container.settings.setVoice(VoicePack.FIRST_VOICE) }
            voice.test(SpeakingStyle(VoicePack.FIRST_VOICE, settings.voiceSpeed))
        }
    }

    if (choosing) {
        VoicePickerDialog(options, settings.voice, onDismiss = { choosing = false }) { ref ->
            choosing = false
            save { container.settings.setVoice(ref) }
            // Hearing it is the only way to know what was chosen.
            voice.test(SpeakingStyle(ref, settings.voiceSpeed))
        }
    }
}

@Composable
private fun VoicePickerDialog(options: List<VoiceOption>, current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val (better, own) = options.partition { it.better }
    val selected = current.takeIf { id -> options.any { it.ref.toString() == id } }.orEmpty()
    // A row without an id is a heading. There is no need for any while there is only one kind of voice.
    val rows = buildList {
        add("" to stringResource(R.string.voice_automatic))
        if (better.isNotEmpty()) add(null to stringResource(R.string.better_voice_title))
        better.forEach { add(it.ref.toString() to it.name) }
        if (better.isNotEmpty() && own.isNotEmpty()) add(null to stringResource(R.string.voice_own))
        own.forEach { add(it.ref.toString() to it.name) }
    }
    TriviaDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.voice_choose)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(rows, key = { it.first ?: "heading ${it.second}" }) { (id, name) ->
                    if (id == null) {
                        Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp).semantics { heading() })
                        return@items
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = id == selected, role = Role.RadioButton) { onPick(id) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RadioButton(selected = id == selected, onClick = null)
                        Text(name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

/** What keeps the voice from working, and the way to where it can be put right. */
@Composable
fun VoiceProblemNote(problem: VoiceProblem) {
    Column(Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(
            stringResource(
                when (problem) {
                    VoiceProblem.NO_ENGINE -> R.string.voice_problem_engine
                    VoiceProblem.NO_VOICE -> R.string.voice_problem_voice
                    VoiceProblem.FAILED -> R.string.voice_problem_failed
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (problem == VoiceProblem.NO_VOICE) {
            VoiceSettingsButton(R.string.voice_install, install = true)
        } else {
            VoiceSettingsButton(R.string.voice_system_settings, install = false)
        }
    }
}

@Composable
private fun VoiceSettingsButton(label: Int, install: Boolean) {
    val context = LocalContext.current
    TextButton(onClick = { openVoiceSettings(context, install) }, modifier = Modifier.flushStart().heightIn(min = 48.dp)) { Text(stringResource(label)) }
}

/** The engine's own screen for downloading voices, else Android's text-to-speech settings, else its settings. */
private fun openVoiceSettings(context: Context, install: Boolean) {
    val screens = listOfNotNull(
        TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA.takeIf { install },
        "com.android.settings.TTS_SETTINGS",
        Settings.ACTION_SETTINGS,
    )
    screens.firstOrNull { runCatching { context.startActivity(Intent(it)) }.isSuccess }
}
