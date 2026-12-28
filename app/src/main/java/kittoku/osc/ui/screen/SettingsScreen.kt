package kittoku.osc.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Http
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kittoku.osc.BuildConfig
import kittoku.osc.MAX_MRU
import kittoku.osc.MAX_MTU
import kittoku.osc.MIN_MRU
import kittoku.osc.MIN_MTU
import kittoku.osc.control.SessionLogStore
import kittoku.osc.io.TcpMssClamper
import kittoku.osc.preference.AUTH_PROTOCOL_EAP_MSCHAPv2
import kittoku.osc.preference.AUTH_PROTOCOL_MSCHAPv2
import kittoku.osc.preference.AUTH_PROTOCOl_PAP
import kittoku.osc.preference.OscPrefKey
import kittoku.osc.ui.components.ExpressiveSectionHeader
import kittoku.osc.ui.components.IntSettingDialog
import kittoku.osc.ui.components.MultiSelectDialog
import kittoku.osc.ui.components.SegmentedActionItem
import kittoku.osc.ui.components.SegmentedCheckboxItem
import kittoku.osc.ui.components.SegmentedSwitchItem
import kittoku.osc.ui.components.SingleSelectDialog
import kittoku.osc.ui.components.TextSettingDialog
import kittoku.osc.ui.state.OscUiState
import kittoku.osc.update.AppUpdateInfo
import javax.net.ssl.SSLContext

private sealed interface SettingDialogState {
    data object SslPort : SettingDialogState
    data object SslTimeout : SettingDialogState
    data object SslVersion : SettingDialogState
    data object SslSuites : SettingDialogState
    data object SslCustomSni : SettingDialogState
    data object ProxyHostname : SettingDialogState
    data object ProxyPort : SettingDialogState
    data object ProxyUsername : SettingDialogState
    data object ProxyPassword : SettingDialogState
    data object PppMru : SettingDialogState
    data object PppMtu : SettingDialogState
    data object PppAuthProtocols : SettingDialogState
    data object PppAuthTimeout : SettingDialogState
    data object PppStaticIpv4 : SettingDialogState
    data object DnsCustomAddress : SettingDialogState
    data object RouteCustomRoutes : SettingDialogState
    data object ReconnectionCount : SettingDialogState
    data object ReconnectionInterval : SettingDialogState
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsScreen(
    state: OscUiState,
    onUpdateBoolean: (OscPrefKey, Boolean) -> Unit,
    onUpdateInt: (OscPrefKey, Int) -> Unit,
    onUpdateString: (OscPrefKey, String) -> Unit,
    onUpdateStringSet: (OscPrefKey, Set<String>) -> Unit,
    onPickCertDir: () -> Unit,
    onPickLogDir: () -> Unit,
    onOpenLogViewer: () -> Unit = {},
    onOpenAppsSelector: () -> Unit,
    availableUpdate: AppUpdateInfo? = null,
    isCheckingUpdate: Boolean = false,
    onCheckForUpdates: () -> Unit = {},
    onOpenProjectPage: () -> Unit,
    onRequestReloadDefaults: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
) {
    var activeDialog by remember { mutableStateOf<SettingDialogState?>(null) }
    val logEntries by SessionLogStore.entries.collectAsState()

    val supportedSslProtocols = remember {
        listOf("DEFAULT") + SSLContext.getDefault().supportedSSLParameters.protocols.toList()
    }
    val supportedCipherSuites = remember {
        SSLContext.getDefault().supportedSSLParameters.cipherSuites.toList()
    }
    val authProtocolOptions = remember {
        listOf(
            AUTH_PROTOCOl_PAP,
            AUTH_PROTOCOL_MSCHAPv2,
            AUTH_PROTOCOL_EAP_MSCHAPv2,
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 104.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // 1. SSL Layer
        item(key = "section_ssl") {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = "SSL Layer",
                    icon = Icons.Rounded.Security,
                    subtitle = "TLS transport, certificates, cipher suites, and SNI",
                )
                Spacer(Modifier.height(2.dp))
                SegmentedActionItem(
                    index = 0,
                    count = 10,
                    title = "Port Number",
                    summary = state.sslPort.toString(),
                    onClick = { activeDialog = SettingDialogState.SslPort },
                )
                SegmentedActionItem(
                    index = 1,
                    count = 10,
                    title = "Timeout Period (second)",
                    summary = "${state.sslTimeout}s",
                    onClick = { activeDialog = SettingDialogState.SslTimeout },
                )
                SegmentedActionItem(
                    index = 2,
                    count = 10,
                    title = "SSL Version",
                    summary = state.sslVersion,
                    onClick = { activeDialog = SettingDialogState.SslVersion },
                )
                SegmentedCheckboxItem(
                    index = 3,
                    count = 10,
                    title = "Verify Hostname",
                    summary = "Validate server certificate hostname",
                    checked = state.sslDoVerify,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.SSL_DO_VERIFY, it) },
                )
                SegmentedSwitchItem(
                    index = 4,
                    count = 10,
                    title = "Specify Trusted Certificates",
                    checked = state.sslDoSpecifyCert,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.SSL_DO_SPECIFY_CERT, it) },
                )
                SegmentedActionItem(
                    index = 5,
                    count = 10,
                    title = "Select Trusted Certificates",
                    summary = state.sslCertDir?.path ?: "No directory selected",
                    leadingIcon = Icons.Rounded.FolderOpen,
                    enabled = state.sslDoSpecifyCert,
                    onClick = onPickCertDir,
                )
                SegmentedSwitchItem(
                    index = 6,
                    count = 10,
                    title = "Enable Only Selected Cipher Suites",
                    checked = state.sslDoSelectSuites,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.SSL_DO_SELECT_SUITES, it) },
                )
                SegmentedActionItem(
                    index = 7,
                    count = 10,
                    title = "Select Cipher Suites",
                    summary = when (val size = state.sslSuites.size) {
                        0 -> "No suite selected"
                        1 -> "1 suite selected"
                        else -> "$size suites selected"
                    },
                    enabled = state.sslDoSelectSuites,
                    onClick = { activeDialog = SettingDialogState.SslSuites },
                )
                SegmentedSwitchItem(
                    index = 8,
                    count = 10,
                    title = "Use Custom SNI",
                    checked = state.sslDoUseCustomSni,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.SSL_DO_USE_CUSTOM_SNI, it) },
                )
                SegmentedActionItem(
                    index = 9,
                    count = 10,
                    title = "Custom SNI Hostname",
                    summary = state.sslCustomSni.ifEmpty { "Not entered" },
                    enabled = state.sslDoUseCustomSni,
                    onClick = { activeDialog = SettingDialogState.SslCustomSni },
                )
            }
        }

        // 2. HTTP Proxy
        item(key = "section_proxy") {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = "HTTP Proxy",
                    icon = Icons.Rounded.Http,
                    subtitle = "Tunnel SSTP over an upstream HTTP CONNECT proxy",
                )
                Spacer(Modifier.height(2.dp))
                SegmentedSwitchItem(
                    index = 0,
                    count = 5,
                    title = "Use HTTP Proxy",
                    checked = state.proxyEnabled,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.PROXY_DO_USE_PROXY, it) },
                )
                SegmentedActionItem(
                    index = 1,
                    count = 5,
                    title = "Proxy Server Hostname",
                    summary = state.proxyHostname.ifEmpty { "Not entered" },
                    enabled = state.proxyEnabled,
                    onClick = { activeDialog = SettingDialogState.ProxyHostname },
                )
                SegmentedActionItem(
                    index = 2,
                    count = 5,
                    title = "Proxy Server Port Number",
                    summary = state.proxyPort.toString(),
                    enabled = state.proxyEnabled,
                    onClick = { activeDialog = SettingDialogState.ProxyPort },
                )
                SegmentedActionItem(
                    index = 3,
                    count = 5,
                    title = "Proxy Username (optional)",
                    summary = state.proxyUsername.ifEmpty { "Not entered" },
                    enabled = state.proxyEnabled,
                    onClick = { activeDialog = SettingDialogState.ProxyUsername },
                )
                SegmentedActionItem(
                    index = 4,
                    count = 5,
                    title = "Proxy Password (optional)",
                    summary = if (state.proxyPassword.isEmpty()) "Not entered" else "••••••••••••",
                    leadingIcon = Icons.Rounded.Lock,
                    enabled = state.proxyEnabled,
                    onClick = { activeDialog = SettingDialogState.ProxyPassword },
                )
            }
        }

        // 3. PPP Layer
        item(key = "section_ppp_layer") {
            val ipv4Mss = TcpMssClamper.ipv4MssForMtu(state.pppMtu)
            val ipv6Mss = TcpMssClamper.ipv6MssForMtu(state.pppMtu)
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = "PPP Layer",
                    icon = Icons.Rounded.Tune,
                    subtitle = "MRU, MTU size, and TCP MSS clamping",
                )
                Spacer(Modifier.height(2.dp))
                SegmentedActionItem(
                    index = 0,
                    count = 3,
                    title = "MRU",
                    summary = "${state.pppMru} bytes",
                    onClick = { activeDialog = SettingDialogState.PppMru },
                )
                SegmentedActionItem(
                    index = 1,
                    count = 3,
                    title = "MTU Size",
                    summary = "${state.pppMtu} bytes",
                    onClick = { activeDialog = SettingDialogState.PppMtu },
                )
                SegmentedSwitchItem(
                    index = 2,
                    count = 3,
                    title = "Adjustment of TCP MSS",
                    summary = if (state.pppAdjustTcpMss) {
                        "Clamping TCP SYN/SYN-ACK to $ipv4Mss B (IPv4) / $ipv6Mss B (IPv6)"
                    } else {
                        "Clamp TCP MSS automatically to fit MTU (${state.pppMtu} B)"
                    },
                    checked = state.pppAdjustTcpMss,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.PPP_ADJUST_TCP_MSS, it) },
                )
            }
        }

        // 4. PPP Authentication Protocol
        item(key = "section_ppp_auth") {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = "PPP Authentication Protocol",
                    icon = Icons.Rounded.VerifiedUser,
                    subtitle = "Allowed authentication schemes and handshake timeout",
                )
                Spacer(Modifier.height(2.dp))
                SegmentedActionItem(
                    index = 0,
                    count = 2,
                    title = "Select Authentication Protocols",
                    summary = if (state.pppAuthProtocols.isEmpty()) {
                        "No protocol selected"
                    } else {
                        state.pppAuthProtocols.sorted().joinToString(", ")
                    },
                    onClick = { activeDialog = SettingDialogState.PppAuthProtocols },
                )
                SegmentedActionItem(
                    index = 1,
                    count = 2,
                    title = "Timeout Period (second)",
                    summary = "${state.pppAuthTimeout}s",
                    onClick = { activeDialog = SettingDialogState.PppAuthTimeout },
                )
            }
        }

        // 5. PPP Network Protocol
        item(key = "section_ppp_network") {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = "PPP Network Protocol",
                    icon = Icons.Rounded.Language,
                    subtitle = "IPv4 / IPv6 negotiation and static address assignment",
                )
                Spacer(Modifier.height(2.dp))
                SegmentedCheckboxItem(
                    index = 0,
                    count = 4,
                    title = "Enable IPv4",
                    checked = state.pppIpv4Enabled,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.PPP_IPv4_ENABLED, it) },
                )
                SegmentedSwitchItem(
                    index = 1,
                    count = 4,
                    title = "Request Static IPv4 Address",
                    checked = state.pppRequestStaticIpv4,
                    enabled = state.pppIpv4Enabled,
                    onCheckedChange = {
                        onUpdateBoolean(OscPrefKey.PPP_DO_REQUEST_STATIC_IPv4_ADDRESS, it)
                    },
                )
                SegmentedActionItem(
                    index = 2,
                    count = 4,
                    title = "Static IPv4 Address",
                    summary = state.pppStaticIpv4Address.ifEmpty { "Not entered" },
                    enabled = state.pppIpv4Enabled && state.pppRequestStaticIpv4,
                    onClick = { activeDialog = SettingDialogState.PppStaticIpv4 },
                )
                SegmentedCheckboxItem(
                    index = 3,
                    count = 4,
                    title = "Enable IPv6",
                    checked = state.pppIpv6Enabled,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.PPP_IPv6_ENABLED, it) },
                )
            }
        }

        // 6. DNS Server
        item(key = "section_dns") {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = "DNS Server",
                    icon = Icons.Rounded.Dns,
                    subtitle = "Server-provided or custom DNS resolvers",
                )
                Spacer(Modifier.height(2.dp))
                SegmentedSwitchItem(
                    index = 0,
                    count = 3,
                    title = "Request DNS Server Address",
                    checked = state.dnsRequestAddress,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.DNS_DO_REQUEST_ADDRESS, it) },
                )
                SegmentedSwitchItem(
                    index = 1,
                    count = 3,
                    title = "Use Custom DNS Server",
                    checked = state.dnsUseCustomServer,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.DNS_DO_USE_CUSTOM_SERVER, it) },
                )
                SegmentedActionItem(
                    index = 2,
                    count = 3,
                    title = "Custom DNS Server Address",
                    summary = state.dnsCustomAddress.ifEmpty { "Not entered" },
                    enabled = state.dnsUseCustomServer,
                    onClick = { activeDialog = SettingDialogState.DnsCustomAddress },
                )
            }
        }

        // 7. Routing
        item(key = "section_routing") {
            val appRuleVerb = if (state.isAllowedAppList) "Allowed" else "Disallowed"
            val appRuleSummary = when (val size = state.routeSelectedApps.size) {
                0 -> "No app $appRuleVerb"
                1 -> "1 app $appRuleVerb"
                else -> "$size apps $appRuleVerb"
            }
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = "Routing",
                    icon = Icons.AutoMirrored.Rounded.AltRoute,
                    subtitle = "Default route, private subnets, CIDR rules, and per-app VPN",
                )
                Spacer(Modifier.height(2.dp))
                SegmentedCheckboxItem(
                    index = 0,
                    count = 6,
                    title = "Add Default Route",
                    checked = state.routeAddDefault,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.ROUTE_DO_ADD_DEFAULT_ROUTE, it) },
                )
                SegmentedCheckboxItem(
                    index = 1,
                    count = 6,
                    title = "Route Private/Unique-Local Addresses",
                    checked = state.routePrivateAddresses,
                    onCheckedChange = {
                        onUpdateBoolean(OscPrefKey.ROUTE_DO_ROUTE_PRIVATE_ADDRESSES, it)
                    },
                )
                SegmentedSwitchItem(
                    index = 2,
                    count = 6,
                    title = "Add Custom Routes",
                    checked = state.routeAddCustomRoutes,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.ROUTE_DO_ADD_CUSTOM_ROUTES, it) },
                )
                SegmentedActionItem(
                    index = 3,
                    count = 6,
                    title = "Edit Custom Routes",
                    summary = if (state.routeCustomRoutes.isBlank()) {
                        "Not entered"
                    } else {
                        val lineCount = state.routeCustomRoutes.lines().count { it.isNotBlank() }
                        "$lineCount custom route rule(s)"
                    },
                    leadingIcon = Icons.Rounded.Hub,
                    enabled = state.routeAddCustomRoutes,
                    onClick = { activeDialog = SettingDialogState.RouteCustomRoutes },
                )
                SegmentedSwitchItem(
                    index = 4,
                    count = 6,
                    title = "Enable App-Based Rule",
                    checked = state.routeEnableAppBasedRule,
                    onCheckedChange = {
                        onUpdateBoolean(OscPrefKey.ROUTE_DO_ENABLE_APP_BASED_RULE, it)
                    },
                )
                SegmentedActionItem(
                    index = 5,
                    count = 6,
                    title = "Select Allowed/Disallowed Apps",
                    summary = appRuleSummary,
                    leadingIcon = Icons.Rounded.Apps,
                    enabled = state.routeEnableAppBasedRule,
                    onClick = onOpenAppsSelector,
                )
            }
        }

        // 8. Reconnection
        item(key = "section_reconnection") {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = "Reconnection",
                    icon = Icons.Rounded.Sync,
                    subtitle = "Automatic retry behavior after unexpected disconnects",
                )
                Spacer(Modifier.height(2.dp))
                SegmentedSwitchItem(
                    index = 0,
                    count = 3,
                    title = "Enable Reconnection",
                    checked = state.reconnectionEnabled,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.RECONNECTION_ENABLED, it) },
                )
                SegmentedActionItem(
                    index = 1,
                    count = 3,
                    title = "Retry Count",
                    summary = "${state.reconnectionCount} attempt(s)",
                    enabled = state.reconnectionEnabled,
                    onClick = { activeDialog = SettingDialogState.ReconnectionCount },
                )
                SegmentedActionItem(
                    index = 2,
                    count = 3,
                    title = "Retry Interval (second)",
                    summary = "${state.reconnectionInterval}s",
                    enabled = state.reconnectionEnabled,
                    onClick = { activeDialog = SettingDialogState.ReconnectionInterval },
                )
            }
        }

        // 9. Log
        item(key = "section_log") {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = "Log",
                    icon = Icons.Rounded.Description,
                    subtitle = "View live connection logs in-app and optionally save to storage",
                )
                Spacer(Modifier.height(2.dp))
                SegmentedSwitchItem(
                    index = 0,
                    count = 3,
                    title = "Save Log",
                    summary = "Record diagnostic events for the in-app Log Viewer",
                    checked = state.logSaveEnabled,
                    onCheckedChange = { onUpdateBoolean(OscPrefKey.LOG_DO_SAVE_LOG, it) },
                )
                SegmentedActionItem(
                    index = 1,
                    count = 3,
                    title = "Open Log Viewer",
                    summary = when (val count = logEntries.size) {
                        0 -> "No entries recorded yet"
                        1 -> "1 entry recorded"
                        else -> "$count entries recorded"
                    },
                    leadingIcon = Icons.Rounded.Description,
                    enabled = state.logSaveEnabled,
                    onClick = onOpenLogViewer,
                )
                SegmentedActionItem(
                    index = 2,
                    count = 3,
                    title = "Select Log Directory (optional)",
                    summary = state.logDir?.path ?: "In-app only — tap to also save .txt files",
                    leadingIcon = Icons.Rounded.FolderOpen,
                    enabled = state.logSaveEnabled,
                    onClick = onPickLogDir,
                )
            }
        }

        // 10. About & Reset
        item(key = "section_about") {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = "Updates & Project",
                    icon = Icons.Rounded.Info,
                )
                Spacer(Modifier.height(2.dp))
                SegmentedActionItem(
                    index = 0,
                    count = 3,
                    title = "Check for Updates",
                    summary = when {
                        isCheckingUpdate -> "Checking GitHub releases…"
                        availableUpdate != null -> "Update available: v${availableUpdate.versionName} (current v${BuildConfig.VERSION_NAME})"
                        else -> "Current version: v${BuildConfig.VERSION_NAME}"
                    },
                    leadingIcon = Icons.Rounded.SystemUpdate,
                    enabled = !isCheckingUpdate,
                    onClick = onCheckForUpdates,
                )
                SegmentedActionItem(
                    index = 1,
                    count = 3,
                    title = "SSTPWhale GitHub Repository",
                    summary = "github.com/PatheticNeatness/SSTPWhale",
                    leadingIcon = Icons.Rounded.Code,
                    onClick = onOpenProjectPage,
                )
                SegmentedActionItem(
                    index = 2,
                    count = 3,
                    title = "Reload Default Settings",
                    summary = "Reset active configuration values back to factory defaults",
                    leadingIcon = Icons.Rounded.RestartAlt,
                    onClick = onRequestReloadDefaults,
                )
            }
        }
    }

    // Active setting dialog
    when (activeDialog) {
        SettingDialogState.SslPort -> {
            IntSettingDialog(
                title = "Port Number",
                initialValue = state.sslPort,
                range = 0..65535,
                supportingHint = "Valid range: 0 – 65535 (default 443)",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.SSL_PORT, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.SslTimeout -> {
            IntSettingDialog(
                title = "SSL Timeout Period (second)",
                initialValue = state.sslTimeout,
                range = 1..300,
                supportingHint = "Valid range: 1 – 300 seconds (default 10s)",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.SSL_TIMEOUT, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.SslVersion -> {
            SingleSelectDialog(
                title = "SSL Version",
                options = supportedSslProtocols,
                selectedValue = state.sslVersion,
                onDismiss = { activeDialog = null },
                onSelect = {
                    onUpdateString(OscPrefKey.SSL_VERSION, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.SslSuites -> {
            MultiSelectDialog(
                title = "Select Cipher Suites",
                options = supportedCipherSuites,
                initialSelected = state.sslSuites,
                searchable = true,
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateStringSet(OscPrefKey.SSL_SUITES, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.SslCustomSni -> {
            TextSettingDialog(
                title = "Custom SNI Hostname",
                initialValue = state.sslCustomSni,
                hint = "sni.example.com",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateString(OscPrefKey.SSL_CUSTOM_SNI, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.ProxyHostname -> {
            TextSettingDialog(
                title = "Proxy Server Hostname",
                initialValue = state.proxyHostname,
                hint = "proxy.example.com",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateString(OscPrefKey.PROXY_HOSTNAME, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.ProxyPort -> {
            IntSettingDialog(
                title = "Proxy Server Port Number",
                initialValue = state.proxyPort,
                range = 0..65535,
                supportingHint = "Valid range: 0 – 65535 (default 8080)",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.PROXY_PORT, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.ProxyUsername -> {
            TextSettingDialog(
                title = "Proxy Username (optional)",
                initialValue = state.proxyUsername,
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateString(OscPrefKey.PROXY_USERNAME, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.ProxyPassword -> {
            TextSettingDialog(
                title = "Proxy Password (optional)",
                initialValue = state.proxyPassword,
                isPassword = true,
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateString(OscPrefKey.PROXY_PASSWORD, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.PppMru -> {
            IntSettingDialog(
                title = "MRU",
                initialValue = state.pppMru,
                range = MIN_MRU..MAX_MRU,
                supportingHint = "Valid range: $MIN_MRU – $MAX_MRU",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.PPP_MRU, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.PppMtu -> {
            IntSettingDialog(
                title = "MTU Size",
                initialValue = state.pppMtu,
                range = MIN_MTU..MAX_MTU,
                presets = listOf(1280, 1360, 1400, 1440, 1500),
                supportingHint = "Valid range: $MIN_MTU – $MAX_MTU (IPv4 MSS = MTU − 40)",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.PPP_MTU, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.PppAuthProtocols -> {
            MultiSelectDialog(
                title = "Select Authentication Protocols",
                options = authProtocolOptions,
                initialSelected = state.pppAuthProtocols,
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateStringSet(OscPrefKey.PPP_AUTH_PROTOCOLS, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.PppAuthTimeout -> {
            IntSettingDialog(
                title = "Timeout Period (second)",
                initialValue = state.pppAuthTimeout,
                range = 1..Int.MAX_VALUE,
                supportingHint = "Must be at least 1 second",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.PPP_AUTH_TIMEOUT, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.PppStaticIpv4 -> {
            TextSettingDialog(
                title = "Static IPv4 Address",
                initialValue = state.pppStaticIpv4Address,
                hint = "192.168.0.1",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateString(OscPrefKey.PPP_STATIC_IPv4_ADDRESS, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.DnsCustomAddress -> {
            TextSettingDialog(
                title = "Custom DNS Server Address",
                initialValue = state.dnsCustomAddress,
                hint = "1.1.1.1",
                notice = "NOTICE: packets associated with this address are routed to the VPN tunnel.",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateString(OscPrefKey.DNS_CUSTOM_ADDRESS, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.RouteCustomRoutes -> {
            TextSettingDialog(
                title = "Edit Custom Routes",
                initialValue = state.routeCustomRoutes.trim(),
                hint = "192.168.1.0/24\n2001:db8::/32",
                multiline = true,
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateString(OscPrefKey.ROUTE_CUSTOM_ROUTES, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.ReconnectionCount -> {
            IntSettingDialog(
                title = "Retry Count",
                initialValue = state.reconnectionCount,
                range = 1..Int.MAX_VALUE,
                supportingHint = "Must be a positive integer",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.RECONNECTION_COUNT, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.ReconnectionInterval -> {
            IntSettingDialog(
                title = "Retry Interval (second)",
                initialValue = state.reconnectionInterval,
                range = 0..Int.MAX_VALUE,
                supportingHint = "Delay in seconds before retrying",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.RECONNECTION_INTERVAL, it)
                    activeDialog = null
                },
            )
        }
        null -> Unit
    }
}
