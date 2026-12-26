package io.github.huh12312.travelingtrivia.ui.multiplayer

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.net.nearby.BluetoothPlay
import io.github.huh12312.travelingtrivia.net.nearby.NearbyHost
import io.github.huh12312.travelingtrivia.net.nearby.NearbyPermissions
import io.github.huh12312.travelingtrivia.net.nearby.NearbyReadiness
import io.github.huh12312.travelingtrivia.ui.components.SwitchRow
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.flushStart

private enum class Answer { NOT_ASKED, DENIED, BLOCKED }

private class PermissionAsker(val answer: Answer, val ask: () -> Unit)

/** Asks for what Nearby needs, and remembers whether Android will still show the question next time. */
@Composable
private fun rememberPermissionAsker(bluetooth: BluetoothPlay, onGranted: () -> Unit = {}): PermissionAsker {
    val activity = LocalActivity.current
    val context = LocalContext.current
    var answer by rememberSaveable { mutableStateOf(Answer.NOT_ASKED) }
    val needed = NearbyPermissions.required(Build.VERSION.SDK_INT)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val missing = needed.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        answer = when {
            missing.isEmpty() -> Answer.NOT_ASKED
            // After a refusal, "no need to explain" means that Android will not ask again.
            activity != null && missing.none { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) } -> Answer.BLOCKED
            else -> Answer.DENIED
        }
        bluetooth.refresh()
        if (missing.isEmpty()) onGranted()
    }
    return PermissionAsker(answer) { launcher.launch(needed.toTypedArray()) }
}

/** The host's switch in the lobby, with how it is going underneath. Absent where Bluetooth play cannot work. */
@Composable
fun BluetoothHostCard(bluetooth: BluetoothPlay) {
    // Returning from the system settings may have changed anything.
    LifecycleResumeEffect(bluetooth) {
        bluetooth.refresh()
        onPauseOrDispose { }
    }
    val readiness by bluetooth.readiness.collectAsStateWithLifecycle()
    val enabled by bluetooth.enabled.collectAsStateWithLifecycle()
    val status by bluetooth.host.status.collectAsStateWithLifecycle()
    val guests by bluetooth.host.guests.collectAsStateWithLifecycle()
    val asker = rememberPermissionAsker(bluetooth, onGranted = { bluetooth.setEnabled(true) })
    if (readiness == NearbyReadiness.UNAVAILABLE) return

    val needsPermission = readiness == NearbyReadiness.NEEDS_PERMISSION
    val on = enabled && !needsPermission
    TriviaCard(Modifier.fillMaxWidth()) {
        SwitchRow(stringResource(R.string.bt_host_title), stringResource(R.string.bt_host_hint), on) { turnOn ->
            if (turnOn && needsPermission) asker.ask() else bluetooth.setEnabled(turnOn)
        }
        when {
            // Allowed once and since taken away, or just refused.
            needsPermission -> if (enabled || asker.answer != Answer.NOT_ASKED) {
                Problem(readiness, asker, if (asker.answer == Answer.BLOCKED) R.string.bt_blocked else R.string.bt_denied)
            }
            !on -> Unit
            readiness != NearbyReadiness.READY -> Problem(readiness, asker, R.string.bt_denied)
            else -> {
                val text = when (status) {
                    NearbyHost.Status.ON ->
                        if (guests == 0) stringResource(R.string.bt_on) else pluralStringResource(R.plurals.bt_on_guests, guests, guests)
                    NearbyHost.Status.FAILED -> stringResource(R.string.bt_failed)
                    else -> stringResource(R.string.bt_starting)
                }
                StatusLine(text, working = status != NearbyHost.Status.FAILED)
            }
        }
    }
}

/** What the room-code card should say about Bluetooth when there is no network. */
enum class BluetoothHint { OFFER, ON }

/** Null where Bluetooth play cannot work. */
@Composable
fun bluetoothHint(bluetooth: BluetoothPlay): BluetoothHint? {
    val readiness by bluetooth.readiness.collectAsStateWithLifecycle()
    val status by bluetooth.host.status.collectAsStateWithLifecycle()
    return when {
        readiness == NearbyReadiness.UNAVAILABLE -> null
        status == NearbyHost.Status.ON -> BluetoothHint.ON
        else -> BluetoothHint.OFFER
    }
}

/** Where the words of a [StatusLine] begin: what belongs to them lines up below. */
private val StatusIndent = 30.dp

@Composable
private fun StatusLine(text: String, working: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            if (working) Icons.Rounded.Bluetooth else Icons.Rounded.BluetoothDisabled,
            contentDescription = null,
            tint = if (working) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** What is in the way, and the button that leads to the place to fix it. */
@Composable
private fun Problem(readiness: NearbyReadiness, asker: PermissionAsker, @StringRes permissionText: Int) {
    val context = LocalContext.current
    val text = when (readiness) {
        NearbyReadiness.BLUETOOTH_OFF -> R.string.bt_off
        NearbyReadiness.LOCATION_OFF -> R.string.bt_location_off
        else -> permissionText
    }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        StatusLine(stringResource(text), working = false)
        // Older Android calls this permission "location", which deserves an explanation.
        if (readiness == NearbyReadiness.NEEDS_PERMISSION && NearbyPermissions.asksForLocation(Build.VERSION.SDK_INT)) {
            Text(
                stringResource(R.string.bt_location_why),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = StatusIndent, top = 4.dp),
            )
        }
        val (label, action) = when {
            readiness == NearbyReadiness.BLUETOOTH_OFF -> R.string.bt_open_bluetooth to { context.open(Settings.ACTION_BLUETOOTH_SETTINGS) }
            readiness == NearbyReadiness.LOCATION_OFF -> R.string.bt_open_location to { context.open(Settings.ACTION_LOCATION_SOURCE_SETTINGS) }
            asker.answer == Answer.BLOCKED -> R.string.bt_open_app_settings to {
                context.open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            }
            else -> R.string.bt_allow to asker.ask
        }
        TextButton(onClick = action, modifier = Modifier.padding(start = StatusIndent).flushStart().heightIn(min = 48.dp)) { Text(stringResource(label)) }
    }
}

private fun Context.open(action: String, data: Uri? = null) {
    runCatching { startActivity(Intent(action, data)) }
}

/**
 * The guest's side of the join list: searches while it is on screen and everything is in place, and otherwise
 * offers, quietly, to put it in place. Nothing is asked until the player taps.
 */
@Composable
fun BluetoothSearch(bluetooth: BluetoothPlay) {
    LifecycleResumeEffect(bluetooth) {
        bluetooth.refresh()
        onPauseOrDispose { }
    }
    val readiness by bluetooth.readiness.collectAsStateWithLifecycle()
    val asker = rememberPermissionAsker(bluetooth)
    when (readiness) {
        NearbyReadiness.UNAVAILABLE -> Unit
        NearbyReadiness.READY -> LifecycleResumeEffect(bluetooth) {
            bluetooth.guest.startBrowsing()
            onPauseOrDispose { bluetooth.guest.stopBrowsing() }
        }
        else -> Problem(
            readiness,
            asker,
            when (asker.answer) {
                Answer.NOT_ASKED -> R.string.bt_search_offer
                Answer.DENIED -> R.string.bt_denied
                Answer.BLOCKED -> R.string.bt_blocked
            },
        )
    }
}
