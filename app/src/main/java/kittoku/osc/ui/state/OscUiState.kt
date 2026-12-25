package kittoku.osc.ui.state

import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kittoku.osc.preference.LIST_TYPE_ALLOWED
import kittoku.osc.preference.OscPrefKey
import kittoku.osc.preference.PROFILE_KEY_HEADER
import kittoku.osc.preference.Profile
import kittoku.osc.preference.accessor.getBooleanPrefValue
import kittoku.osc.preference.accessor.getIntPrefValue
import kittoku.osc.preference.accessor.getSetPrefValue
import kittoku.osc.preference.accessor.getStringPrefValue
import kittoku.osc.preference.accessor.getURIPrefValue
import kittoku.osc.preference.accessor.setBooleanPrefValue
import kittoku.osc.preference.accessor.setIntPrefValue
import kittoku.osc.preference.accessor.setSetPrefValue
import kittoku.osc.preference.accessor.setStringPrefValue
import kittoku.osc.preference.accessor.setURIPrefValue
import kittoku.osc.preference.deserializeProfile
import kittoku.osc.preference.importProfile
import kittoku.osc.preference.serializeProfile
import kittoku.osc.preference.summarizeProfile

internal enum class VpnConnectionPhase {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
}

internal data class VpnSessionDetails(
    val sslProtocol: String? = null,
    val sslCipherSuite: String? = null,
    val assignedIps: List<String> = emptyList(),
    val dnsServers: List<String> = emptyList(),
    val routes: List<String> = emptyList(),
    val appRuleLabel: String? = null,
    val appRuleApps: List<String> = emptyList(),
    val rawStatus: String = "",
)

internal data class SavedProfileEntry(
    val key: String,
    val name: String,
    val hostname: String,
    val username: String,
    val port: String,
    val summary: String,
    val profile: Profile?,
)

internal data class OscUiState(
    // Live VPN state
    val rootState: Boolean,
    val homeConnector: Boolean,
    val homeStatus: String,
    val sessionDetails: VpnSessionDetails,
    // Home credentials
    val hostname: String,
    val username: String,
    val password: String,
    // SSL Layer
    val sslPort: Int,
    val sslTimeout: Int,
    val sslVersion: String,
    val sslDoVerify: Boolean,
    val sslDoSpecifyCert: Boolean,
    val sslCertDir: Uri?,
    val sslDoSelectSuites: Boolean,
    val sslSuites: Set<String>,
    val sslDoUseCustomSni: Boolean,
    val sslCustomSni: String,
    // HTTP Proxy
    val proxyEnabled: Boolean,
    val proxyHostname: String,
    val proxyPort: Int,
    val proxyUsername: String,
    val proxyPassword: String,
    // PPP Layer
    val pppMru: Int,
    val pppMtu: Int,
    val pppAdjustTcpMss: Boolean,
    // PPP Auth
    val pppAuthProtocols: Set<String>,
    val pppAuthTimeout: Int,
    // PPP Network
    val pppIpv4Enabled: Boolean,
    val pppRequestStaticIpv4: Boolean,
    val pppStaticIpv4Address: String,
    val pppIpv6Enabled: Boolean,
    // DNS
    val dnsRequestAddress: Boolean,
    val dnsUseCustomServer: Boolean,
    val dnsCustomAddress: String,
    // Routing
    val routeAddDefault: Boolean,
    val routePrivateAddresses: Boolean,
    val routeAddCustomRoutes: Boolean,
    val routeCustomRoutes: String,
    val routeEnableAppBasedRule: Boolean,
    val routeAppListType: String,
    val routeShowBackgroundApps: Boolean,
    val routeSelectedApps: Set<String>,
    // Reconnection
    val reconnectionEnabled: Boolean,
    val reconnectionCount: Int,
    val reconnectionInterval: Int,
    // Log
    val logSaveEnabled: Boolean,
    val logDir: Uri?,
    // Saved profiles
    val savedProfiles: List<SavedProfileEntry>,
) {
    val isVpnActive: Boolean
        get() = rootState || homeConnector

    val connectionPhase: VpnConnectionPhase
        get() = when {
            !isVpnActive -> VpnConnectionPhase.DISCONNECTED
            homeStatus.isBlank() -> VpnConnectionPhase.CONNECTING
            else -> VpnConnectionPhase.CONNECTED
        }

    val isAllowedAppList: Boolean
        get() = routeAppListType == LIST_TYPE_ALLOWED
}

@Stable
internal class OscPreferenceStore(private val prefs: SharedPreferences) {
    var uiState by mutableStateOf(readState())
        private set

    fun refresh() {
        uiState = readState()
    }

    fun setBoolean(key: OscPrefKey, value: Boolean) {
        setBooleanPrefValue(value, key, prefs)
        refresh()
    }

    fun setInt(key: OscPrefKey, value: Int) {
        setIntPrefValue(value, key, prefs)
        refresh()
    }

    fun setString(key: OscPrefKey, value: String) {
        setStringPrefValue(value, key, prefs)
        refresh()
    }

    fun setStringSet(key: OscPrefKey, value: Set<String>) {
        setSetPrefValue(value, key, prefs)
        refresh()
    }

    fun setUri(key: OscPrefKey, value: Uri?) {
        setURIPrefValue(value, key, prefs)
        refresh()
    }

    fun saveProfile(inputName: String): String {
        val effectiveName = inputName.trim().ifEmpty {
            getStringPrefValue(OscPrefKey.HOME_HOSTNAME, prefs)
        }
        prefs.edit {
            putString(PROFILE_KEY_HEADER + effectiveName, serializeProfile(prefs))
        }
        refresh()
        return effectiveName
    }

    fun loadProfile(entry: SavedProfileEntry): Boolean {
        val profile = entry.profile ?: return false
        importProfile(profile, prefs)
        refresh()
        return true
    }

    fun deleteProfile(key: String) {
        prefs.edit {
            remove(key)
        }
        refresh()
    }

    fun importFromJson(rawJson: String): Boolean {
        val profile = deserializeProfile(rawJson) ?: return false
        importProfile(profile, prefs)
        refresh()
        return true
    }

    fun exportToJson(): String = serializeProfile(prefs)

    fun reloadDefaults() {
        importProfile(null, prefs)
        refresh()
    }

    private fun readState(): OscUiState {
        val status = getStringPrefValue(OscPrefKey.HOME_STATUS, prefs)
        val profiles = prefs.all
            .filter { it.key.startsWith(PROFILE_KEY_HEADER) }
            .map { (key, value) ->
                val raw = value as? String
                val parsed = raw?.let { deserializeProfile(it) }
                SavedProfileEntry(
                    key = key,
                    name = key.substringAfter(PROFILE_KEY_HEADER),
                    hostname = parsed?.stringSetting?.get(OscPrefKey.HOME_HOSTNAME.name).orEmpty(),
                    username = parsed?.stringSetting?.get(OscPrefKey.HOME_USERNAME.name).orEmpty(),
                    port = parsed?.intSetting?.get(OscPrefKey.SSL_PORT.name)?.toString() ?: "443",
                    summary = parsed?.let { summarizeProfile(it) } ?: "Invalid profile data",
                    profile = parsed,
                )
            }
            .sortedBy { it.name.lowercase() }

        return OscUiState(
            rootState = getBooleanPrefValue(OscPrefKey.ROOT_STATE, prefs),
            homeConnector = getBooleanPrefValue(OscPrefKey.HOME_CONNECTOR, prefs),
            homeStatus = status,
            sessionDetails = parseVpnSessionStatus(status),
            hostname = getStringPrefValue(OscPrefKey.HOME_HOSTNAME, prefs),
            username = getStringPrefValue(OscPrefKey.HOME_USERNAME, prefs),
            password = getStringPrefValue(OscPrefKey.HOME_PASSWORD, prefs),
            sslPort = getIntPrefValue(OscPrefKey.SSL_PORT, prefs),
            sslTimeout = getIntPrefValue(OscPrefKey.SSL_TIMEOUT, prefs),
            sslVersion = getStringPrefValue(OscPrefKey.SSL_VERSION, prefs),
            sslDoVerify = getBooleanPrefValue(OscPrefKey.SSL_DO_VERIFY, prefs),
            sslDoSpecifyCert = getBooleanPrefValue(OscPrefKey.SSL_DO_SPECIFY_CERT, prefs),
            sslCertDir = getURIPrefValue(OscPrefKey.SSL_CERT_DIR, prefs),
            sslDoSelectSuites = getBooleanPrefValue(OscPrefKey.SSL_DO_SELECT_SUITES, prefs),
            sslSuites = getSetPrefValue(OscPrefKey.SSL_SUITES, prefs),
            sslDoUseCustomSni = getBooleanPrefValue(OscPrefKey.SSL_DO_USE_CUSTOM_SNI, prefs),
            sslCustomSni = getStringPrefValue(OscPrefKey.SSL_CUSTOM_SNI, prefs),
            proxyEnabled = getBooleanPrefValue(OscPrefKey.PROXY_DO_USE_PROXY, prefs),
            proxyHostname = getStringPrefValue(OscPrefKey.PROXY_HOSTNAME, prefs),
            proxyPort = getIntPrefValue(OscPrefKey.PROXY_PORT, prefs),
            proxyUsername = getStringPrefValue(OscPrefKey.PROXY_USERNAME, prefs),
            proxyPassword = getStringPrefValue(OscPrefKey.PROXY_PASSWORD, prefs),
            pppMru = getIntPrefValue(OscPrefKey.PPP_MRU, prefs),
            pppMtu = getIntPrefValue(OscPrefKey.PPP_MTU, prefs),
            pppAdjustTcpMss = getBooleanPrefValue(OscPrefKey.PPP_ADJUST_TCP_MSS, prefs),
            pppAuthProtocols = getSetPrefValue(OscPrefKey.PPP_AUTH_PROTOCOLS, prefs),
            pppAuthTimeout = getIntPrefValue(OscPrefKey.PPP_AUTH_TIMEOUT, prefs),
            pppIpv4Enabled = getBooleanPrefValue(OscPrefKey.PPP_IPv4_ENABLED, prefs),
            pppRequestStaticIpv4 = getBooleanPrefValue(OscPrefKey.PPP_DO_REQUEST_STATIC_IPv4_ADDRESS, prefs),
            pppStaticIpv4Address = getStringPrefValue(OscPrefKey.PPP_STATIC_IPv4_ADDRESS, prefs),
            pppIpv6Enabled = getBooleanPrefValue(OscPrefKey.PPP_IPv6_ENABLED, prefs),
            dnsRequestAddress = getBooleanPrefValue(OscPrefKey.DNS_DO_REQUEST_ADDRESS, prefs),
            dnsUseCustomServer = getBooleanPrefValue(OscPrefKey.DNS_DO_USE_CUSTOM_SERVER, prefs),
            dnsCustomAddress = getStringPrefValue(OscPrefKey.DNS_CUSTOM_ADDRESS, prefs),
            routeAddDefault = getBooleanPrefValue(OscPrefKey.ROUTE_DO_ADD_DEFAULT_ROUTE, prefs),
            routePrivateAddresses = getBooleanPrefValue(OscPrefKey.ROUTE_DO_ROUTE_PRIVATE_ADDRESSES, prefs),
            routeAddCustomRoutes = getBooleanPrefValue(OscPrefKey.ROUTE_DO_ADD_CUSTOM_ROUTES, prefs),
            routeCustomRoutes = getStringPrefValue(OscPrefKey.ROUTE_CUSTOM_ROUTES, prefs),
            routeEnableAppBasedRule = getBooleanPrefValue(OscPrefKey.ROUTE_DO_ENABLE_APP_BASED_RULE, prefs),
            routeAppListType = getStringPrefValue(OscPrefKey.ROUTE_APP_LIST_TYPE, prefs),
            routeShowBackgroundApps = getBooleanPrefValue(OscPrefKey.ROUTE_DO_SHOW_BACKGROUND_APPS, prefs),
            routeSelectedApps = getSetPrefValue(OscPrefKey.ROUTE_SELECTED_APPS, prefs),
            reconnectionEnabled = getBooleanPrefValue(OscPrefKey.RECONNECTION_ENABLED, prefs),
            reconnectionCount = getIntPrefValue(OscPrefKey.RECONNECTION_COUNT, prefs),
            reconnectionInterval = getIntPrefValue(OscPrefKey.RECONNECTION_INTERVAL, prefs),
            logSaveEnabled = getBooleanPrefValue(OscPrefKey.LOG_DO_SAVE_LOG, prefs),
            logDir = getURIPrefValue(OscPrefKey.LOG_DIR, prefs),
            savedProfiles = profiles,
        )
    }
}

@Composable
internal fun rememberOscPreferenceStore(prefs: SharedPreferences): OscPreferenceStore {
    val store = remember(prefs) { OscPreferenceStore(prefs) }
    DisposableEffect(prefs, store) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            store.refresh()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        store.refresh()
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    return store
}

internal fun parseVpnSessionStatus(raw: String): VpnSessionDetails {
    if (raw.isBlank()) return VpnSessionDetails()

    var section = ""
    var protocol: String? = null
    var cipherSuite: String? = null
    val assignedIps = mutableListOf<String>()
    val dnsServers = mutableListOf<String>()
    val routes = mutableListOf<String>()
    var appRuleLabel: String? = null
    val appRuleApps = mutableListOf<String>()

    raw.lineSequence().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return@forEach

        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            section = trimmed.removePrefix("[").removeSuffix("]")
            if (section == "Allowed Apps" || section == "Disallowed Apps") {
                appRuleLabel = section
            }
            return@forEach
        }

        when (section) {
            "SSL/TLS Parameters" -> {
                when {
                    trimmed.startsWith("PROTOCOL:") -> protocol = trimmed.substringAfter("PROTOCOL:").trim()
                    trimmed.startsWith("SUITE:") -> cipherSuite = trimmed.substringAfter("SUITE:").trim()
                }
            }
            "Assigned IP Address" -> assignedIps.add(trimmed)
            "DNS Server Address" -> dnsServers.add(trimmed)
            "Routing", "Routeing" -> routes.add(trimmed)
            "Allowed Apps", "Disallowed Apps" -> appRuleApps.add(trimmed)
        }
    }

    return VpnSessionDetails(
        sslProtocol = protocol,
        sslCipherSuite = cipherSuite,
        assignedIps = assignedIps,
        dnsServers = dnsServers,
        routes = routes,
        appRuleLabel = appRuleLabel,
        appRuleApps = appRuleApps,
        rawStatus = raw,
    )
}
