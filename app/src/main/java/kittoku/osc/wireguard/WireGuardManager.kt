package kittoku.osc.wireguard

import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.amnezia.awg.backend.GoBackend
import org.amnezia.awg.backend.NoopTunnelActionHandler

internal enum class WgConnectionPhase {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
}

internal data class WgRuntimeState(
    val phase: WgConnectionPhase = WgConnectionPhase.DISCONNECTED,
    val activeProfileId: String? = null,
    val activeProfileName: String? = null,
    val isAmneziaWg: Boolean = false,
    val connectedSinceWallMs: Long = 0L,
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
    val latestHandshakeEpochMs: Long = 0L,
    val resolvedEndpoint: String? = null,
    val lastError: String? = null,
) {
    val isActive: Boolean
        get() = phase != WgConnectionPhase.DISCONNECTED
}

internal object WireGuardManager {
    private val backendLock = Any()

    @Volatile
    private var backendInstance: GoBackend? = null

    private val _state = MutableStateFlow(WgRuntimeState())
    val state: StateFlow<WgRuntimeState> = _state.asStateFlow()

    fun getBackend(context: Context): GoBackend {
        backendInstance?.let { return it }
        synchronized(backendLock) {
            backendInstance?.let { return it }
            return GoBackend(context.applicationContext, NoopTunnelActionHandler()).also {
                backendInstance = it
            }
        }
    }

    internal fun updateState(transform: (WgRuntimeState) -> WgRuntimeState) {
        _state.value = transform(_state.value)
    }

    internal fun setState(newState: WgRuntimeState) {
        _state.value = newState
    }

    fun connect(context: Context, profile: WireGuardProfile) {
        val intent = Intent(context, WireGuardService::class.java).apply {
            action = ACTION_WG_CONNECT
            putExtra(EXTRA_WG_PROFILE_ID, profile.id)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun disconnect(context: Context) {
        if (!_state.value.isActive) return
        val intent = Intent(context, WireGuardService::class.java).apply {
            action = ACTION_WG_DISCONNECT
        }
        context.startService(intent)
    }
}
