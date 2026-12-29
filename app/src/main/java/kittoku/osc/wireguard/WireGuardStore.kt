package kittoku.osc.wireguard

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.amnezia.awg.config.Config
import java.io.BufferedReader
import java.io.StringReader
import java.util.UUID

private const val PREF_KEY_WG_PROFILES = "WG_PROFILES_JSON"
private const val PREF_KEY_WG_SELECTED_ID = "WG_SELECTED_PROFILE_ID"

@Serializable
internal data class WireGuardProfile(
    val id: String,
    val name: String,
    val configText: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

internal data class WireGuardParsedSummary(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val addresses: List<String> = emptyList(),
    val dnsServers: List<String> = emptyList(),
    val mtu: Int? = null,
    val endpoint: String? = null,
    val allowedIps: List<String> = emptyList(),
    val publicKeyShort: String? = null,
    val persistentKeepalive: Int? = null,
    val isAmneziaWg: Boolean = false,
    val awgSummary: String? = null,
    val peerCount: Int = 0,
)

internal object WireGuardConfigHelper {
    fun normalizeConfigText(raw: String): String {
        return raw
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .filterNot { it.trimStart().startsWith(";") }
            .joinToString("\n")
            .trim()
    }

    fun parse(raw: String): Config {
        val normalized = normalizeConfigText(raw)
        if (normalized.isEmpty()) {
            throw IllegalArgumentException("Empty WireGuard configuration")
        }
        return Config.parse(BufferedReader(StringReader(normalized)))
    }

    fun summarize(raw: String): WireGuardParsedSummary {
        return try {
            val cfg = parse(raw)
            val iface = cfg.getInterface()
            val peers = cfg.getPeers()
            val primaryPeer = peers.firstOrNull()

            val addresses = iface.addresses.map { it.toString() }
            val dnsServers = iface.dnsServers.mapNotNull { it.hostAddress }
            val mtu = iface.mtu.orElse(null)
            val endpoint = primaryPeer?.endpoint?.orElse(null)?.toString()
            val allowedIps = peers.flatMap { peer -> peer.allowedIps.map { it.toString() } }.distinct()
            val pubKey = primaryPeer?.publicKey?.toBase64()?.let { key ->
                if (key.length > 16) "${key.take(8)}…${key.takeLast(6)}" else key
            }
            val keepalive = primaryPeer?.persistentKeepalive?.orElse(null)

            val awgParts = buildList {
                iface.junkPacketCount.orElse(null)?.let { add("Jc=$it") }
                iface.junkPacketMinSize.orElse(null)?.let { add("Jmin=$it") }
                iface.junkPacketMaxSize.orElse(null)?.let { add("Jmax=$it") }
                iface.initPacketJunkSize.orElse(null)?.let { add("S1=$it") }
                iface.responsePacketJunkSize.orElse(null)?.let { add("S2=$it") }
                iface.cookieReplyPacketJunkSize.orElse(null)?.let { add("S3=$it") }
                iface.transportPacketJunkSize.orElse(null)?.let { add("S4=$it") }
                if (iface.initPacketMagicHeader.isPresent) add("H1–H4")
                if (iface.specialJunkI1.isPresent) add("I1–I5")
            }

            WireGuardParsedSummary(
                isValid = true,
                addresses = addresses,
                dnsServers = dnsServers,
                mtu = mtu,
                endpoint = endpoint,
                allowedIps = allowedIps,
                publicKeyShort = pubKey,
                persistentKeepalive = keepalive,
                isAmneziaWg = awgParts.isNotEmpty(),
                awgSummary = awgParts.takeIf { it.isNotEmpty() }?.joinToString(", "),
                peerCount = peers.size,
            )
        } catch (e: Exception) {
            WireGuardParsedSummary(
                isValid = false,
                errorMessage = e.message ?: e.javaClass.simpleName,
            )
        }
    }

    /**
     * Generates a WireGuard/AmneziaWG interface name guaranteed to satisfy Tunnel.NAME_PATTERN
     * (1..15 ASCII letters/digits/underscore) regardless of the user's display name.
     */
    fun safeInterfaceName(profileId: String): String {
        val clean = profileId.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }
        val suffix = clean.take(11).ifEmpty { "default" }
        return "wg_$suffix"
    }

    fun deriveProfileNameFromFileName(fileName: String?): String {
        if (fileName.isNullOrBlank()) return "WireGuard"
        return fileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .removeSuffix(".conf")
            .removeSuffix(".CONF")
            .removeSuffix(".txt")
            .trim()
            .ifEmpty { "WireGuard" }
    }
}

internal object WireGuardProfileRepository {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _profiles = MutableStateFlow<List<WireGuardProfile>>(emptyList())
    val profiles: StateFlow<List<WireGuardProfile>> = _profiles.asStateFlow()

    private val _selectedId = MutableStateFlow<String?>(null)
    val selectedId: StateFlow<String?> = _selectedId.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(prefs: SharedPreferences) {
        if (loaded) return
        reload(prefs)
    }

    fun reload(prefs: SharedPreferences) {
        val raw = prefs.getString(PREF_KEY_WG_PROFILES, null)
        val parsed = if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<WireGuardProfile>>(raw) }.getOrDefault(emptyList())
        }
        _profiles.value = parsed
        val savedSelected = prefs.getString(PREF_KEY_WG_SELECTED_ID, null)
        _selectedId.value = savedSelected?.takeIf { id -> parsed.any { it.id == id } }
            ?: parsed.firstOrNull()?.id
        loaded = true
    }

    fun findById(id: String, prefs: SharedPreferences): WireGuardProfile? {
        ensureLoaded(prefs)
        return _profiles.value.firstOrNull { it.id == id }
    }

    fun addProfile(
        name: String,
        rawConfig: String,
        prefs: SharedPreferences,
    ): WireGuardProfile {
        ensureLoaded(prefs)
        val normalized = WireGuardConfigHelper.normalizeConfigText(rawConfig)
        // Validate syntax before saving
        WireGuardConfigHelper.parse(normalized)

        val uniqueName = makeUniqueName(name.trim().ifEmpty { "WireGuard" }, _profiles.value)
        val profile = WireGuardProfile(
            id = UUID.randomUUID().toString(),
            name = uniqueName,
            configText = normalized,
        )
        val updated = listOf(profile) + _profiles.value
        persist(updated, profile.id, prefs)
        return profile
    }

    fun updateProfile(
        id: String,
        newName: String,
        rawConfig: String,
        prefs: SharedPreferences,
    ): WireGuardProfile {
        ensureLoaded(prefs)
        val normalized = WireGuardConfigHelper.normalizeConfigText(rawConfig)
        WireGuardConfigHelper.parse(normalized)

        val updatedList = _profiles.value.map { existing ->
            if (existing.id == id) {
                existing.copy(
                    name = newName.trim().ifEmpty { existing.name },
                    configText = normalized,
                )
            } else {
                existing
            }
        }
        persist(updatedList, _selectedId.value ?: id, prefs)
        return updatedList.first { it.id == id }
    }

    fun deleteProfile(id: String, prefs: SharedPreferences) {
        ensureLoaded(prefs)
        val updated = _profiles.value.filterNot { it.id == id }
        val nextSelected = if (_selectedId.value == id) {
            updated.firstOrNull()?.id
        } else {
            _selectedId.value
        }
        persist(updated, nextSelected, prefs)
    }

    fun selectProfile(id: String, prefs: SharedPreferences) {
        ensureLoaded(prefs)
        if (_profiles.value.any { it.id == id }) {
            _selectedId.value = id
            prefs.edit { putString(PREF_KEY_WG_SELECTED_ID, id) }
        }
    }

    private fun makeUniqueName(base: String, existing: List<WireGuardProfile>): String {
        val existingLower = existing.map { it.name.lowercase() }.toSet()
        if (base.lowercase() !in existingLower) return base
        var idx = 2
        while ("$base ($idx)".lowercase() in existingLower) {
            idx += 1
        }
        return "$base ($idx)"
    }

    private fun persist(
        list: List<WireGuardProfile>,
        selected: String?,
        prefs: SharedPreferences,
    ) {
        _profiles.value = list
        _selectedId.value = selected
        prefs.edit {
            putString(PREF_KEY_WG_PROFILES, json.encodeToString(list))
            putString(PREF_KEY_WG_SELECTED_ID, selected)
        }
    }
}
