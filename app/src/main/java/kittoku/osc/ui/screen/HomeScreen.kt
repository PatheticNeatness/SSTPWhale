package kittoku.osc.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kittoku.osc.DEFAULT_MTU
import kittoku.osc.control.SessionLogEntry
import kittoku.osc.control.SessionLogStore
import kittoku.osc.control.VpnTrafficStats
import kittoku.osc.control.VpnTrafficTracker
import kittoku.osc.preference.OscPrefKey
import kittoku.osc.ui.components.ExpressiveSectionHeader
import kittoku.osc.ui.components.SegmentedActionItem
import kittoku.osc.ui.components.TextSettingDialog
import kittoku.osc.ui.state.OscUiState
import kittoku.osc.ui.state.VpnConnectionPhase
import kittoku.osc.ui.state.VpnSessionDetails
import kittoku.osc.ui.theme.MonoTechnicalStyle
import kittoku.osc.update.AppUpdateInfo

private enum class HomeCredentialDialog {
    HOSTNAME,
    USERNAME,
    PASSWORD,
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun HomeScreen(
    state: OscUiState,
    onToggleConnection: (Boolean) -> Unit,
    onUpdateString: (OscPrefKey, String) -> Unit,
    availableUpdate: AppUpdateInfo? = null,
    onOpenUpdateDialog: () -> Unit = {},
    onOpenLogViewer: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
) {
    var activeDialog by remember { mutableStateOf<HomeCredentialDialog?>(null) }
    val logEntries by SessionLogStore.entries.collectAsState()
    val trafficStats by VpnTrafficTracker.stats.collectAsState()
    val context = LocalContext.current

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 104.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (availableUpdate != null) {
            item(key = "update_available_banner") {
                UpdateAvailableBanner(
                    update = availableUpdate,
                    onClick = onOpenUpdateDialog,
                )
            }
        }

        item(key = "hero_connection_card") {
            VpnHeroCard(
                state = state,
                trafficStats = trafficStats,
                onToggleConnection = onToggleConnection,
            )
        }

        item(key = "credentials_section") {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = "Server Credentials",
                    icon = Icons.Rounded.Key,
                    subtitle = "SSTP endpoint and account authentication",
                )
                Spacer(Modifier.height(2.dp))
                SegmentedActionItem(
                    index = 0,
                    count = 3,
                    title = "Hostname",
                    summary = state.hostname.ifEmpty { "Not configured" },
                    leadingIcon = Icons.Rounded.Dns,
                    onClick = { activeDialog = HomeCredentialDialog.HOSTNAME },
                )
                SegmentedActionItem(
                    index = 1,
                    count = 3,
                    title = "Username",
                    summary = state.username.ifEmpty { "Not entered" },
                    leadingIcon = Icons.Rounded.Person,
                    onClick = { activeDialog = HomeCredentialDialog.USERNAME },
                )
                SegmentedActionItem(
                    index = 2,
                    count = 3,
                    title = "Password",
                    summary = if (state.password.isEmpty()) "Not entered" else "••••••••••••",
                    leadingIcon = Icons.Rounded.Lock,
                    onClick = { activeDialog = HomeCredentialDialog.PASSWORD },
                )
            }
        }

        item(key = "status_section") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExpressiveSectionHeader(
                    title = when (state.connectionPhase) {
                        VpnConnectionPhase.CONNECTED -> "Active Session"
                        VpnConnectionPhase.CONNECTING -> "Tunnel Handshake"
                        VpnConnectionPhase.DISCONNECTED -> "Session Overview"
                    },
                    icon = Icons.Rounded.Shield,
                    subtitle = when (state.connectionPhase) {
                        VpnConnectionPhase.CONNECTED -> "Live SSL/TLS, IP, DNS and routing parameters"
                        VpnConnectionPhase.CONNECTING -> "Negotiating SSTP and PPP layers"
                        VpnConnectionPhase.DISCONNECTED -> "Current profile readiness summary"
                    },
                )

                when (state.connectionPhase) {
                    VpnConnectionPhase.CONNECTED -> {
                        SessionTelemetryCard(details = state.sessionDetails)
                    }
                    VpnConnectionPhase.CONNECTING -> {
                        ConnectingTelemetryCard(state = state)
                    }
                    VpnConnectionPhase.DISCONNECTED -> {
                        ReadinessSummaryCard(state = state)
                    }
                }
            }
        }

        if (state.logSaveEnabled) {
            item(key = "live_log_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpressiveSectionHeader(
                        title = "Connection Log",
                        icon = Icons.Rounded.Description,
                        subtitle = if (logEntries.isEmpty()) {
                            "Live diagnostics will appear here when connecting"
                        } else {
                            "${logEntries.size} recorded event(s)"
                        },
                    )
                    LiveLogPreviewCard(
                        entries = logEntries,
                        onCopy = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText(
                                    "SSTPWhale Log",
                                    SessionLogStore.formatAll(logEntries),
                                ),
                            )
                            onShowMessage("Log copied to clipboard")
                        },
                        onClear = {
                            SessionLogStore.clear()
                            onShowMessage("Log cleared")
                        },
                        onExpand = onOpenLogViewer,
                    )
                }
            }
        }
    }

    when (activeDialog) {
        HomeCredentialDialog.HOSTNAME -> {
            TextSettingDialog(
                title = "Hostname",
                initialValue = state.hostname,
                hint = "vpn.example.com",
                onDismiss = { activeDialog = null },
                onConfirm = { value ->
                    onUpdateString(OscPrefKey.HOME_HOSTNAME, value)
                    activeDialog = null
                },
            )
        }
        HomeCredentialDialog.USERNAME -> {
            TextSettingDialog(
                title = "Username",
                initialValue = state.username,
                hint = "alice",
                onDismiss = { activeDialog = null },
                onConfirm = { value ->
                    onUpdateString(OscPrefKey.HOME_USERNAME, value)
                    activeDialog = null
                },
            )
        }
        HomeCredentialDialog.PASSWORD -> {
            TextSettingDialog(
                title = "Password",
                initialValue = state.password,
                isPassword = true,
                onDismiss = { activeDialog = null },
                onConfirm = { value ->
                    onUpdateString(OscPrefKey.HOME_PASSWORD, value)
                    activeDialog = null
                },
            )
        }
        null -> Unit
    }
}

@Composable
private fun UpdateAvailableBanner(
    update: AppUpdateInfo,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SSTPWhale v${update.versionName} available",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = "Tap to view release notes and update",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VpnHeroCard(
    state: OscUiState,
    trafficStats: VpnTrafficStats,
    onToggleConnection: (Boolean) -> Unit,
) {
    val phase = state.connectionPhase
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()

    val containerColor by animateColorAsState(
        targetValue = when (phase) {
            VpnConnectionPhase.CONNECTED -> MaterialTheme.colorScheme.primaryContainer
            VpnConnectionPhase.CONNECTING -> MaterialTheme.colorScheme.secondaryContainer
            VpnConnectionPhase.DISCONNECTED -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = effectsSpec,
        label = "heroContainerColor",
    )

    val contentColor by animateColorAsState(
        targetValue = when (phase) {
            VpnConnectionPhase.CONNECTED -> MaterialTheme.colorScheme.onPrimaryContainer
            VpnConnectionPhase.CONNECTING -> MaterialTheme.colorScheme.onSecondaryContainer
            VpnConnectionPhase.DISCONNECTED -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = effectsSpec,
        label = "heroContentColor",
    )

    val badgeContainerColor by animateColorAsState(
        targetValue = when (phase) {
            VpnConnectionPhase.CONNECTED -> MaterialTheme.colorScheme.primary
            VpnConnectionPhase.CONNECTING -> MaterialTheme.colorScheme.tertiaryContainer
            VpnConnectionPhase.DISCONNECTED -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = effectsSpec,
        label = "badgeContainerColor",
    )

    val badgeContentColor by animateColorAsState(
        targetValue = when (phase) {
            VpnConnectionPhase.CONNECTED -> MaterialTheme.colorScheme.onPrimary
            VpnConnectionPhase.CONNECTING -> MaterialTheme.colorScheme.onTertiaryContainer
            VpnConnectionPhase.DISCONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = effectsSpec,
        label = "badgeContentColor",
    )

    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    color = badgeContainerColor,
                    contentColor = badgeContentColor,
                    shape = CircleShape,
                    modifier = Modifier.size(60.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = phase,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "heroBadgeIcon",
                        ) { targetPhase ->
                            when (targetPhase) {
                                VpnConnectionPhase.CONNECTING -> {
                                    LoadingIndicator(
                                        modifier = Modifier.size(38.dp),
                                        color = badgeContentColor,
                                    )
                                }
                                VpnConnectionPhase.CONNECTED -> {
                                    Icon(
                                        imageVector = Icons.Rounded.VpnLock,
                                        contentDescription = "Connected",
                                        modifier = Modifier.size(30.dp),
                                    )
                                }
                                VpnConnectionPhase.DISCONNECTED -> {
                                    Icon(
                                        imageVector = Icons.Rounded.Shield,
                                        contentDescription = "Disconnected",
                                        modifier = Modifier.size(30.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = when (phase) {
                            VpnConnectionPhase.CONNECTED -> "Tunnel Active"
                            VpnConnectionPhase.CONNECTING -> "Connecting…"
                            VpnConnectionPhase.DISCONNECTED -> "Disconnected"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = if (state.hostname.isNotBlank()) {
                            "${state.hostname}:${state.sslPort}"
                        } else {
                            "Enter a server hostname to begin"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            AnimatedVisibility(
                visible = phase == VpnConnectionPhase.CONNECTING,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.5f),
                )
            }

            AnimatedVisibility(
                visible = phase == VpnConnectionPhase.CONNECTED,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TrafficStatChip(
                        label = "Download",
                        rate = "↓ ${VpnTrafficTracker.formatRate(trafficStats.rxBytesPerSec)}",
                        total = VpnTrafficTracker.formatBytes(trafficStats.totalRxBytes),
                        modifier = Modifier.weight(1f),
                    )
                    TrafficStatChip(
                        label = "Upload",
                        rate = "↑ ${VpnTrafficTracker.formatRate(trafficStats.txBytesPerSec)}",
                        total = VpnTrafficTracker.formatBytes(trafficStats.totalTxBytes),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            ToggleButton(
                checked = state.isVpnActive,
                onCheckedChange = onToggleConnection,
                shapes = ToggleButtonDefaults.shapesFor(56.dp),
                colors = ToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    checkedContainerColor = MaterialTheme.colorScheme.tertiary,
                    checkedContentColor = MaterialTheme.colorScheme.onTertiary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Icon(
                    imageVector = if (state.isVpnActive) {
                        Icons.Rounded.LinkOff
                    } else {
                        Icons.Rounded.PowerSettingsNew
                    },
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = when (phase) {
                        VpnConnectionPhase.CONNECTED -> "Disconnect VPN"
                        VpnConnectionPhase.CONNECTING -> "Cancel Connection"
                        VpnConnectionPhase.DISCONNECTED -> "Connect VPN"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionTelemetryCard(details: VpnSessionDetails) {
    val hasStructured = details.sslProtocol != null ||
        details.assignedIps.isNotEmpty() ||
        details.dnsServers.isNotEmpty() ||
        details.routes.isNotEmpty()

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!hasStructured) {
                Text(
                    text = details.rawStatus.ifEmpty { "No Connection Established" },
                    style = MonoTechnicalStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }

            if (details.sslProtocol != null || details.sslCipherSuite != null) {
                TelemetryBlock(
                    icon = Icons.Rounded.Security,
                    label = "SSL / TLS Parameters",
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        details.sslProtocol?.let {
                            TelemetryPill(
                                text = it,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        details.sslCipherSuite?.let {
                            TelemetryPill(
                                text = it,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }

            if (details.assignedIps.isNotEmpty()) {
                TelemetryBlock(
                    icon = Icons.Rounded.Language,
                    label = "Assigned IP Address",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        details.assignedIps.forEach { ip ->
                            Text(
                                text = ip,
                                style = MonoTechnicalStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            if (details.dnsServers.isNotEmpty()) {
                TelemetryBlock(
                    icon = Icons.Rounded.Router,
                    label = "DNS Server Address",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        details.dnsServers.forEach { dns ->
                            Text(
                                text = dns,
                                style = MonoTechnicalStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            if (details.routes.isNotEmpty()) {
                TelemetryBlock(
                    icon = Icons.AutoMirrored.Rounded.AltRoute,
                    label = "Routing",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        details.routes.forEach { route ->
                            Text(
                                text = route,
                                style = MonoTechnicalStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (details.appRuleLabel != null && details.appRuleApps.isNotEmpty()) {
                TelemetryBlock(
                    icon = Icons.Rounded.Apps,
                    label = details.appRuleLabel,
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        details.appRuleApps.forEach { appLabel ->
                            TelemetryPill(
                                text = appLabel,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectingTelemetryCard(state: OscUiState) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Establishing SSTP over HTTPS tunnel to ${state.hostname.ifEmpty { "server" }}:${state.sslPort}…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TelemetryPill(
                    text = "TLS: ${state.sslVersion}",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                if (state.pppAdjustTcpMss || state.pppMtu != DEFAULT_MTU) {
                    val label = if (state.pppAdjustTcpMss) {
                        "MTU ${state.pppMtu} • TCP MSS"
                    } else {
                        "MTU ${state.pppMtu}"
                    }
                    TelemetryPill(
                        text = label,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                if (state.proxyEnabled) {
                    TelemetryPill(
                        text = "Proxy: ${state.proxyHostname}:${state.proxyPort}",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadinessSummaryCard(state: OscUiState) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "No active connection. Active parameters for next session:",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TelemetryPill(
                    text = "Port ${state.sslPort}",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                TelemetryPill(
                    text = "SSL ${state.sslVersion}",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                if (state.sslTimeout != 10) {
                    TelemetryPill(
                        text = "SSL Timeout ${state.sslTimeout}s",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                val ipModes = buildList {
                    if (state.pppIpv4Enabled) add("IPv4")
                    if (state.pppIpv6Enabled) add("IPv6")
                }.joinToString(" + ").ifEmpty { "No IP" }
                TelemetryPill(
                    text = ipModes,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                if (state.pppAuthProtocols.isNotEmpty()) {
                    TelemetryPill(
                        text = state.pppAuthProtocols.sorted().joinToString(" / "),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                if (state.pppAdjustTcpMss || state.pppMtu != DEFAULT_MTU) {
                    val label = if (state.pppAdjustTcpMss) {
                        "MTU ${state.pppMtu} • TCP MSS"
                    } else {
                        "MTU ${state.pppMtu}"
                    }
                    TelemetryPill(
                        text = label,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                if (state.proxyEnabled) {
                    TelemetryPill(
                        text = "HTTP Proxy",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                if (state.routeEnableAppBasedRule) {
                    val label = if (state.isAllowedAppList) "Allowed" else "Disallowed"
                    TelemetryPill(
                        text = "${state.routeSelectedApps.size} $label Apps",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                if (state.reconnectionEnabled) {
                    TelemetryPill(
                        text = "Auto-Reconnect (${state.reconnectionCount}×)",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun TrafficStatChip(
    label: String,
    rate: String,
    total: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
            )
            Text(
                text = rate,
                style = MonoTechnicalStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Total $total",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
            )
        }
    }
}

@Composable
private fun LiveLogPreviewCard(
    entries: List<SessionLogEntry>,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onExpand: () -> Unit,
) {
    val recent = remember(entries) { entries.takeLast(8) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (recent.isEmpty()) {
                Text(
                    text = "No log entries yet. Tap Connect VPN to capture live SSL, DNS, TCP, and PPP events.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        recent.forEach { entry ->
                            Text(
                                text = "[${entry.shortTimestamp}] ${entry.message}",
                                style = MonoTechnicalStyle,
                                color = if (entry.isError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onExpand,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInFull,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Open Log Viewer")
                }
                IconButton(
                    enabled = entries.isNotEmpty(),
                    onClick = onCopy,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy log",
                    )
                }
                IconButton(
                    enabled = entries.isNotEmpty(),
                    onClick = onClear,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = "Clear log",
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryBlock(
    icon: ImageVector,
    label: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        content()
    }
}

@Composable
private fun TelemetryPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
