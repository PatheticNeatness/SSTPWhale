package kittoku.osc.preference

import android.content.Context
import android.content.SharedPreferences
import android.net.InetAddresses
import android.os.Build
import android.widget.Toast
import androidx.annotation.StringRes
import kittoku.osc.MAX_MRU
import kittoku.osc.MAX_MTU
import kittoku.osc.MIN_MRU
import kittoku.osc.MIN_MTU
import kittoku.osc.R
import kittoku.osc.preference.accessor.getBooleanPrefValue
import kittoku.osc.preference.accessor.getIntPrefValue
import kittoku.osc.preference.accessor.getSetPrefValue
import kittoku.osc.preference.accessor.getStringPrefValue
import kittoku.osc.preference.accessor.getURIPrefValue


internal fun toastInvalidSetting(message: String, context: Context) {
    Toast.makeText(context, context.getString(R.string.msg_invalid_setting, message), Toast.LENGTH_LONG).show()
}

internal fun parseIpv4Bytes(raw: String): ByteArray? {
    val parts = raw.trim().split('.')
    if (parts.size != 4) return null
    val bytes = ByteArray(4)
    for (i in 0..3) {
        val segment = parts[i]
        if (segment.isEmpty() || segment.length > 3 || !segment.all { it.isDigit() }) return null
        val value = segment.toIntOrNull() ?: return null
        if (value !in 0..255) return null
        bytes[i] = value.toByte()
    }
    return bytes
}

internal fun isValidIpv4Address(raw: String): Boolean = parseIpv4Bytes(raw) != null

internal fun isValidIpv6Address(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || !trimmed.contains(':')) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        return InetAddresses.isNumericAddress(trimmed) && !isValidIpv4Address(trimmed)
    }
    // Pure syntax check for API 24-28 (avoids DNS lookup on main thread)
    if (!trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) {
        return false
    }
    val doubleColonParts = trimmed.split("::")
    if (doubleColonParts.size > 2) return false
    val groups = doubleColonParts.flatMap { part ->
        if (part.isEmpty()) emptyList() else part.split(':')
    }
    val hasEmbeddedIpv4 = groups.lastOrNull()?.contains('.') == true
    val hexGroups = if (hasEmbeddedIpv4) groups.dropLast(1) else groups
    if (hasEmbeddedIpv4 && !isValidIpv4Address(groups.last())) return false
    if (hexGroups.any { it.isEmpty() || it.length > 4 || !it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }) {
        return false
    }
    val total16BitGroups = hexGroups.size + if (hasEmbeddedIpv4) 2 else 0
    return if (doubleColonParts.size == 2) total16BitGroups < 8 else total16BitGroups == 8
}

internal fun isValidIpAddress(raw: String): Boolean {
    return isValidIpv4Address(raw) || isValidIpv6Address(raw)
}

private fun hasWhitespaceOrControl(value: String): Boolean {
    return value.any { it.isWhitespace() || it.isISOControl() }
}

private fun Context?.msg(@StringRes resId: Int, fallback: String, vararg args: Any): String {
    return if (this != null) {
        if (args.isEmpty()) getString(resId) else getString(resId, *args)
    } else {
        fallback
    }
}

internal fun checkPreferences(prefs: SharedPreferences, context: Context? = null): String? {
    getStringPrefValue(OscPrefKey.HOME_HOSTNAME, prefs).trim().also {
        if (it.isEmpty()) return context.msg(R.string.err_hostname_missing, "Hostname is missing")
        if (hasWhitespaceOrControl(it)) {
            return context.msg(
                R.string.err_hostname_invalid,
                "Hostname must not contain spaces or control characters",
            )
        }
    }

    getIntPrefValue(OscPrefKey.SSL_PORT, prefs).also {
        if (it !in 1..65535) return context.msg(R.string.err_ssl_port_range, "The given port is out of 1-65535")
    }

    getIntPrefValue(OscPrefKey.SSL_TIMEOUT, prefs).also {
        if (it !in 1..300) {
            return context.msg(
                R.string.err_ssl_timeout_range,
                "SSL timeout period must be between 1 and 300 seconds",
            )
        }
    }

    val doSpecifyCerts = getBooleanPrefValue(OscPrefKey.SSL_DO_SPECIFY_CERT, prefs)
    val version = getStringPrefValue(OscPrefKey.SSL_VERSION, prefs)
    val certDir = getURIPrefValue(OscPrefKey.SSL_CERT_DIR, prefs)
    if (doSpecifyCerts && version == "DEFAULT") {
        return context.msg(
            R.string.err_cert_needs_ssl_version,
            "Specifying trusted certificates needs SSL version to be specified",
        )
    }

    if (doSpecifyCerts && certDir == null) {
        return context.msg(R.string.err_cert_dir_missing, "No certificates directory was selected")
    }

    val doSelectSuites = getBooleanPrefValue(OscPrefKey.SSL_DO_SELECT_SUITES, prefs)
    val suites = getSetPrefValue(OscPrefKey.SSL_SUITES, prefs)
    if (doSelectSuites && suites.isEmpty()) {
        return context.msg(R.string.err_ciphers_empty, "No cipher suite was selected")
    }

    val doUseCustomSNI = getBooleanPrefValue(OscPrefKey.SSL_DO_USE_CUSTOM_SNI, prefs)
    val isAPILevelLacked = Build.VERSION.SDK_INT < Build.VERSION_CODES.N
    val customSNIHostname = getStringPrefValue(OscPrefKey.SSL_CUSTOM_SNI, prefs).trim()
    if (doUseCustomSNI && isAPILevelLacked) {
        return context.msg(R.string.err_sni_api_level, "Custom SNI needs 24 or higher API level")
    }
    if (doUseCustomSNI && customSNIHostname.isEmpty()) {
        return context.msg(R.string.err_sni_blank, "Custom SNI Hostname must not be blank")
    }
    if (doUseCustomSNI && hasWhitespaceOrControl(customSNIHostname)) {
        return context.msg(R.string.err_sni_invalid, "Custom SNI Hostname contains invalid characters")
    }

    if (getBooleanPrefValue(OscPrefKey.PROXY_DO_USE_PROXY, prefs)) {
        getStringPrefValue(OscPrefKey.PROXY_HOSTNAME, prefs).trim().also {
            if (it.isEmpty()) {
                return context.msg(R.string.err_proxy_host_missing, "Proxy server hostname is missing")
            }
            if (hasWhitespaceOrControl(it)) {
                return context.msg(
                    R.string.err_proxy_host_invalid,
                    "Proxy server hostname contains invalid characters",
                )
            }
        }

        getIntPrefValue(OscPrefKey.PROXY_PORT, prefs).also {
            if (it !in 1..65535) {
                return context.msg(
                    R.string.err_proxy_port_range,
                    "The given proxy server port is out of 1-65535",
                )
            }
        }
    }

    getIntPrefValue(OscPrefKey.PPP_MRU, prefs).also {
        if (it !in MIN_MRU..MAX_MRU) {
            return context.msg(R.string.err_mru_range, "The given MRU is out of $MIN_MRU-$MAX_MRU", MIN_MRU, MAX_MRU)
        }
    }

    getIntPrefValue(OscPrefKey.PPP_MTU, prefs).also {
        if (it !in MIN_MTU..MAX_MTU) {
            return context.msg(R.string.err_mtu_range, "The given MTU is out of $MIN_MTU-$MAX_MTU", MIN_MTU, MAX_MTU)
        }
    }

    val isIPv4Enabled = getBooleanPrefValue(OscPrefKey.PPP_IPv4_ENABLED, prefs)
    val isIPv6Enabled = getBooleanPrefValue(OscPrefKey.PPP_IPv6_ENABLED, prefs)
    if (!isIPv4Enabled && !isIPv6Enabled) {
        return context.msg(R.string.err_no_ip_protocol, "No network protocol was enabled")
    }

    val isStaticIPv4Requested = getBooleanPrefValue(OscPrefKey.PPP_DO_REQUEST_STATIC_IPv4_ADDRESS, prefs)
    if (isIPv4Enabled && isStaticIPv4Requested) {
        getStringPrefValue(OscPrefKey.PPP_STATIC_IPv4_ADDRESS, prefs).trim().also {
            if (it.isEmpty()) {
                return context.msg(R.string.err_static_ipv4_missing, "No static IPv4 address was given")
            }
            if (!isValidIpv4Address(it)) {
                return context.msg(R.string.err_static_ipv4_invalid, "Invalid static IPv4 address: $it", it)
            }
        }
    }

    val authProtocols = getSetPrefValue(OscPrefKey.PPP_AUTH_PROTOCOLS, prefs)
    if (authProtocols.isEmpty()) {
        return context.msg(R.string.err_no_auth_protocol, "No authentication protocol was selected")
    }

    getIntPrefValue(OscPrefKey.PPP_AUTH_TIMEOUT, prefs).also {
        if (it < 1) {
            return context.msg(
                R.string.err_auth_timeout_range,
                "PPP authentication timeout period must be >=1 second",
            )
        }
    }

    val isCustomDNSServerUsed = getBooleanPrefValue(OscPrefKey.DNS_DO_USE_CUSTOM_SERVER, prefs)
    val customDns = getStringPrefValue(OscPrefKey.DNS_CUSTOM_ADDRESS, prefs).trim()
    if (isCustomDNSServerUsed) {
        if (customDns.isEmpty()) {
            return context.msg(R.string.err_custom_dns_missing, "No custom DNS server address was given")
        }
        if (!isValidIpAddress(customDns)) {
            return context.msg(
                R.string.err_custom_dns_invalid,
                "Invalid custom DNS server address: $customDns",
                customDns,
            )
        }
    }

    if (getBooleanPrefValue(OscPrefKey.ROUTE_DO_ADD_CUSTOM_ROUTES, prefs)) {
        val routes = getStringPrefValue(OscPrefKey.ROUTE_CUSTOM_ROUTES, prefs)
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        for (line in routes) {
            val parts = line.split('/')
            if (parts.size != 2) {
                return context.msg(R.string.err_route_format, "Invalid custom route format: $line", line)
            }
            val addr = parts[0].trim()
            val prefix = parts[1].trim().toIntOrNull()
                ?: return context.msg(R.string.err_route_prefix, "Invalid custom route prefix: $line", line)
            val validRoute = when {
                isValidIpv4Address(addr) -> prefix in 0..32
                isValidIpv6Address(addr) -> prefix in 0..128
                else -> false
            }
            if (!validRoute) {
                return context.msg(R.string.err_route_invalid, "Invalid custom route: $line", line)
            }
        }
    }

    if (getBooleanPrefValue(OscPrefKey.RECONNECTION_ENABLED, prefs)) {
        getIntPrefValue(OscPrefKey.RECONNECTION_COUNT, prefs).also {
            if (it < 1) return context.msg(R.string.err_reconnect_count, "Retry Count must be a positive integer")
        }
        getIntPrefValue(OscPrefKey.RECONNECTION_INTERVAL, prefs).also {
            if (it < 1) return context.msg(R.string.err_reconnect_interval, "Retry Interval must be >=1 second")
        }
    }

    return null
}
