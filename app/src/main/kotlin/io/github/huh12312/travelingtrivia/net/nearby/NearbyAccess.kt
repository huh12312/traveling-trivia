package io.github.huh12312.travelingtrivia.net.nearby

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** What stands between this device and a Bluetooth game. */
enum class NearbyReadiness {
    /** No Bluetooth, or no usable Google Play services: the feature stays out of sight. */
    UNAVAILABLE,
    NEEDS_PERMISSION,
    BLUETOOTH_OFF,

    /** Android 11 and older only find Bluetooth devices while location is switched on. */
    LOCATION_OFF,
    READY,
}

object NearbyPermissions {
    private const val COARSE = Manifest.permission.ACCESS_COARSE_LOCATION
    private const val FINE = Manifest.permission.ACCESS_FINE_LOCATION

    /**
     * What to ask the player for on Android [sdk], to host as well as to join. Nearby refuses to work unless all
     * are granted. The list is Google's (developers.google.com/nearby/connections/android/get-started).
     */
    @SuppressLint("InlinedApi") // Names only, each used on the versions that know it.
    fun required(sdk: Int): List<String> = buildList {
        if (sdk >= 33) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            add(COARSE)
            if (sdk >= 29) add(FINE)
        }
        if (sdk >= 31) {
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_CONNECT)
            add(Manifest.permission.BLUETOOTH_SCAN)
        }
    }

    /** Whether the system's question will be about location rather than, or as well as, nearby devices. */
    fun asksForLocation(sdk: Int): Boolean = FINE in required(sdk) || COARSE in required(sdk)

    /** Whether location has to be switched on, not just allowed, to find anything. */
    fun needsLocationOn(sdk: Int): Boolean = sdk <= 30

    fun readiness(sdk: Int, available: Boolean, allGranted: Boolean, bluetoothOn: Boolean, locationOn: Boolean): NearbyReadiness = when {
        !available -> NearbyReadiness.UNAVAILABLE
        !allGranted -> NearbyReadiness.NEEDS_PERMISSION
        !bluetoothOn -> NearbyReadiness.BLUETOOTH_OFF
        needsLocationOn(sdk) && !locationOn -> NearbyReadiness.LOCATION_OFF
        else -> NearbyReadiness.READY
    }
}

/** Keeps an eye on [NearbyReadiness], but only while somebody is looking at it. */
class NearbyAccess(context: Context, scope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val checks = MutableStateFlow(0)

    val readiness: StateFlow<NearbyReadiness> = combine(switches(), checks) { _, _ -> check() }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(), NearbyReadiness.UNAVAILABLE)

    /** Permissions change without a broadcast, so screens call this when they come back to the front. */
    fun refresh() = checks.update { it + 1 }

    /** Emits at once, and again whenever Bluetooth or location is switched on or off. */
    private fun switches() = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply { addAction(LocationManager.PROVIDERS_CHANGED_ACTION) }
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        send(Unit)
        awaitClose { appContext.unregisterReceiver(receiver) }
    }.conflate()

    private fun check(): NearbyReadiness {
        val sdk = Build.VERSION.SDK_INT
        val adapter = appContext.getSystemService(BluetoothManager::class.java)?.adapter
        val playServices = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(appContext) == ConnectionResult.SUCCESS
        val location = appContext.getSystemService(LocationManager::class.java)
        return NearbyPermissions.readiness(
            sdk = sdk,
            available = adapter != null && playServices,
            allGranted = NearbyPermissions.required(sdk).all {
                ContextCompat.checkSelfPermission(appContext, it) == PackageManager.PERMISSION_GRANTED
            },
            bluetoothOn = runCatching { adapter?.isEnabled == true }.getOrDefault(false),
            locationOn = location != null && LocationManagerCompat.isLocationEnabled(location),
        )
    }
}
