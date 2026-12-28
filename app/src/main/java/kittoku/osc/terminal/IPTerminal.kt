package kittoku.osc.terminal

import android.os.ParcelFileDescriptor
import kittoku.osc.ControlMessage
import kittoku.osc.Result
import kittoku.osc.SharedBridge
import kittoku.osc.Where
import kittoku.osc.control.VpnTrafficTracker
import kittoku.osc.extension.toHexByteArray
import kittoku.osc.io.TcpMssClamper
import kittoku.osc.preference.LIST_TYPE_ALLOWED
import kittoku.osc.preference.OscPrefKey
import kittoku.osc.preference.accessor.getBooleanPrefValue
import kittoku.osc.preference.accessor.getStringPrefValue
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetAddress
import java.nio.ByteBuffer


internal class IPTerminal(private val bridge: SharedBridge) {
    private var fd: ParcelFileDescriptor? = null

    private var inputStream: FileInputStream? = null
    private var outputStream: FileOutputStream? = null

    private val doEnableAppBasedRule = getBooleanPrefValue(OscPrefKey.ROUTE_DO_ENABLE_APP_BASED_RULE, bridge.prefs)
    private val isAllowedList = getStringPrefValue(OscPrefKey.ROUTE_APP_LIST_TYPE, bridge.prefs) == LIST_TYPE_ALLOWED
    private val doAddDefaultRoute = getBooleanPrefValue(OscPrefKey.ROUTE_DO_ADD_DEFAULT_ROUTE, bridge.prefs)
    private val doRoutePrivateAddresses = getBooleanPrefValue(OscPrefKey.ROUTE_DO_ROUTE_PRIVATE_ADDRESSES, bridge.prefs)
    private val doUseCustomDNSServer = getBooleanPrefValue(OscPrefKey.DNS_DO_USE_CUSTOM_SERVER, bridge.prefs)
    private val doAddCustomRoutes = getBooleanPrefValue(OscPrefKey.ROUTE_DO_ADD_CUSTOM_ROUTES, bridge.prefs)

    internal suspend fun initialize() {
        if (bridge.PPP_IPv4_ENABLED) {
            if (bridge.currentIPv4.contentEquals(ByteArray(4))) {
                bridge.controlMailbox.send(ControlMessage(Where.IPv4, Result.ERR_INVALID_ADDRESS))
                return
            }

            InetAddress.getByAddress(bridge.currentIPv4).also {
                bridge.builder.addAddress(it, 32)
            }

            if (!bridge.currentProposedDNS.contentEquals(ByteArray(4))) {
                InetAddress.getByAddress(bridge.currentProposedDNS).also {
                    bridge.builder.addDnsServer(it)
                }
            }

            setIPv4BasedRouting()
        }

        if (bridge.PPP_IPv6_ENABLED) {
            if (bridge.currentIPv6.contentEquals(ByteArray(8))) {
                bridge.controlMailbox.send(ControlMessage(Where.IPv6, Result.ERR_INVALID_ADDRESS))
                return
            }

            ByteArray(16).also { // for link local addresses
                "FE80".toHexByteArray().copyInto(it)
                ByteArray(6).copyInto(it, destinationOffset = 2)
                bridge.currentIPv6.copyInto(it, destinationOffset = 8)
                bridge.builder.addAddress(InetAddress.getByAddress(it), 64)
            }

            setIPv6BasedRouting()
        }

        if (doUseCustomDNSServer) {
            val customDns = getStringPrefValue(OscPrefKey.DNS_CUSTOM_ADDRESS, bridge.prefs).trim()
            try {
                bridge.builder.addDnsServer(customDns)
            } catch (_: IllegalArgumentException) {
                bridge.controlMailbox.send(
                    ControlMessage(Where.IP, Result.ERR_INVALID_ADDRESS, "Invalid custom DNS server: $customDns")
                )
                return
            }
        }

        if (doAddCustomRoutes) {
            if (!addCustomRoutes()) return
        }

        if (doEnableAppBasedRule) {
            addAppBasedRules()
        }

        bridge.builder.setMtu(bridge.PPP_MTU)
        bridge.builder.setBlocking(true)
        bridge.service.logWriter?.write(
            "IP: Configured MTU=${bridge.PPP_MTU}, TCP MSS adjustment=${bridge.PPP_ADJUST_TCP_MSS}" +
                if (bridge.PPP_ADJUST_TCP_MSS) {
                    " (IPv4 MSS=${TcpMssClamper.ipv4MssForMtu(bridge.PPP_MTU)}, IPv6 MSS=${TcpMssClamper.ipv6MssForMtu(bridge.PPP_MTU)})"
                } else {
                    ""
                }
        )

        val established = bridge.builder.establish()
        if (established == null) {
            bridge.controlMailbox.send(
                ControlMessage(Where.IP, Result.ERR_VERIFICATION_FAILED, "VPN interface could not be established (permission revoked or another VPN active)")
            )
            return
        }

        fd = established.also {
            inputStream = FileInputStream(it.fileDescriptor)
            outputStream = FileOutputStream(it.fileDescriptor)
        }

        bridge.controlMailbox.send(ControlMessage(Where.IP, Result.PROCEEDED))
    }

    private fun setIPv4BasedRouting() {
        if (doAddDefaultRoute) {
            bridge.builder.addRoute("0.0.0.0", 0)
        }

        if (doRoutePrivateAddresses) {
            bridge.builder.addRoute("10.0.0.0", 8)
            bridge.builder.addRoute("172.16.0.0", 12)
            bridge.builder.addRoute("192.168.0.0", 16)
        }
    }

    private fun setIPv6BasedRouting() {
        if (doAddDefaultRoute) {
            bridge.builder.addRoute("::", 0)
        }

        if (doRoutePrivateAddresses) {
            bridge.builder.addRoute("fc00::", 7)
        }
    }

    private fun addAppBasedRules() {
        bridge.selectedApps.forEach {
            if (isAllowedList) {
                bridge.builder.addAllowedApplication(it.packageName)
            } else {
                bridge.builder.addDisallowedApplication(it.packageName)
            }
        }
    }

    private suspend fun addCustomRoutes(): Boolean {
        getStringPrefValue(OscPrefKey.ROUTE_CUSTOM_ROUTES, bridge.prefs)
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { line ->
                val parsed = line.split("/")
                if (parsed.size != 2) {
                    bridge.controlMailbox.send(ControlMessage(Where.ROUTE, Result.ERR_PARSING_FAILED, "Invalid route: $line"))
                    return false
                }

                val address = parsed[0].trim()
                val prefix = parsed[1].trim().toIntOrNull()
                if (prefix == null) {
                    bridge.controlMailbox.send(ControlMessage(Where.ROUTE, Result.ERR_PARSING_FAILED, "Invalid prefix in route: $line"))
                    return false
                }

                try {
                    bridge.builder.addRoute(address, prefix)
                } catch (_: IllegalArgumentException) {
                    bridge.controlMailbox.send(ControlMessage(Where.ROUTE, Result.ERR_PARSING_FAILED, "Rejected route: $line"))
                    return false
                }
            }

        return true
    }

    internal fun writePacket(start: Int, size: Int, buffer: ByteBuffer) {
        if (size <= 0) return
        // nothing will be written until initialized
        // the position won't be changed
        if (bridge.PPP_ADJUST_TCP_MSS) {
            TcpMssClamper.clampIfNeeded(buffer.array(), start, size, bridge.PPP_MTU)
        }
        outputStream?.write(buffer.array(), start, size)
        VpnTrafficTracker.recordRx(size)
    }

    internal fun readPacket(buffer: ByteBuffer): Boolean {
        buffer.clear()
        val readSize = inputStream?.read(buffer.array(), 0, bridge.PPP_MTU) ?: -1
        if (readSize <= 0) {
            buffer.limit(0)
            return false
        }
        buffer.position(readSize)
        buffer.flip()
        return true
    }

    internal fun close() {
        try {
            inputStream?.close()
        } catch (_: IOException) { }
        try {
            outputStream?.close()
        } catch (_: IOException) { }
        try {
            fd?.close()
        } catch (_: IOException) { }
        inputStream = null
        outputStream = null
        fd = null
    }
}
