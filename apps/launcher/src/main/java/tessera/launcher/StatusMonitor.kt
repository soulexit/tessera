package tessera.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executor

/** The phone's state for the status bar. Time is formatted by the caller, which knows the clock setting. */
data class PhoneStatus(
    val batteryPercent: Int = 100,
    val charging: Boolean = false,
    /** 0–4, or null with no SIM. */
    val cellLevel: Int? = null,
    /** 0–4, or null when not on Wi-Fi. */
    val wifiLevel: Int? = null,
    /** Bumped every minute, so the clock redraws. */
    val minute: Long = 0,
)

/**
 * Watches battery, Wi-Fi, mobile signal and the clock through ordinary Android APIs (no special
 * permissions). Call [start] once and [stop] when done.
 */
class StatusMonitor(private val context: Context) {
    private val _status = MutableStateFlow(PhoneStatus())
    val status: StateFlow<PhoneStatus> = _status.asStateFlow()

    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val telephony = context.getSystemService(TelephonyManager::class.java)
    private val mainExecutor: Executor = context.mainExecutor

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = readBattery(intent)
    }

    private val clockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = _status.update { it.copy(minute = System.currentTimeMillis() / 60_000) }
    }

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            val rssi = caps.signalStrength
            val level = if (rssi == NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED) 2 else wifiLevel(rssi)
            _status.update { it.copy(wifiLevel = level) }
        }

        override fun onLost(network: Network) = _status.update { it.copy(wifiLevel = null) }
    }

    // Android 12+ has TelephonyCallback; before that, PhoneStateListener.
    private val signalCallback: Any? = if (Build.VERSION.SDK_INT >= 31) {
        object : TelephonyCallback(), TelephonyCallback.SignalStrengthsListener {
            override fun onSignalStrengthsChanged(signal: SignalStrength) = setCell(signal.level)
        }
    } else {
        @Suppress("DEPRECATION")
        object : PhoneStateListener() {
            @Deprecated("Deprecated in Java")
            override fun onSignalStrengthsChanged(signal: SignalStrength) = setCell(signal.level)
        }
    }

    fun start() {
        context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(::readBattery)
        context.registerReceiver(clockReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        runCatching {
            connectivity?.registerNetworkCallback(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                wifiCallback,
            )
        }
        if (hasSim()) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 31) {
                    telephony?.registerTelephonyCallback(mainExecutor, signalCallback as TelephonyCallback)
                } else {
                    @Suppress("DEPRECATION")
                    telephony?.listen(signalCallback as PhoneStateListener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS)
                }
            }
        }
    }

    fun stop() {
        runCatching { context.unregisterReceiver(batteryReceiver) }
        runCatching { context.unregisterReceiver(clockReceiver) }
        runCatching { connectivity?.unregisterNetworkCallback(wifiCallback) }
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                telephony?.unregisterTelephonyCallback(signalCallback as TelephonyCallback)
            } else {
                @Suppress("DEPRECATION")
                telephony?.listen(signalCallback as PhoneStateListener, PhoneStateListener.LISTEN_NONE)
            }
        }
    }

    private fun hasSim() = telephony?.simState == TelephonyManager.SIM_STATE_READY

    private fun setCell(level: Int) = _status.update { it.copy(cellLevel = level.coerceIn(0, 4)) }

    private fun readBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        if (level >= 0 && scale > 0) _status.update { it.copy(batteryPercent = level * 100 / scale, charging = plugged) }
    }

    @Suppress("DEPRECATION")
    private fun wifiLevel(rssi: Int): Int =
        if (Build.VERSION.SDK_INT >= 30) {
            val wifi = context.getSystemService(WifiManager::class.java)
            val max = wifi?.maxSignalLevel ?: 4
            val level = wifi?.calculateSignalLevel(rssi) ?: 2
            if (max <= 0) 0 else (level * 4 + max / 2) / max
        } else {
            WifiManager.calculateSignalLevel(rssi, 5)
        }
}
