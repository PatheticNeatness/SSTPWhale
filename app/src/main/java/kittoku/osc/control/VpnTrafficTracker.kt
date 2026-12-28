package kittoku.osc.control

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

internal data class VpnTrafficStats(
    val isConnected: Boolean = false,
    val connectedSinceWallMs: Long = 0L,
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
)

internal object VpnTrafficTracker {
    private val rxCounter = AtomicLong(0L)
    private val txCounter = AtomicLong(0L)

    @Volatile
    private var lastRxSnapshot = 0L

    @Volatile
    private var lastTxSnapshot = 0L

    @Volatile
    private var lastSampleMs = 0L

    @Volatile
    private var connectedSinceMs = 0L

    @Volatile
    private var connected = false

    private val _stats = MutableStateFlow(VpnTrafficStats())
    val stats: StateFlow<VpnTrafficStats> = _stats.asStateFlow()

    fun reset() {
        rxCounter.set(0L)
        txCounter.set(0L)
        lastRxSnapshot = 0L
        lastTxSnapshot = 0L
        lastSampleMs = System.currentTimeMillis()
        connectedSinceMs = 0L
        connected = false
        _stats.value = VpnTrafficStats()
    }

    fun markConnected() {
        val now = System.currentTimeMillis()
        connected = true
        connectedSinceMs = now
        lastRxSnapshot = rxCounter.get()
        lastTxSnapshot = txCounter.get()
        lastSampleMs = now
        _stats.value = VpnTrafficStats(
            isConnected = true,
            connectedSinceWallMs = now,
            rxBytesPerSec = 0L,
            txBytesPerSec = 0L,
            totalRxBytes = lastRxSnapshot,
            totalTxBytes = lastTxSnapshot,
        )
    }

    fun markDisconnected() {
        connected = false
        connectedSinceMs = 0L
        _stats.value = VpnTrafficStats()
    }

    fun recordRx(bytes: Int) {
        if (bytes > 0) rxCounter.addAndGet(bytes.toLong())
    }

    fun recordTx(bytes: Int) {
        if (bytes > 0) txCounter.addAndGet(bytes.toLong())
    }

    fun sample(): VpnTrafficStats {
        val now = System.currentTimeMillis()
        val rx = rxCounter.get()
        val tx = txCounter.get()
        val elapsedMs = (now - lastSampleMs).coerceAtLeast(1L)

        val rxSpeed = ((rx - lastRxSnapshot).coerceAtLeast(0L) * 1000L) / elapsedMs
        val txSpeed = ((tx - lastTxSnapshot).coerceAtLeast(0L) * 1000L) / elapsedMs

        lastRxSnapshot = rx
        lastTxSnapshot = tx
        lastSampleMs = now

        val snapshot = VpnTrafficStats(
            isConnected = connected,
            connectedSinceWallMs = connectedSinceMs,
            rxBytesPerSec = rxSpeed,
            txBytesPerSec = txSpeed,
            totalRxBytes = rx,
            totalTxBytes = tx,
        )
        _stats.value = snapshot
        return snapshot
    }

    fun formatRate(bytesPerSec: Long): String {
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatBytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b < 1024L -> "$b B"
            b < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", b / 1024.0)
            b < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024.0 * 1024.0))
        }
    }
}
