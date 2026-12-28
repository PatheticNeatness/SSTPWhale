package kittoku.osc.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.TileService
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.documentfile.provider.DocumentFile
import androidx.preference.PreferenceManager
import kittoku.osc.R
import kittoku.osc.SharedBridge
import kittoku.osc.activity.MainActivity
import kittoku.osc.control.Controller
import kittoku.osc.control.LogWriter
import kittoku.osc.control.VpnTrafficStats
import kittoku.osc.control.VpnTrafficTracker
import kittoku.osc.preference.OscPrefKey
import kittoku.osc.preference.accessor.getBooleanPrefValue
import kittoku.osc.preference.accessor.getIntPrefValue
import kittoku.osc.preference.accessor.getStringPrefValue
import kittoku.osc.preference.accessor.getURIPrefValue
import kittoku.osc.preference.accessor.resetReconnectionLife
import kittoku.osc.preference.accessor.setBooleanPrefValue
import kittoku.osc.preference.accessor.setIntPrefValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


internal const val ACTION_VPN_CONNECT = "kittoku.osc.connect"
internal const val ACTION_VPN_DISCONNECT = "kittoku.osc.disconnect"

// Silent channel IDs (replacing older default-importance noisy channels)
internal const val NOTIFICATION_ERROR_CHANNEL = "ERROR_SILENT"
internal const val NOTIFICATION_RECONNECT_CHANNEL = "RECONNECT_SILENT"
internal const val NOTIFICATION_DISCONNECT_CHANNEL = "STATUS_SILENT"
internal const val NOTIFICATION_CERTIFICATE_CHANNEL = "CERTIFICATE_SILENT"

private val LEGACY_NOISY_CHANNELS = arrayOf(
    "ERROR",
    "RECONNECT",
    "DISCONNECT",
    "CERTIFICATE",
)

internal const val NOTIFICATION_ERROR_ID = 1
internal const val NOTIFICATION_RECONNECT_ID = 2
internal const val NOTIFICATION_DISCONNECT_ID = 3
internal const val NOTIFICATION_CERTIFICATE_ID = 4


internal class SstpVpnService : VpnService() {
    private lateinit var prefs: SharedPreferences
    private lateinit var listener: SharedPreferences.OnSharedPreferenceChangeListener
    private lateinit var notificationManager: NotificationManagerCompat
    internal lateinit var scope: CoroutineScope

    internal var logWriter: LogWriter? = null
    private var controller: Controller? = null

    private var jobReconnect: Job? = null
    private var jobNotificationTicker: Job? = null

    private fun setRootState(state: Boolean) {
        setBooleanPrefValue(state, OscPrefKey.ROOT_STATE, prefs)
    }

    private fun requestTileListening() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            TileService.requestListeningState(
                this,
                ComponentName(this, SstpTileService::class.java)
            )
        }
    }

    override fun onCreate() {
        notificationManager = NotificationManagerCompat.from(this)
        ensureNotificationChannels()

        prefs = PreferenceManager.getDefaultSharedPreferences(this)

        listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == OscPrefKey.ROOT_STATE.name) {
                val newState = getBooleanPrefValue(OscPrefKey.ROOT_STATE, prefs)

                setBooleanPrefValue(newState, OscPrefKey.HOME_CONNECTOR, prefs)
                requestTileListening()
            }
        }

        prefs.registerOnSharedPreferenceChangeListener(listener)

        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_VPN_CONNECT -> {
                jobReconnect?.cancel()
                jobReconnect = null
                controller?.shutdownNow()
                controller = null
                jobNotificationTicker?.cancel()
                VpnTrafficTracker.reset()

                // Clear any previous error/reconnect banners when user starts a fresh attempt
                cancelNotification(NOTIFICATION_ERROR_ID)
                cancelNotification(NOTIFICATION_RECONNECT_ID)

                beForegrounded()
                resetReconnectionLife(prefs)
                if (getBooleanPrefValue(OscPrefKey.LOG_DO_SAVE_LOG, prefs)) {
                    prepareLogWriter()
                }

                logWriter?.write("Establish VPN connection")

                initializeClient()

                setRootState(true)

                START_STICKY
            }

            else -> {
                jobReconnect?.cancel()
                jobReconnect = null
                jobNotificationTicker?.cancel()

                val activeController = controller
                controller = null

                if (activeController != null) {
                    activeController.disconnect()
                } else {
                    close()
                }

                START_NOT_STICKY
            }
        }
    }

    override fun onRevoke() {
        jobReconnect?.cancel()
        jobReconnect = null
        jobNotificationTicker?.cancel()

        val activeController = controller
        controller = null

        if (activeController != null) {
            activeController.kill(isReconnectionRequested = false, cleanup = null)
        } else {
            close()
        }
        super.onRevoke()
    }

    internal fun onVpnConnected() {
        // Automatically dismiss any prior connection error & reconnect notifications once connected
        cancelNotification(NOTIFICATION_ERROR_ID)
        cancelNotification(NOTIFICATION_RECONNECT_ID)

        VpnTrafficTracker.markConnected()
        val initial = VpnTrafficTracker.sample()
        tryNotify(buildConnectedNotification(initial), NOTIFICATION_DISCONNECT_ID)

        jobNotificationTicker?.cancel()
        jobNotificationTicker = scope.launch {
            while (isActive) {
                delay(1_000L)
                val stats = VpnTrafficTracker.sample()
                if (stats.isConnected) {
                    tryNotify(buildConnectedNotification(stats), NOTIFICATION_DISCONNECT_ID)
                }
            }
        }
    }

    private fun initializeClient() {
        controller = Controller(SharedBridge(this)).also {
            it.launchJobMain()
        }
    }

    private fun prepareLogWriter() {
        val prefURI = getURIPrefValue(OscPrefKey.LOG_DIR, prefs)
        if (prefURI == null) {
            // In-app log viewer only when no external directory is configured
            logWriter = LogWriter(null)
            return
        }

        try {
            val currentDateTime = SimpleDateFormat("yyyyMMddHHmmss", Locale.getDefault()).format(Date())
            val filename = "log_osc_${currentDateTime}.txt"

            val dirURI = DocumentFile.fromTreeUri(this, prefURI)
            if (dirURI == null || !dirURI.canWrite()) {
                notifyError("LOG: ERR_NULL_DIRECTORY")
                logWriter = LogWriter(null)
                return
            }

            val fileURI = dirURI.createFile("text/plain", filename)
            if (fileURI == null) {
                notifyError("LOG: ERR_NULL_FILE")
                logWriter = LogWriter(null)
                return
            }

            val stream = contentResolver.openOutputStream(fileURI.uri, "wa")
            if (stream == null) {
                notifyError("LOG: ERR_NULL_STREAM")
                logWriter = LogWriter(null)
                return
            }

            logWriter = LogWriter(stream)
        } catch (_: Exception) {
            notifyError("LOG: ERR_STORAGE_ACCESS")
            logWriter = LogWriter(null)
        }
    }

    internal fun launchJobReconnect() {
        jobNotificationTicker?.cancel()
        VpnTrafficTracker.markDisconnected()

        jobReconnect = scope.launch {
            try {
                getIntPrefValue(OscPrefKey.RECONNECTION_LIFE, prefs).also {
                    val life = it - 1
                    setIntPrefValue(life, OscPrefKey.RECONNECTION_LIFE, prefs)

                    val message = "Reconnection will be tried (LIFE = $life)"
                    notifyMessage(message, NOTIFICATION_RECONNECT_ID, NOTIFICATION_RECONNECT_CHANNEL)
                    tryNotify(
                        buildStatusNotification(
                            title = "Reconnecting…",
                            text = "Retrying ${currentHostnameLabel()} ($life remaining)",
                        ),
                        NOTIFICATION_DISCONNECT_ID,
                    )
                    logWriter?.report(message)
                }

                delay(getIntPrefValue(OscPrefKey.RECONNECTION_INTERVAL, prefs) * 1000L)

                tryNotify(
                    buildStatusNotification(
                        title = "Connecting…",
                        text = "Negotiating SSTP tunnel to ${currentHostnameLabel()}",
                    ),
                    NOTIFICATION_DISCONNECT_ID,
                )
                initializeClient()
            } catch (_: CancellationException) {
            } finally {
                cancelNotification(NOTIFICATION_RECONNECT_ID)
            }
        }
    }

    private fun ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            LEGACY_NOISY_CHANNELS.forEach { legacyId ->
                notificationManager.deleteNotificationChannel(legacyId)
            }

            val channels = listOf(
                NotificationChannel(
                    NOTIFICATION_DISCONNECT_CHANNEL,
                    "VPN Connection Status",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Ongoing VPN status and live transfer speeds"
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
                NotificationChannel(
                    NOTIFICATION_ERROR_CHANNEL,
                    "Connection Errors",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Silent connection error alerts"
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
                NotificationChannel(
                    NOTIFICATION_RECONNECT_CHANNEL,
                    "Reconnection Status",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Silent auto-reconnection updates"
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
                NotificationChannel(
                    NOTIFICATION_CERTIFICATE_CHANNEL,
                    "Untrusted Certificates",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Download untrusted server certificates"
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
            )
            notificationManager.createNotificationChannels(channels)
        }
    }

    private fun currentHostnameLabel(): String {
        val host = getStringPrefValue(OscPrefKey.HOME_HOSTNAME, prefs).trim()
        return host.ifEmpty { getString(R.string.app_name) }
    }

    private fun createOpenAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            100,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createDisconnectIntent(): PendingIntent {
        return PendingIntent.getService(
            this,
            0,
            Intent(this, SstpVpnService::class.java).setAction(ACTION_VPN_DISCONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildStatusNotification(
        title: String,
        text: String,
        subText: String? = null,
        connectedSinceMs: Long = 0L,
    ): Notification {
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
            addAction(R.drawable.ic_baseline_close_24, "Disconnect", createDisconnectIntent())
        }.build()
    }

    private fun buildConnectedNotification(stats: VpnTrafficStats): Notification {
        val downSpeed = VpnTrafficTracker.formatRate(stats.rxBytesPerSec)
        val upSpeed = VpnTrafficTracker.formatRate(stats.txBytesPerSec)
        val totalDown = VpnTrafficTracker.formatBytes(stats.totalRxBytes)
        val totalUp = VpnTrafficTracker.formatBytes(stats.totalTxBytes)

        return buildStatusNotification(
            title = "Connected • ${currentHostnameLabel()}",
            text = "↓ $downSpeed  ↑ $upSpeed  •  Total ↓ $totalDown  ↑ $totalUp",
            subText = "Connected",
            connectedSinceMs = stats.connectedSinceWallMs,
        )
    }

    private fun beForegrounded() {
        ensureNotificationChannels()

        val notification = buildStatusNotification(
            title = "Connecting…",
            text = "Establishing SSTP tunnel to ${currentHostnameLabel()}",
        )

        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_DISCONNECT_ID, notification, foregroundType)
    }

    internal fun notifyMessage(message: String, id: Int, channel: String) {
        val title = when (channel) {
            NOTIFICATION_ERROR_CHANNEL -> "Connection Error"
            NOTIFICATION_RECONNECT_CHANNEL -> "Reconnecting"
            else -> getString(R.string.app_name)
        }
        NotificationCompat.Builder(this, channel).also {
            it.setSmallIcon(R.drawable.ic_baseline_vpn_lock_24)
            it.setContentTitle(title)
            it.setContentText(message)
            it.setPriority(NotificationCompat.PRIORITY_LOW)
            it.setSilent(true)
            it.setOnlyAlertOnce(true)
            it.setAutoCancel(true)
            it.setContentIntent(createOpenAppIntent())

            tryNotify(it.build(), id)
        }
    }

    internal fun notifyError(message: String) {
        notifyMessage(message, NOTIFICATION_ERROR_ID, NOTIFICATION_ERROR_CHANNEL)
    }

    internal fun tryNotify(notification: Notification, id: Int) {
        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            notificationManager.notify(id, notification)
        }
    }

    internal fun cancelNotification(id: Int) {
        notificationManager.cancel(id)
    }

    internal fun close() {
        jobNotificationTicker?.cancel()
        VpnTrafficTracker.markDisconnected()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        jobReconnect?.cancel()
        jobReconnect = null
        jobNotificationTicker?.cancel()
        VpnTrafficTracker.markDisconnected()

        logWriter?.write("Terminate VPN connection")
        logWriter?.close()
        logWriter = null

        controller?.shutdownNow()
        controller = null

        scope.cancel()

        setRootState(false)
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }
}
