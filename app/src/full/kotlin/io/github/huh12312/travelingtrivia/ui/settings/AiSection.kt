package io.github.huh12312.travelingtrivia.ui.settings

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.huh12312.travelingtrivia.FullEdition
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.llm.LlmDefaults
import io.github.huh12312.travelingtrivia.llm.LlmProvider
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.FieldFrame
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaDialog
import io.github.huh12312.travelingtrivia.ui.components.TriviaField
import io.github.huh12312.travelingtrivia.ui.components.fieldColors
import io.github.huh12312.travelingtrivia.ui.components.fieldEdge
import io.github.huh12312.travelingtrivia.ui.theme.TagShape
import io.github.huh12312.travelingtrivia.ui.theme.Trivia

/** The provider, the key for it and the model. */
@Composable
internal fun AiSection(edition: FullEdition, vm: AiSettingsViewModel = viewModel()) {
    val stored by edition.settings.settings.collectAsStateWithLifecycle()
    val settings = stored ?: return
    val state by vm.state.collectAsStateWithLifecycle()
    val provider = settings.provider
    val masked = state.maskedKeys
    // Deliberately not saved across process death: a pasted key should not sit in saved instance state.
    val draftKey = remember(provider) { TextFieldState() }
    var showKey by rememberSaveable(provider) { mutableStateOf(false) }
    var replacing by rememberSaveable(provider) { mutableStateOf(false) }
    var confirmRemove by rememberSaveable(provider) { mutableStateOf(false) }
    var model by rememberSaveable(provider) { mutableStateOf(settings.modelFor(provider)) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.settings_ai_intro), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

        TriviaCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_ai_provider), style = MaterialTheme.typography.titleMedium)
            LlmProvider.entries.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected = p == provider, role = Role.RadioButton) { vm.setProvider(p) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RadioButton(selected = p == provider, onClick = null)
                    Column(Modifier.weight(1f)) {
                        Text(p.displayName, style = MaterialTheme.typography.bodyLarge)
                        if (masked?.containsKey(p) == true) {
                            Text(stringResource(R.string.settings_ai_key_saved), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        TriviaCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_ai_key, provider.displayName), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            val saved = masked?.get(provider)
            when {
                masked == null -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                saved != null && !replacing -> {
                    Text(saved, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
                    Text(stringResource(R.string.settings_ai_key_stored), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TriviaButton(stringResource(R.string.settings_ai_test), onClick = { vm.testKey(provider) }, kind = ButtonKind.TONAL, minHeight = 48.dp, enabled = state.test != KeyTest.Testing)
                        TextButton(onClick = { replacing = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.settings_ai_replace)) }
                        TextButton(onClick = { confirmRemove = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.remove)) }
                    }
                    KeyTestResult(state.test)
                }
                else -> {
                    // Before there is anything to see: "show key" can be on while the field is still empty.
                    if (showKey || draftKey.text.isNotEmpty()) KeepOffScreenshots()
                    val interaction = remember { MutableInteractionSource() }
                    FieldFrame(Modifier, stringResource(R.string.settings_ai_key_where, LlmDefaults.keyHint(provider)), isError = false) { SecureTextField(
                        state = draftKey,
                        label = { Text(stringResource(R.string.settings_ai_key_label)) },
                        interactionSource = interaction,
                        shape = TagShape,
                        colors = fieldColors(),
                        textObfuscationMode = if (showKey) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = stringResource(if (showKey) R.string.settings_ai_hide_key else R.string.settings_ai_show_key),
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth().fieldEdge(interaction),
                    ) }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TriviaButton(
                            stringResource(R.string.settings_ai_save_key),
                            onClick = {
                                vm.saveKey(provider, draftKey.text.toString().trim())
                                draftKey.clearText()
                                showKey = false
                                replacing = false
                            },
                            enabled = draftKey.text.isNotBlank(),
                            minHeight = 48.dp,
                        )
                        if (replacing) TextButton(onClick = { replacing = false; draftKey.clearText() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
                    }
                }
            }
        }

        TriviaCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_ai_model), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            TriviaField(
                value = model,
                onValueChange = {
                    model = it.trim()
                    vm.setModel(provider, model)
                },
                singleLine = true,
                label = stringResource(R.string.settings_ai_model_label),
                placeholder = LlmDefaults.defaultModel(provider),
                supporting = stringResource(R.string.settings_ai_model_default, LlmDefaults.defaultModel(provider)),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            TriviaButton(
                stringResource(R.string.settings_ai_choose_model),
                onClick = { vm.loadModels(provider) },
                kind = ButtonKind.TONAL,
                minHeight = 48.dp,
                enabled = masked?.containsKey(provider) == true,
            )
        }
    }

    if (confirmRemove) {
        TriviaDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.settings_ai_remove_title, provider.displayName)) },
            text = { Text(stringResource(R.string.settings_ai_remove_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    vm.removeKey(provider)
                }) { Text(stringResource(R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (state.models != ModelList.Hidden) {
        ModelPickerDialog(
            state = state.models,
            current = model,
            onPick = {
                model = it
                vm.setModel(provider, it)
                vm.closeModels()
            },
            onDismiss = vm::closeModels,
        )
    }
}

/**
 * While this is on screen the app cannot be captured, and is blank in the list of recent apps. Only for as long as there is
 * a key to see, because on a phone all the settings are on one page.
 */
@Composable
private fun KeepOffScreenshots() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

@Composable
private fun KeyTestResult(test: KeyTest) {
    Row(
        Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (test) {
            KeyTest.Idle -> Unit
            KeyTest.Testing -> {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.settings_ai_testing), style = MaterialTheme.typography.bodyMedium)
            }
            KeyTest.Ok -> {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Trivia.colors.success, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.settings_ai_test_ok), style = MaterialTheme.typography.bodyMedium)
            }
            is KeyTest.Failed -> {
                Icon(Icons.Rounded.Cancel, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                Text(test.message, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Models the key can use, with a filter box (OpenRouter lists several hundred). */
@Composable
private fun ModelPickerDialog(state: ModelList, current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf("") }
    TriviaDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_ai_choose_model)) },
        text = {
            when (state) {
                ModelList.Hidden -> Unit
                ModelList.Loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.settings_ai_models_loading))
                }
                is ModelList.Failed -> Text(state.message)
                is ModelList.Loaded -> Column {
                    TriviaField(
                        value = filter,
                        onValueChange = { filter = it },
                        singleLine = true,
                        label = stringResource(R.string.settings_ai_models_filter),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val shown = state.models.filter { filter.isBlank() || it.contains(filter.trim(), ignoreCase = true) }
                    if (shown.isEmpty()) {
                        Text(stringResource(R.string.settings_ai_models_none), modifier = Modifier.padding(top = 12.dp))
                    }
                    LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                        items(shown, key = { it }) { id ->
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = id == current, role = Role.RadioButton) { onPick(id) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                RadioButton(selected = id == current, onClick = null)
                                Text(id, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
