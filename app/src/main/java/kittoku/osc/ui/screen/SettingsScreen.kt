package kittoku.osc.ui.screen

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kittoku.osc.BuildConfig
import kittoku.osc.MAX_MRU
import kittoku.osc.MAX_MTU
import kittoku.osc.MIN_MRU
import kittoku.osc.MIN_MTU
import kittoku.osc.R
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
import kittoku.osc.ui.components.SegmentedCategoryItem
import kittoku.osc.ui.components.SegmentedCheckboxItem
import kittoku.osc.ui.components.SegmentedSwitchItem
import kittoku.osc.ui.components.SingleSelectDialog
import kittoku.osc.ui.components.TextSettingDialog
import kittoku.osc.ui.locale.AppLanguage
import kittoku.osc.ui.state.OscUiState
import kittoku.osc.update.AppUpdateInfo
import javax.net.ssl.SSLContext

internal enum class SettingsCategory(
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val icon: ImageVector,
) {
    TLS_SECURITY(
        titleRes = R.string.settings_cat_tls_title,
        subtitleRes = R.string.settings_cat_tls_subtitle,
        icon = Icons.Rounded.Security,
    ),
    HTTP_PROXY(
        titleRes = R.string.settings_cat_proxy_title,
        subtitleRes = R.string.settings_cat_proxy_subtitle,
        icon = Icons.Rounded.Http,
    ),
    PPP_PROTOCOL(
        titleRes = R.string.settings_cat_ppp_title,
        subtitleRes = R.string.settings_cat_ppp_subtitle,
        icon = Icons.Rounded.Tune,
    ),
    DNS_ROUTING(
        titleRes = R.string.settings_cat_routing_title,
        subtitleRes = R.string.settings_cat_routing_subtitle,
        icon = Icons.AutoMirrored.Rounded.AltRoute,
    ),
    RECONNECTION_LOGS(
        titleRes = R.string.settings_cat_reliability_title,
        subtitleRes = R.string.settings_cat_reliability_subtitle,
        icon = Icons.Rounded.Sync,
    ),
}

private sealed interface SettingDialogState {
    data object AppLanguagePicker : SettingDialogState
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
    activeCategory: SettingsCategory?,
    onSelectCategory: (SettingsCategory?) -> Unit,
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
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
        runCatching {
            listOf("DEFAULT") + SSLContext.getDefault().supportedSSLParameters.protocols.toList()
        }.getOrDefault(listOf("DEFAULT", "TLSv1.3", "TLSv1.2"))
    }
    val supportedCipherSuites = remember {
        runCatching {
            SSLContext.getDefault().supportedSSLParameters.cipherSuites.toList()
        }.getOrDefault(emptyList())
    }
    val authProtocolOptions = remember {
        listOf(
            AUTH_PROTOCOl_PAP,
            AUTH_PROTOCOL_MSCHAPv2,
            AUTH_PROTOCOL_EAP_MSCHAPv2,
        )
    }

    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    AnimatedContent(
        targetState = activeCategory,
        transitionSpec = {
            if (targetState != null && initialState == null) {
                (slideInHorizontally(spatialSpec) { it / 3 } + fadeIn(effectsSpec)) togetherWith
                    (slideOutHorizontally(spatialSpec) { -it / 5 } + fadeOut(effectsSpec))
            } else if (targetState == null && initialState != null) {
                (slideInHorizontally(spatialSpec) { -it / 5 } + fadeIn(effectsSpec)) togetherWith
                    (slideOutHorizontally(spatialSpec) { it / 3 } + fadeOut(effectsSpec))
            } else {
                fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec)
            }
        },
        label = "settingsSubmenuTransition",
    ) { category ->
        if (category == null) {
            SettingsHubContent(
                state = state,
                currentLanguage = currentLanguage,
                logEntryCount = logEntries.size,
                availableUpdate = availableUpdate,
                isCheckingUpdate = isCheckingUpdate,
                onSelectCategory = onSelectCategory,
                onOpenLanguagePicker = { activeDialog = SettingDialogState.AppLanguagePicker },
                onCheckForUpdates = onCheckForUpdates,
                onOpenProjectPage = onOpenProjectPage,
                onRequestReloadDefaults = onRequestReloadDefaults,
                contentPadding = contentPadding,
                listState = listState,
            )
        } else {
            val submenuListState = rememberLazyListState()
            SettingsSubmenuContent(
                category = category,
                state = state,
                logEntryCount = logEntries.size,
                onUpdateBoolean = onUpdateBoolean,
                onPickCertDir = onPickCertDir,
                onPickLogDir = onPickLogDir,
                onOpenLogViewer = onOpenLogViewer,
                onOpenAppsSelector = onOpenAppsSelector,
                onOpenDialog = { activeDialog = it },
                contentPadding = contentPadding,
                listState = submenuListState,
            )
        }
    }

    // Active setting dialog
    when (activeDialog) {
        SettingDialogState.AppLanguagePicker -> {
            val languageLabels = AppLanguage.entries.map { stringResource(it.labelRes) }
            val currentLabel = stringResource(currentLanguage.labelRes)
            SingleSelectDialog(
                title = stringResource(R.string.dialog_language_title),
                options = languageLabels,
                selectedValue = currentLabel,
                onDismiss = { activeDialog = null },
                onSelect = { chosenLabel ->
                    val index = languageLabels.indexOf(chosenLabel)
                    activeDialog = null
                    if (index >= 0) {
                        onSelectLanguage(AppLanguage.entries[index])
                    }
                },
            )
        }
        SettingDialogState.SslPort -> {
            IntSettingDialog(
                title = stringResource(R.string.setting_ssl_port),
                initialValue = state.sslPort,
                range = 1..65535,
                supportingHint = stringResource(R.string.hint_port_range, 443),
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.SSL_PORT, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.SslTimeout -> {
            IntSettingDialog(
                title = stringResource(R.string.dialog_ssl_timeout_title),
                initialValue = state.sslTimeout,
                range = 1..300,
                supportingHint = stringResource(R.string.hint_ssl_timeout_range),
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.SSL_TIMEOUT, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.SslVersion -> {
            SingleSelectDialog(
                title = stringResource(R.string.setting_ssl_version),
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
                title = stringResource(R.string.setting_ssl_select_suites),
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
                title = stringResource(R.string.setting_ssl_custom_sni),
                initialValue = state.sslCustomSni,
                hint = "sni.example.com",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateString(OscPrefKey.SSL_CUSTOM_SNI, it.trim())
                    activeDialog = null
                },
            )
        }
        SettingDialogState.ProxyHostname -> {
            TextSettingDialog(
                title = stringResource(R.string.setting_proxy_host),
                initialValue = state.proxyHostname,
                hint = "proxy.example.com",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateString(OscPrefKey.PROXY_HOSTNAME, it.trim())
                    activeDialog = null
                },
            )
        }
        SettingDialogState.ProxyPort -> {
            IntSettingDialog(
                title = stringResource(R.string.setting_proxy_port),
                initialValue = state.proxyPort,
                range = 1..65535,
                supportingHint = stringResource(R.string.hint_port_range, 8080),
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.PROXY_PORT, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.ProxyUsername -> {
            TextSettingDialog(
                title = stringResource(R.string.setting_proxy_user),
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
                title = stringResource(R.string.setting_proxy_pass),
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
                title = stringResource(R.string.setting_ppp_mru),
                initialValue = state.pppMru,
                range = MIN_MRU..MAX_MRU,
                supportingHint = stringResource(R.string.hint_mru_range, MIN_MRU, MAX_MRU),
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.PPP_MRU, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.PppMtu -> {
            IntSettingDialog(
                title = stringResource(R.string.setting_ppp_mtu),
                initialValue = state.pppMtu,
                range = MIN_MTU..MAX_MTU,
                presets = listOf(1280, 1360, 1400, 1440, 1500),
                supportingHint = stringResource(R.string.hint_mtu_range, MIN_MTU, MAX_MTU),
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.PPP_MTU, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.PppAuthProtocols -> {
            MultiSelectDialog(
                title = stringResource(R.string.setting_ppp_auth_protocols),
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
                title = stringResource(R.string.setting_ppp_auth_timeout),
                initialValue = state.pppAuthTimeout,
                range = 1..300,
                supportingHint = stringResource(R.string.hint_auth_timeout_range),
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.PPP_AUTH_TIMEOUT, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.PppStaticIpv4 -> {
            TextSettingDialog(
                title = stringResource(R.string.setting_ppp_static_ipv4),
                initialValue = state.pppStaticIpv4Address,
                hint = "192.168.0.1",
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateString(OscPrefKey.PPP_STATIC_IPv4_ADDRESS, it.trim())
                    activeDialog = null
                },
            )
        }
        SettingDialogState.DnsCustomAddress -> {
            TextSettingDialog(
                title = stringResource(R.string.setting_dns_custom),
                initialValue = state.dnsCustomAddress,
                hint = "1.1.1.1",
                notice = stringResource(R.string.hint_dns_notice),
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateString(OscPrefKey.DNS_CUSTOM_ADDRESS, it.trim())
                    activeDialog = null
                },
            )
        }
        SettingDialogState.RouteCustomRoutes -> {
            TextSettingDialog(
                title = stringResource(R.string.setting_route_custom),
                initialValue = state.routeCustomRoutes,
                hint = "192.168.1.0/24\n2001:db8::/32",
                notice = stringResource(R.string.hint_routes_notice),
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
                title = stringResource(R.string.setting_reconnect_count),
                initialValue = state.reconnectionCount,
                range = 1..100,
                supportingHint = stringResource(R.string.hint_reconnect_count_range),
                onDismiss = { activeDialog = null },
                onConfirm = {
                    onUpdateInt(OscPrefKey.RECONNECTION_COUNT, it)
                    activeDialog = null
                },
            )
        }
        SettingDialogState.ReconnectionInterval -> {
            IntSettingDialog(
                title = stringResource(R.string.setting_reconnect_interval),
                initialValue = state.reconnectionInterval,
                range = 1..3600,
                supportingHint = stringResource(R.string.hint_reconnect_interval_range),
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsHubContent(
    state: OscUiState,
    currentLanguage: AppLanguage,
    logEntryCount: Int,
    availableUpdate: AppUpdateInfo?,
    isCheckingUpdate: Boolean,
    onSelectCategory: (SettingsCategory) -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenProjectPage: () -> Unit,
    onRequestReloadDefaults: () -> Unit,
    contentPadding: PaddingValues,
    listState: LazyListState,
) {
    val context = LocalContext.current

    val tlsSummary = remember(
        context,
        state.sslPort,
        state.sslTimeout,
        state.sslVersion,
        state.sslDoVerify,
        state.sslDoSpecifyCert,
        state.sslDoSelectSuites,
        state.sslSuites,
        state.sslDoUseCustomSni,
    ) {
        buildList {
            add(context.getString(R.string.summary_port, state.sslPort))
            add(context.getString(R.string.summary_timeout_short, state.sslTimeout))
            add(state.sslVersion)
            if (!state.sslDoVerify) add(context.getString(R.string.summary_verify_off))
            if (state.sslDoSpecifyCert) add(context.getString(R.string.summary_custom_ca))
            if (state.sslDoSelectSuites) {
                add(context.getString(R.string.summary_ciphers_count, state.sslSuites.size))
            }
            if (state.sslDoUseCustomSni) add(context.getString(R.string.summary_custom_sni))
        }.joinToString(" • ")
    }

    val proxySummary = remember(
        context,
        state.proxyEnabled,
        state.proxyHostname,
        state.proxyPort,
        state.proxyUsername,
        state.proxyPassword,
    ) {
        if (!state.proxyEnabled) {
            context.getString(R.string.summary_disabled)
        } else {
            val host = state.proxyHostname.ifBlank { context.getString(R.string.summary_no_host) }
            val endpoint = "$host:${state.proxyPort}"
            if (state.proxyUsername.isNotEmpty() || state.proxyPassword.isNotEmpty()) {
                context.getString(R.string.summary_authenticated, endpoint)
            } else {
                endpoint
            }
        }
    }

    val pppSummary = remember(
        context,
        state.pppMtu,
        state.pppAdjustTcpMss,
        state.pppIpv4Enabled,
        state.pppIpv6Enabled,
        state.pppRequestStaticIpv4,
        state.pppAuthProtocols,
    ) {
        buildList {
            add("MTU ${state.pppMtu}")
            if (state.pppAdjustTcpMss) add("TCP MSS")
            val ips = buildList {
                if (state.pppIpv4Enabled) add("IPv4")
                if (state.pppIpv6Enabled) add("IPv6")
            }.joinToString("+").ifEmpty { context.getString(R.string.home_pill_no_ip) }
            add(ips)
            if (state.pppIpv4Enabled && state.pppRequestStaticIpv4) {
                add(context.getString(R.string.summary_static_ip))
            }
            if (state.pppAuthProtocols.isNotEmpty()) {
                add(state.pppAuthProtocols.sorted().joinToString("/"))
            }
        }.joinToString(" • ")
    }

    val routingSummary = remember(
        context,
        state.dnsRequestAddress,
        state.dnsUseCustomServer,
        state.dnsCustomAddress,
        state.routeAddDefault,
        state.routePrivateAddresses,
        state.routeAddCustomRoutes,
        state.routeCustomRoutes,
        state.routeEnableAppBasedRule,
        state.isAllowedAppList,
        state.routeSelectedApps,
    ) {
        buildList {
            if (state.dnsUseCustomServer && state.dnsCustomAddress.isNotBlank()) {
                add(context.getString(R.string.summary_dns_custom, state.dnsCustomAddress))
            } else if (state.dnsRequestAddress) {
                add(context.getString(R.string.summary_dns_server))
            } else {
                add(context.getString(R.string.summary_dns_none))
            }
            if (state.routeAddDefault) add(context.getString(R.string.summary_default_route))
            if (state.routePrivateAddresses) add(context.getString(R.string.summary_private_lan))
            if (state.routeAddCustomRoutes) {
                val count = state.routeCustomRoutes.lines().count { it.isNotBlank() }
                add(context.getString(R.string.summary_custom_routes_short, count))
            }
            if (state.routeEnableAppBasedRule) {
                add(
                    context.getString(
                        if (state.isAllowedAppList) {
                            R.string.home_pill_allowed_apps
                        } else {
                            R.string.home_pill_disallowed_apps
                        },
                        state.routeSelectedApps.size,
                    ),
                )
            }
        }.joinToString(" • ")
    }

    val reliabilitySummary = remember(
        context,
        state.reconnectionEnabled,
        state.reconnectionCount,
        state.reconnectionInterval,
        state.logSaveEnabled,
        logEntryCount,
    ) {
        val reconnect = if (state.reconnectionEnabled) {
            context.getString(
                R.string.summary_reconnect_on,
                state.reconnectionCount,
                state.reconnectionInterval,
            )
        } else {
            context.getString(R.string.summary_reconnect_off)
        }
        val logging = if (state.logSaveEnabled) {
            if (logEntryCount > 0) {
                context.getString(R.string.summary_log_on_count, logEntryCount)
            } else {
                context.getString(R.string.summary_log_on)
            }
        } else {
            context.getString(R.string.summary_log_off)
        }
        "$reconnect • $logging"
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
        item(key = "hub_categories") {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = stringResource(R.string.settings_hub_tunnel_title),
                    icon = Icons.Rounded.Settings,
                    subtitle = stringResource(R.string.settings_hub_tunnel_subtitle),
                )
                Spacer(Modifier.height(2.dp))
                SegmentedCategoryItem(
                    index = 0,
                    count = 5,
                    title = stringResource(SettingsCategory.TLS_SECURITY.titleRes),
                    summary = tlsSummary,
                    icon = SettingsCategory.TLS_SECURITY.icon,
                    badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = { onSelectCategory(SettingsCategory.TLS_SECURITY) },
                )
                SegmentedCategoryItem(
                    index = 1,
                    count = 5,
                    title = stringResource(SettingsCategory.HTTP_PROXY.titleRes),
                    summary = proxySummary,
                    icon = SettingsCategory.HTTP_PROXY.icon,
                    badgeContainerColor = if (state.proxyEnabled) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    badgeContentColor = if (state.proxyEnabled) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    onClick = { onSelectCategory(SettingsCategory.HTTP_PROXY) },
                )
                SegmentedCategoryItem(
                    index = 2,
                    count = 5,
                    title = stringResource(SettingsCategory.PPP_PROTOCOL.titleRes),
                    summary = pppSummary,
                    icon = SettingsCategory.PPP_PROTOCOL.icon,
                    badgeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    badgeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = { onSelectCategory(SettingsCategory.PPP_PROTOCOL) },
                )
                SegmentedCategoryItem(
                    index = 3,
                    count = 5,
                    title = stringResource(SettingsCategory.DNS_ROUTING.titleRes),
                    summary = routingSummary,
                    icon = SettingsCategory.DNS_ROUTING.icon,
                    badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = { onSelectCategory(SettingsCategory.DNS_ROUTING) },
                )
                SegmentedCategoryItem(
                    index = 4,
                    count = 5,
                    title = stringResource(SettingsCategory.RECONNECTION_LOGS.titleRes),
                    summary = reliabilitySummary,
                    icon = SettingsCategory.RECONNECTION_LOGS.icon,
                    badgeContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    badgeContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    onClick = { onSelectCategory(SettingsCategory.RECONNECTION_LOGS) },
                )
            }
        }

        item(key = "hub_updates_about") {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ExpressiveSectionHeader(
                    title = stringResource(R.string.settings_hub_app_title),
                    icon = Icons.Rounded.Info,
                )
                Spacer(Modifier.height(2.dp))
                SegmentedActionItem(
                    index = 0,
                    count = 4,
                    title = stringResource(R.string.setting_language_title),
                    summary = stringResource(currentLanguage.labelRes),
                    leadingIcon = Icons.Rounded.Translate,
                    onClick = onOpenLanguagePicker,
                )
                SegmentedActionItem(
                    index = 1,
                    count = 4,
                    title = stringResource(R.string.setting_check_updates),
                    summary = when {
                        isCheckingUpdate -> stringResource(R.string.setting_updates_checking)
                        availableUpdate != null -> stringResource(
                            R.string.setting_updates_available,
                            availableUpdate.versionName,
                            BuildConfig.VERSION_NAME,
                        )
                        else -> stringResource(R.string.setting_updates_current, BuildConfig.VERSION_NAME)
                    },
                    leadingIcon = Icons.Rounded.SystemUpdate,
                    enabled = !isCheckingUpdate,
                    onClick = onCheckForUpdates,
                )
                SegmentedActionItem(
                    index = 2,
                    count = 4,
                    title = stringResource(R.string.setting_github_repo),
                    summary = "github.com/PatheticNeatness/SSTPWhale",
                    leadingIcon = Icons.Rounded.Code,
                    onClick = onOpenProjectPage,
                )
                SegmentedActionItem(
                    index = 3,
                    count = 4,
                    title = stringResource(R.string.setting_reload_defaults),
                    summary = stringResource(R.string.setting_reload_defaults_sub),
                    leadingIcon = Icons.Rounded.RestartAlt,
                    onClick = onRequestReloadDefaults,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsSubmenuContent(
    category: SettingsCategory,
    state: OscUiState,
    logEntryCount: Int,
    onUpdateBoolean: (OscPrefKey, Boolean) -> Unit,
    onPickCertDir: () -> Unit,
    onPickLogDir: () -> Unit,
    onOpenLogViewer: () -> Unit,
    onOpenAppsSelector: () -> Unit,
    onOpenDialog: (SettingDialogState) -> Unit,
    contentPadding: PaddingValues,
    listState: LazyListState,
) {
    val notEntered = stringResource(R.string.value_not_entered)

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        when (category) {
            SettingsCategory.TLS_SECURITY -> {
                item(key = "tls_transport") {
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ExpressiveSectionHeader(
                            title = stringResource(R.string.settings_sec_transport),
                            icon = Icons.Rounded.Security,
                            subtitle = stringResource(R.string.settings_sec_transport_sub),
                        )
                        Spacer(Modifier.height(2.dp))
                        SegmentedActionItem(
                            index = 0,
                            count = 4,
                            title = stringResource(R.string.setting_ssl_port),
                            summary = state.sslPort.toString(),
                            onClick = { onOpenDialog(SettingDialogState.SslPort) },
                        )
                        SegmentedActionItem(
                            index = 1,
                            count = 4,
                            title = stringResource(R.string.setting_ssl_timeout),
                            summary = "${state.sslTimeout}s",
                            onClick = { onOpenDialog(SettingDialogState.SslTimeout) },
                        )
                        SegmentedActionItem(
                            index = 2,
                            count = 4,
                            title = stringResource(R.string.setting_ssl_version),
                            summary = state.sslVersion,
                            onClick = { onOpenDialog(SettingDialogState.SslVersion) },
                        )
                        SegmentedCheckboxItem(
                            index = 3,
                            count = 4,
                            title = stringResource(R.string.setting_ssl_verify),
                            summary = stringResource(R.string.setting_ssl_verify_sub),
                            checked = state.sslDoVerify,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.SSL_DO_VERIFY, it) },
                        )
                    }
                }

                item(key = "tls_certs_ciphers") {
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ExpressiveSectionHeader(
                            title = stringResource(R.string.settings_sec_certs),
                            icon = Icons.Rounded.VerifiedUser,
                            subtitle = stringResource(R.string.settings_sec_certs_sub),
                        )
                        Spacer(Modifier.height(2.dp))
                        SegmentedSwitchItem(
                            index = 0,
                            count = 6,
                            title = stringResource(R.string.setting_ssl_specify_cert),
                            checked = state.sslDoSpecifyCert,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.SSL_DO_SPECIFY_CERT, it) },
                        )
                        SegmentedActionItem(
                            index = 1,
                            count = 6,
                            title = stringResource(R.string.setting_ssl_select_cert),
                            summary = state.sslCertDir?.path ?: stringResource(R.string.setting_no_dir_selected),
                            leadingIcon = Icons.Rounded.FolderOpen,
                            enabled = state.sslDoSpecifyCert,
                            onClick = onPickCertDir,
                        )
                        SegmentedSwitchItem(
                            index = 2,
                            count = 6,
                            title = stringResource(R.string.setting_ssl_select_suites_toggle),
                            checked = state.sslDoSelectSuites,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.SSL_DO_SELECT_SUITES, it) },
                        )
                        SegmentedActionItem(
                            index = 3,
                            count = 6,
                            title = stringResource(R.string.setting_ssl_select_suites),
                            summary = when (val size = state.sslSuites.size) {
                                0 -> stringResource(R.string.setting_suites_none)
                                1 -> stringResource(R.string.setting_suites_one)
                                else -> stringResource(R.string.setting_suites_many, size)
                            },
                            enabled = state.sslDoSelectSuites,
                            onClick = { onOpenDialog(SettingDialogState.SslSuites) },
                        )
                        SegmentedSwitchItem(
                            index = 4,
                            count = 6,
                            title = stringResource(R.string.setting_ssl_custom_sni_toggle),
                            checked = state.sslDoUseCustomSni,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.SSL_DO_USE_CUSTOM_SNI, it) },
                        )
                        SegmentedActionItem(
                            index = 5,
                            count = 6,
                            title = stringResource(R.string.setting_ssl_custom_sni),
                            summary = state.sslCustomSni.ifEmpty { notEntered },
                            enabled = state.sslDoUseCustomSni,
                            onClick = { onOpenDialog(SettingDialogState.SslCustomSni) },
                        )
                    }
                }
            }

            SettingsCategory.HTTP_PROXY -> {
                item(key = "proxy_settings") {
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ExpressiveSectionHeader(
                            title = stringResource(R.string.settings_sec_proxy),
                            icon = Icons.Rounded.Http,
                            subtitle = stringResource(R.string.settings_sec_proxy_sub),
                        )
                        Spacer(Modifier.height(2.dp))
                        SegmentedSwitchItem(
                            index = 0,
                            count = 5,
                            title = stringResource(R.string.setting_proxy_enable),
                            checked = state.proxyEnabled,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.PROXY_DO_USE_PROXY, it) },
                        )
                        SegmentedActionItem(
                            index = 1,
                            count = 5,
                            title = stringResource(R.string.setting_proxy_host),
                            summary = state.proxyHostname.ifEmpty { notEntered },
                            enabled = state.proxyEnabled,
                            onClick = { onOpenDialog(SettingDialogState.ProxyHostname) },
                        )
                        SegmentedActionItem(
                            index = 2,
                            count = 5,
                            title = stringResource(R.string.setting_proxy_port),
                            summary = state.proxyPort.toString(),
                            enabled = state.proxyEnabled,
                            onClick = { onOpenDialog(SettingDialogState.ProxyPort) },
                        )
                        SegmentedActionItem(
                            index = 3,
                            count = 5,
                            title = stringResource(R.string.setting_proxy_user),
                            summary = state.proxyUsername.ifEmpty { notEntered },
                            enabled = state.proxyEnabled,
                            onClick = { onOpenDialog(SettingDialogState.ProxyUsername) },
                        )
                        SegmentedActionItem(
                            index = 4,
                            count = 5,
                            title = stringResource(R.string.setting_proxy_pass),
                            summary = if (state.proxyPassword.isEmpty()) notEntered else "••••••••••••",
                            leadingIcon = Icons.Rounded.Lock,
                            enabled = state.proxyEnabled,
                            onClick = { onOpenDialog(SettingDialogState.ProxyPassword) },
                        )
                    }
                }
            }

            SettingsCategory.PPP_PROTOCOL -> {
                item(key = "ppp_framing") {
                    val ipv4Mss = TcpMssClamper.ipv4MssForMtu(state.pppMtu)
                    val ipv6Mss = TcpMssClamper.ipv6MssForMtu(state.pppMtu)
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ExpressiveSectionHeader(
                            title = stringResource(R.string.settings_sec_ppp_framing),
                            icon = Icons.Rounded.Tune,
                            subtitle = stringResource(R.string.settings_sec_ppp_framing_sub),
                        )
                        Spacer(Modifier.height(2.dp))
                        SegmentedActionItem(
                            index = 0,
                            count = 3,
                            title = stringResource(R.string.setting_ppp_mru),
                            summary = stringResource(R.string.setting_bytes_value, state.pppMru),
                            onClick = { onOpenDialog(SettingDialogState.PppMru) },
                        )
                        SegmentedActionItem(
                            index = 1,
                            count = 3,
                            title = stringResource(R.string.setting_ppp_mtu),
                            summary = stringResource(R.string.setting_bytes_value, state.pppMtu),
                            onClick = { onOpenDialog(SettingDialogState.PppMtu) },
                        )
                        SegmentedSwitchItem(
                            index = 2,
                            count = 3,
                            title = stringResource(R.string.setting_tcp_mss),
                            summary = if (state.pppAdjustTcpMss) {
                                stringResource(R.string.setting_tcp_mss_on, ipv4Mss, ipv6Mss)
                            } else {
                                stringResource(R.string.setting_tcp_mss_off, state.pppMtu)
                            },
                            checked = state.pppAdjustTcpMss,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.PPP_ADJUST_TCP_MSS, it) },
                        )
                    }
                }

                item(key = "ppp_auth") {
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ExpressiveSectionHeader(
                            title = stringResource(R.string.settings_sec_ppp_auth),
                            icon = Icons.Rounded.VerifiedUser,
                            subtitle = stringResource(R.string.settings_sec_ppp_auth_sub),
                        )
                        Spacer(Modifier.height(2.dp))
                        SegmentedActionItem(
                            index = 0,
                            count = 2,
                            title = stringResource(R.string.setting_ppp_auth_protocols),
                            summary = if (state.pppAuthProtocols.isEmpty()) {
                                stringResource(R.string.setting_ppp_auth_none)
                            } else {
                                state.pppAuthProtocols.sorted().joinToString(", ")
                            },
                            onClick = { onOpenDialog(SettingDialogState.PppAuthProtocols) },
                        )
                        SegmentedActionItem(
                            index = 1,
                            count = 2,
                            title = stringResource(R.string.setting_ppp_auth_timeout),
                            summary = "${state.pppAuthTimeout}s",
                            onClick = { onOpenDialog(SettingDialogState.PppAuthTimeout) },
                        )
                    }
                }

                item(key = "ppp_network") {
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ExpressiveSectionHeader(
                            title = stringResource(R.string.settings_sec_ppp_network),
                            icon = Icons.Rounded.Language,
                            subtitle = stringResource(R.string.settings_sec_ppp_network_sub),
                        )
                        Spacer(Modifier.height(2.dp))
                        SegmentedCheckboxItem(
                            index = 0,
                            count = 4,
                            title = stringResource(R.string.setting_ppp_ipv4),
                            checked = state.pppIpv4Enabled,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.PPP_IPv4_ENABLED, it) },
                        )
                        SegmentedSwitchItem(
                            index = 1,
                            count = 4,
                            title = stringResource(R.string.setting_ppp_static_ipv4_toggle),
                            checked = state.pppRequestStaticIpv4,
                            enabled = state.pppIpv4Enabled,
                            onCheckedChange = {
                                onUpdateBoolean(OscPrefKey.PPP_DO_REQUEST_STATIC_IPv4_ADDRESS, it)
                            },
                        )
                        SegmentedActionItem(
                            index = 2,
                            count = 4,
                            title = stringResource(R.string.setting_ppp_static_ipv4),
                            summary = state.pppStaticIpv4Address.ifEmpty { notEntered },
                            enabled = state.pppIpv4Enabled && state.pppRequestStaticIpv4,
                            onClick = { onOpenDialog(SettingDialogState.PppStaticIpv4) },
                        )
                        SegmentedCheckboxItem(
                            index = 3,
                            count = 4,
                            title = stringResource(R.string.setting_ppp_ipv6),
                            checked = state.pppIpv6Enabled,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.PPP_IPv6_ENABLED, it) },
                        )
                    }
                }
            }

            SettingsCategory.DNS_ROUTING -> {
                item(key = "dns_server") {
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ExpressiveSectionHeader(
                            title = stringResource(R.string.settings_sec_dns),
                            icon = Icons.Rounded.Dns,
                            subtitle = stringResource(R.string.settings_sec_dns_sub),
                        )
                        Spacer(Modifier.height(2.dp))
                        SegmentedSwitchItem(
                            index = 0,
                            count = 3,
                            title = stringResource(R.string.setting_dns_request),
                            checked = state.dnsRequestAddress,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.DNS_DO_REQUEST_ADDRESS, it) },
                        )
                        SegmentedSwitchItem(
                            index = 1,
                            count = 3,
                            title = stringResource(R.string.setting_dns_custom_toggle),
                            checked = state.dnsUseCustomServer,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.DNS_DO_USE_CUSTOM_SERVER, it) },
                        )
                        SegmentedActionItem(
                            index = 2,
                            count = 3,
                            title = stringResource(R.string.setting_dns_custom),
                            summary = state.dnsCustomAddress.ifEmpty { notEntered },
                            enabled = state.dnsUseCustomServer,
                            onClick = { onOpenDialog(SettingDialogState.DnsCustomAddress) },
                        )
                    }
                }

                item(key = "ip_routing") {
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ExpressiveSectionHeader(
                            title = stringResource(R.string.settings_sec_routing),
                            icon = Icons.AutoMirrored.Rounded.AltRoute,
                            subtitle = stringResource(R.string.settings_sec_routing_sub),
                        )
                        Spacer(Modifier.height(2.dp))
                        SegmentedCheckboxItem(
                            index = 0,
                            count = 4,
                            title = stringResource(R.string.setting_route_default),
                            checked = state.routeAddDefault,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.ROUTE_DO_ADD_DEFAULT_ROUTE, it) },
                        )
                        SegmentedCheckboxItem(
                            index = 1,
                            count = 4,
                            title = stringResource(R.string.setting_route_private),
                            checked = state.routePrivateAddresses,
                            onCheckedChange = {
                                onUpdateBoolean(OscPrefKey.ROUTE_DO_ROUTE_PRIVATE_ADDRESSES, it)
                            },
                        )
                        SegmentedSwitchItem(
                            index = 2,
                            count = 4,
                            title = stringResource(R.string.setting_route_custom_toggle),
                            checked = state.routeAddCustomRoutes,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.ROUTE_DO_ADD_CUSTOM_ROUTES, it) },
                        )
                        SegmentedActionItem(
                            index = 3,
                            count = 4,
                            title = stringResource(R.string.setting_route_custom),
                            summary = if (state.routeCustomRoutes.isBlank()) {
                                notEntered
                            } else {
                                val lineCount = state.routeCustomRoutes.lines().count { it.isNotBlank() }
                                stringResource(R.string.setting_route_custom_count, lineCount)
                            },
                            leadingIcon = Icons.Rounded.Hub,
                            enabled = state.routeAddCustomRoutes,
                            onClick = { onOpenDialog(SettingDialogState.RouteCustomRoutes) },
                        )
                    }
                }

                item(key = "per_app_vpn") {
                    val size = state.routeSelectedApps.size
                    val appRuleSummary = if (state.isAllowedAppList) {
                        when (size) {
                            0 -> stringResource(R.string.setting_apps_none_allowed)
                            1 -> stringResource(R.string.setting_apps_one_allowed)
                            else -> stringResource(R.string.setting_apps_many_allowed, size)
                        }
                    } else {
                        when (size) {
                            0 -> stringResource(R.string.setting_apps_none_disallowed)
                            1 -> stringResource(R.string.setting_apps_one_disallowed)
                            else -> stringResource(R.string.setting_apps_many_disallowed, size)
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ExpressiveSectionHeader(
                            title = stringResource(R.string.settings_sec_apps),
                            icon = Icons.Rounded.Apps,
                            subtitle = stringResource(R.string.settings_sec_apps_sub),
                        )
                        Spacer(Modifier.height(2.dp))
                        SegmentedSwitchItem(
                            index = 0,
                            count = 2,
                            title = stringResource(R.string.setting_route_apps_toggle),
                            checked = state.routeEnableAppBasedRule,
                            onCheckedChange = {
                                onUpdateBoolean(OscPrefKey.ROUTE_DO_ENABLE_APP_BASED_RULE, it)
                            },
                        )
                        SegmentedActionItem(
                            index = 1,
                            count = 2,
                            title = stringResource(R.string.setting_route_apps_select),
                            summary = appRuleSummary,
                            leadingIcon = Icons.Rounded.Apps,
                            enabled = state.routeEnableAppBasedRule,
                            onClick = onOpenAppsSelector,
                        )
                    }
                }
            }

            SettingsCategory.RECONNECTION_LOGS -> {
                item(key = "reconnection_group") {
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ExpressiveSectionHeader(
                            title = stringResource(R.string.settings_sec_reconnect),
                            icon = Icons.Rounded.Sync,
                            subtitle = stringResource(R.string.settings_sec_reconnect_sub),
                        )
                        Spacer(Modifier.height(2.dp))
                        SegmentedSwitchItem(
                            index = 0,
                            count = 3,
                            title = stringResource(R.string.setting_reconnect_enable),
                            checked = state.reconnectionEnabled,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.RECONNECTION_ENABLED, it) },
                        )
                        SegmentedActionItem(
                            index = 1,
                            count = 3,
                            title = stringResource(R.string.setting_reconnect_count),
                            summary = stringResource(R.string.setting_reconnect_attempts, state.reconnectionCount),
                            enabled = state.reconnectionEnabled,
                            onClick = { onOpenDialog(SettingDialogState.ReconnectionCount) },
                        )
                        SegmentedActionItem(
                            index = 2,
                            count = 3,
                            title = stringResource(R.string.setting_reconnect_interval),
                            summary = "${state.reconnectionInterval}s",
                            enabled = state.reconnectionEnabled,
                            onClick = { onOpenDialog(SettingDialogState.ReconnectionInterval) },
                        )
                    }
                }

                item(key = "diagnostics_log") {
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ExpressiveSectionHeader(
                            title = stringResource(R.string.settings_sec_log),
                            icon = Icons.Rounded.Description,
                            subtitle = stringResource(R.string.settings_sec_log_sub),
                        )
                        Spacer(Modifier.height(2.dp))
                        SegmentedSwitchItem(
                            index = 0,
                            count = 3,
                            title = stringResource(R.string.setting_log_save),
                            summary = stringResource(R.string.setting_log_save_sub),
                            checked = state.logSaveEnabled,
                            onCheckedChange = { onUpdateBoolean(OscPrefKey.LOG_DO_SAVE_LOG, it) },
                        )
                        SegmentedActionItem(
                            index = 1,
                            count = 3,
                            title = stringResource(R.string.setting_log_viewer),
                            summary = when (logEntryCount) {
                                0 -> stringResource(R.string.setting_log_entries_none)
                                1 -> stringResource(R.string.setting_log_entries_one)
                                else -> stringResource(R.string.setting_log_entries_many, logEntryCount)
                            },
                            leadingIcon = Icons.Rounded.Description,
                            enabled = state.logSaveEnabled,
                            onClick = onOpenLogViewer,
                        )
                        SegmentedActionItem(
                            index = 2,
                            count = 3,
                            title = stringResource(R.string.setting_log_dir),
                            summary = state.logDir?.path ?: stringResource(R.string.setting_log_dir_inapp),
                            leadingIcon = Icons.Rounded.FolderOpen,
                            enabled = state.logSaveEnabled,
                            onClick = onPickLogDir,
                        )
                    }
                }
            }
        }
    }
}
