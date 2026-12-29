package kittoku.osc.wireguard

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.preference.PreferenceManager
import kittoku.osc.R
import kittoku.osc.activity.MainActivity
import kittoku.osc.control.SessionLogStore
import kittoku.osc.control.VpnTrafficTracker
import kittoku.osc.preference.OscPrefKey
import kittoku.osc.preference.accessor.getBooleanPrefValue
import kittoku.osc.service.ACTION_VPN_DISCONNECT
import kittoku.osc.service.NOTIFICATION_DISCONNECT_CHANNEL
import kittoku.osc.service.NOTIFICATION_ERROR_CHANNEL
import kittoku.osc.service.SstpVpnService
import kittoku.osc.ui.locale.AppLanguageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.amnezia.awg.backend.BackendException
import org.amnezia.awg.backend.Tunnel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal const val ACTION_WG_CONNECT = "kittoku.osc.wg.connect"
internal const val ACTION_WG_DISCONNECT = "kittoku.osc.wg.disconnect"
internal const val EXTRA_WG_PROFILE_ID = "WG_PROFILE_ID"

private const val WG_NOTIFICATION_STATUS_ID = 103
private const val WG_NOTIFICATION_ERROR_ID = 104

internal class WireGuardService : Service() {
    private lateinit var notificationManager: NotificationManagerCompat
    private lateinit var scope: CoroutineScope

    private var activeTunnel: ManagedTunnel? = null
    private var activeProfileName: String = "WireGuard"
    private var jobConnect: Job? = null
    private var jobStatsTicker: Job? = null

    private var lastRxBytes = 0L
    private var lastTxBytes = 0L
    private var lastSampleElapsedMs = 0L
    private var connectedSinceWallMs = 0L

    private class ManagedTunnel(
        private val ifaceName: String,
        private val onStateChanged: (Tunnel.State) -> Unit,
    ) : Tunnel {
        override fun getName(): String = ifaceName
        override fun onStateChange(newState: Tunnel.State) = onStateChanged(newState)
        override fun isIpv4ResolutionPreferred(): Boolean = true
        override fun isMetered(): Boolean = false
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = NotificationManagerCompat.from(this)
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_WG_CONNECT -> {
                val profileId = intent.getStringExtra(EXTRA_WG_PROFILE_ID)
                val prefs = PreferenceManager.getDefaultSharedPreferences(this)
                val profile = profileId?.let { WireGuardProfileRepository.findById(it, prefs) }
                if (profile == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                activeProfileName = profile.name
                cancelNotification(WG_NOTIFICATION_ERROR_ID)
                beForegrounded(profile.name)
                startTunnel(profile)
                START_STICKY
            }

            else -> {
                disconnectAndStop()
                START_NOT_STICKY
            }
        }
    }

    private fun startTunnel(profile: WireGuardProfile) {
        jobConnect?.cancel()
        jobStatsTicker?.cancel()

        val summary = WireGuardConfigHelper.summarize(profile.configText)
        WireGuardManager.setState(
            WgRuntimeState(
                phase = WgConnectionPhase.CONNECTING,
                activeProfileId = profile.id,
                activeProfileName = profile.name,
                isAmneziaWg = summary.isAmneziaWg,
            ),
        )

        jobConnect = scope.launch {
            try {
                val prefs = PreferenceManager.getDefaultSharedPreferences(this@WireGuardService)
                // If SSTP is currently active, tear it down cleanly first so Android VPN slots don't collide
                if (getBooleanPrefValue(OscPrefKey.ROOT_STATE, prefs)) {
                    logWg("Stopping active SSTP tunnel before starting WireGuard")
                    startService(Intent(this@WireGuardService, SstpVpnService::class.java).setAction(ACTION_VPN_DISCONNECT))
                    var waited = 0
                    while (getBooleanPrefValue(OscPrefKey.ROOT_STATE, prefs) && waited < 20) {
                        delay(100L)
                        waited += 1
                    }
                }

                val backend = WireGuardManager.getBackend(this@WireGuardService)
                // Tear down any previous WireGuard tunnel cleanly
                activeTunnel?.let { previous ->
                    runCatching { backend.setState(previous, Tunnel.State.DOWN, null) }
                    activeTunnel = null
                }

                val config = WireGuardConfigHelper.parse(profile.configText)
                val ifaceName = WireGuardConfigHelper.safeInterfaceName(profile.id)
                val protocolLabel = if (summary.isAmneziaWg) "AmneziaWG" else "WireGuard"
                logWg("Establishing $protocolLabel tunnel \"${profile.name}\" ($ifaceName)")

                val tunnel = ManagedTunnel(ifaceName) { newState ->
                    if (newState == Tunnel.State.DOWN && activeTunnel?.name == ifaceName) {
                        logWg("$protocolLabel tunnel \"${profile.name}\" went DOWN")
                        jobStatsTicker?.cancel()
                        activeTunnel = null
                        WireGuardManager.setState(WgRuntimeState())
                        ServiceCompat.stopForeground(this@WireGuardService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
                activeTunnel = tunnel

                backend.setState(tunnel, Tunnel.State.UP, config)

                val nowWall = System.currentTimeMillis()
                val nowElapsed = SystemClock.elapsedRealtime()
                connectedSinceWallMs = nowWall
                lastRxBytes = 0L
                lastTxBytes = 0L
                lastSampleElapsedMs = nowElapsed

                cancelNotification(WG_NOTIFICATION_ERROR_ID)
                logWg("$protocolLabel tunnel \"${profile.name}\" is UP")

                WireGuardManager.setState(
                    WgRuntimeState(
                        phase = WgConnectionPhase.CONNECTED,
                        activeProfileId = profile.id,
                        activeProfileName = profile.name,
                        isAmneziaWg = summary.isAmneziaWg,
                        connectedSinceWallMs = nowWall,
                        resolvedEndpoint = summary.endpoint,
                    ),
                )

                tryNotify(
                    buildConnectedNotification(profile.name, 0L, 0L, 0L, 0L),
                    WG_NOTIFICATION_STATUS_ID,
                )

                startStatsPolling(tunnel, profile.name)
            } catch (_: CancellationException) {
                // Cancelled by disconnect or replacement
            } catch (e: Exception) {
                val reason = when (e) {
                    is BackendException -> "${e.reason.name}${e.message?.let { ": $it" }.orEmpty()}"
                    else -> e.message ?: e.javaClass.simpleName
                }
                logWg("WireGuard error: $reason")
                activeTunnel = null
                WireGuardManager.setState(
                    WgRuntimeState(
                        phase = WgConnectionPhase.DISCONNECTED,
                        lastError = reason,
                    ),
                )
                notifyError(reason)
                ServiceCompat.stopForeground(this@WireGuardService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun startStatsPolling(tunnel: ManagedTunnel, profileName: String) {
        jobStatsTicker?.cancel()
        jobStatsTicker = scope.launch {
            val backend = WireGuardManager.getBackend(this@WireGuardService)
            while (isActive) {
                delay(1_000L)
                val stats = runCatching { backend.getStatistics(tunnel) }.getOrNull() ?: continue
                val totalRx = stats.totalRx()
                val totalTx = stats.totalTx()
                val nowElapsed = SystemClock.elapsedRealtime()
                val elapsedMs = (nowElapsed - lastSampleElapsedMs).coerceAtLeast(1L)

                val rxSpeed = ((totalRx - lastRxBytes).coerceAtLeast(0L) * 1000L) / elapsedMs
                val txSpeed = ((totalTx - lastTxBytes).coerceAtLeast(0L) * 1000L) / elapsedMs

                lastRxBytes = totalRx
                lastTxBytes = totalTx
                lastSampleElapsedMs = nowElapsed

                var latestHandshake = 0L
                var resolvedEndpoint: String? = null
                for (peerKey in stats.peers()) {
                    val peerStats = stats.peer(peerKey) ?: continue
                    if (peerStats.latestHandshakeEpochMillis() > latestHandshake) {
                        latestHandshake = peerStats.latestHandshakeEpochMillis()
                    }
                    if (resolvedEndpoint.isNullOrBlank() && !peerStats.resolvedEndpoint().isNullOrBlank()) {
                        resolvedEndpoint = peerStats.resolvedEndpoint()
                    }
                }

                WireGuardManager.updateState { current ->
                    if (current.phase != WgConnectionPhase.CONNECTED) {
                        current
                    } else {
                        current.copy(
                            rxBytesPerSec = rxSpeed,
                            txBytesPerSec = txSpeed,
                            totalRxBytes = totalRx,
                            totalTxBytes = totalTx,
                            latestHandshakeEpochMs = latestHandshake,
                            resolvedEndpoint = resolvedEndpoint ?: current.resolvedEndpoint,
                        )
                    }
                }

                tryNotify(
                    buildConnectedNotification(profileName, rxSpeed, txSpeed, totalRx, totalTx),
                    WG_NOTIFICATION_STATUS_ID,
                )
            }
        }
    }

    private fun disconnectAndStop() {
        jobConnect?.cancel()
        jobStatsTicker?.cancel()

        val tunnelToStop = activeTunnel
        activeTunnel = null
        WireGuardManager.setState(WgRuntimeState())

        scope.launch {
            if (tunnelToStop != null) {
                logWg("Disconnecting WireGuard tunnel \"$activeProfileName\"")
                runCatching {
                    WireGuardManager.getBackend(this@WireGuardService)
                        .setState(tunnelToStop, Tunnel.State.DOWN, null)
                }
            }
            ServiceCompat.stopForeground(this@WireGuardService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        jobConnect?.cancel()
        jobStatsTicker?.cancel()

        val tunnelToStop = activeTunnel
        activeTunnel = null
        if (tunnelToStop != null) {
            runCatching {
                WireGuardManager.getBackend(this)
                    .setState(tunnelToStop, Tunnel.State.DOWN, null)
            }
        }
        WireGuardManager.setState(WgRuntimeState())
        scope.cancel()
        super.onDestroy()
    }

    private fun localizedRes() = AppLanguageManager.localizedContext(this)

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val loc = localizedRes()
            val channels = listOf(
                NotificationChannel(
                    NOTIFICATION_DISCONNECT_CHANNEL,
                    loc.getString(R.string.notif_channel_status),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = loc.getString(R.string.notif_channel_status_desc)
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
                NotificationChannel(
                    NOTIFICATION_ERROR_CHANNEL,
                    loc.getString(R.string.notif_channel_error),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = loc.getString(R.string.notif_channel_error_desc)
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
            )
            notificationManager.createNotificationChannels(channels)
        }
    }

    private fun createOpenAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            200,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createDisconnectIntent(): PendingIntent {
        val intent = Intent(this, WireGuardService::class.java).setAction(ACTION_WG_DISCONNECT)
        return PendingIntent.getService(
            this,
            201,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildStatusNotification(
        title: String,
        text: String,
        subText: String? = null,
        connectedSinceMs: Long = 0L,
    ): Notification {
        val loc = localizedRes()
        return NotificationCompat.Builder(this, NOTIFICATION_DISCONNECT_CHANNEL).apply {
            setSmallIcon(R.drawable.ic_baseline_vpn_lock_24)
            setContentTitle(title)
            setContentText(text)
            if (subText != null) {
                setSubText(subText)
            }
            if (connectedSinceMs > 0L) {
                setWhen(connectedSinceMs)
                setShowWhen(true)
                setUsesChronometer(true)
            } else {
                setShowWhen(false)
            }
            setOngoing(true)
            setAutoCancel(false)
            setOnlyAlertOnce(true)
            setSilent(true)
            setPriority(NotificationCompat.PRIORITY_LOW)
            setCategory(NotificationCompat.CATEGORY_SERVICE)
            setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            setContentIntent(createOpenAppIntent())
            addAction(
                R.drawable.ic_baseline_close_24,
                loc.getString(R.string.notif_action_disconnect),
                createDisconnectIntent(),
            )
        }.build()
    }

    private fun buildConnectedNotification(
        profileName: String,
        rxSpeed: Long,
        txSpeed: Long,
        totalRx: Long,
        totalTx: Long,
    ): Notification {
        val loc = localizedRes()
        val downSpeed = VpnTrafficTracker.formatRate(rxSpeed)
        val upSpeed = VpnTrafficTracker.formatRate(txSpeed)
        val totalDown = VpnTrafficTracker.formatBytes(totalRx)
        val totalUp = VpnTrafficTracker.formatBytes(totalTx)

        return buildStatusNotification(
            title = loc.getString(R.string.notif_connected_title, profileName),
            text = loc.getString(R.string.notif_connected_stats, downSpeed, upSpeed, totalDown, totalUp),
            subText = "WireGuard",
            connectedSinceMs = connectedSinceWallMs,
        )
    }

    private fun beForegrounded(profileName: String) {
        ensureChannels()
        val loc = localizedRes()
        val notification = buildStatusNotification(
            title = loc.getString(R.string.notif_connecting_title),
            text = loc.getString(R.string.wg_notif_connecting_text, profileName),
        )
        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, WG_NOTIFICATION_STATUS_ID, notification, foregroundType)
    }

    private fun notifyError(message: String) {
        val loc = localizedRes()
        val notification = NotificationCompat.Builder(this, NOTIFICATION_ERROR_CHANNEL).apply {
            setSmallIcon(R.drawable.ic_baseline_vpn_lock_24)
            setContentTitle(loc.getString(R.string.notif_error_header))
            setContentText(message)
            setPriority(NotificationCompat.PRIORITY_LOW)
            setSilent(true)
            setOnlyAlertOnce(true)
            setAutoCancel(true)
            setContentIntent(createOpenAppIntent())
        }.build()
        tryNotify(notification, WG_NOTIFICATION_ERROR_ID)
    }

    private fun tryNotify(notification: Notification, id: Int) {
        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            notificationManager.notify(id, notification)
        }
    }

    private fun cancelNotification(id: Int) {
        notificationManager.cancel(id)
    }

    private fun logWg(message: String) {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())
        SessionLogStore.append(ts, "WG: $message")
    }
}
