package io.github.huh12312.travelingtrivia.ui.multiplayer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.net.Net
import io.github.huh12312.travelingtrivia.data.Hint
import io.github.huh12312.travelingtrivia.data.NameGenerator
import io.github.huh12312.travelingtrivia.net.NearbyGame
import io.github.huh12312.travelingtrivia.ui.components.OneTimeHint
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaScaffold
import io.github.huh12312.travelingtrivia.ui.game.hintText
import io.github.huh12312.travelingtrivia.ui.theme.TagShape
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
import kotlinx.coroutines.launch
import kotlin.random.Random

private const val CODE_LENGTH = 4

/**
 * Joining a friend's game. Games on the same Wi-Fi are listed and take one tap; the address form is the
 * fallback for different networks (for example when both players use Tailscale).
 */
@Composable
fun JoinScreen(container: AppContainer, onBack: () -> Unit, onJoining: () -> Unit) {
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val layout = Trivia.layout

    var name by rememberSaveable { mutableStateOf("") }
    var nameLoaded by rememberSaveable { mutableStateOf(false) }
    var address by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var addressError by rememberSaveable { mutableStateOf(false) }

    // Pre-fill once from what is stored; after that the fields belong to the player.
    LaunchedEffect(settings != null) {
        val s = settings
        if (s != null && !nameLoaded) {
            name = s.playerName
            address = s.lastJoinAddress
            nameLoaded = true
        }
    }

    fun join(toAddress: String, roomCode: String) {
        val clean = NameGenerator.clean(name)
        container.scope.launch {
            if (clean.isNotEmpty()) container.settings.setPlayerName(clean)
        }
        container.game.join(toAddress, roomCode, clean.ifEmpty { null })
        onJoining()
    }

    fun join(game: NearbyGame) {
        val clean = NameGenerator.clean(name)
        container.scope.launch {
            if (clean.isNotEmpty()) container.settings.setPlayerName(clean)
        }
        container.game.join(game, clean.ifEmpty { null })
        onJoining()
    }

    fun joinByAddress() {
        if (Net.parseAddress(address) == null) {
            addressError = true
            return
        }
        if (code.length != CODE_LENGTH) return
        val typed = address.trim()
        container.scope.launch { container.settings.setLastJoinAddress(typed) }
        join(typed, code)
    }

    val nameCard: @Composable () -> Unit = {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(NameGenerator.MAX_LENGTH) },
            singleLine = true,
            label = { Text(stringResource(R.string.name_label)) },
            supportingText = { Text(stringResource(R.string.name_hint)) },
            trailingIcon = {
                IconButton(onClick = { name = NameGenerator.random(Random.Default) }) {
                    Icon(Icons.Rounded.Casino, contentDescription = stringResource(R.string.name_random))
                }
            },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    val nearby: @Composable () -> Unit = {
        settings?.let { s ->
            OneTimeHint(
                hintText(Hint.JOINING),
                alreadySeen = Hint.JOINING.name in s.hintsSeen,
                onSeen = { container.scope.launch { container.settings.markHintSeen(Hint.JOINING) } },
            )
        }
        NearbyGamesPanel(
            container.discovery,
            onJoin = { game -> join(game) },
            bluetooth = container.bluetooth,
        )
    }
    val manual: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.join_manual_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { heading() },
            )
            TriviaCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(stringResource(R.string.join_manual_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = address,
                        onValueChange = {
                            address = it.trim().take(200)
                            addressError = false
                        },
                        singleLine = true,
                        label = { Text(stringResource(R.string.join_address_label)) },
                        placeholder = { Text(stringResource(R.string.join_address_placeholder)) },
                        isError = addressError,
                        supportingText = {
                            Text(stringResource(
                                when {
                                    addressError -> R.string.join_address_error
                                    Net.parseAddress(address)?.isExposed == true -> R.string.address_not_encrypted
                                    Net.isEncryptedByDefault(address) -> R.string.address_encrypted_by_default
                                    else -> R.string.join_address_support
                                },
                            ))
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.room_code), style = MaterialTheme.typography.labelLarge)
                    CodeBoxes(code, onChange = { code = it }, onDone = { joinByAddress() })
                    TriviaButton(
                        stringResource(R.string.join_button),
                        onClick = { joinByAddress() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = address.isNotBlank() && code.length == CODE_LENGTH,
                        icon = Icons.AutoMirrored.Rounded.Login,
                    )
                }
            }
        }
    }

    TriviaScaffold(title = stringResource(R.string.join_title), onBack = onBack) { padding ->
        if (layout.expanded) {
            Row(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    nameCard()
                    nearby()
                }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                    manual()
                }
            }
        } else {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    nameCard()
                    nearby()
                    manual()
                }
            }
        }
    }
}

/**
 * Four letter boxes backed by one text field, so typing flows from box to box and backspace walks back
 * without any focus juggling. Letters only, shown in capitals.
 */
@Composable
private fun CodeBoxes(code: String, onChange: (String) -> Unit, onDone: () -> Unit) {
    var focused by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(R.string.join_code_spoken)
    val state = rememberTextFieldState(code)
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.collect(onChange) }
    BasicTextField(
        state = state,
        inputTransformation = {
            val typed = asCharSequence().toString()
            val clean = typed.filter { it.isLetter() && it.code < 128 }.uppercase().take(CODE_LENGTH)
            if (clean != typed) replace(0, length, clean)
        },
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(androidx.compose.ui.graphics.Color.Transparent),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Done,
        ),
        onKeyboardAction = { onDone() },
        modifier = Modifier.onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
        decorator = { inner ->
            Box {
                // The real field stays in the tree (invisible) so the IME and accessibility still talk to it.
                Box(Modifier.widthIn(max = 1.dp).heightIn(max = 1.dp)) { inner() }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(CODE_LENGTH) { index ->
                        val active = focused && index == code.length.coerceAtMost(CODE_LENGTH - 1)
                        Surface(
                            shape = TagShape,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                if (active) 3.dp else 1.5.dp,
                                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            ),
                            modifier = Modifier.widthIn(min = 56.dp).heightIn(min = 64.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(code.getOrNull(index)?.toString().orEmpty(), style = TriviaType.bigNumber)
                            }
                        }
                    }
                }
            }
        },
    )
}
