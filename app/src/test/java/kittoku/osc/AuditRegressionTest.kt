package kittoku.osc

import kittoku.osc.io.TcpMssClamper
import kittoku.osc.preference.isValidIpv4Address
import kittoku.osc.preference.isValidIpv6Address
import kittoku.osc.preference.parseIpv4Bytes
import kittoku.osc.unit.ppp.PPP_HDLC_HEADER
import kittoku.osc.unit.ppp.PPP_PROTOCOL_PAP
import kittoku.osc.unit.ppp.auth.PAPAuthenticateAck
import kittoku.osc.unit.ppp.auth.PAPAuthenticateNak
import kittoku.osc.unit.ppp.auth.PAP_CODE_AUTHENTICATE_ACK
import kittoku.osc.unit.ppp.auth.PAP_CODE_AUTHENTICATE_NAK
import kittoku.osc.unit.sstp.SSTP_PACKET_TYPE_DATA
import kittoku.osc.ui.locale.AppLanguage
import kittoku.osc.update.AppUpdater
import kittoku.osc.update.GitHubAssetDto
import kittoku.osc.wireguard.WireGuardConfigHelper
import org.amnezia.awg.backend.Tunnel
import org.amnezia.awg.crypto.KeyPair
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class AuditRegressionTest {
    @Test
    fun papAckWithMessageConsumesEntireFrame() {
        val messageBytes = "Login succeeded".toByteArray(Charsets.US_ASCII)
        val pppLen = 4 + 1 + messageBytes.size
        val totalLen = 8 + pppLen

        val buffer = ByteBuffer.allocate(totalLen + 4)
        buffer.putShort(SSTP_PACKET_TYPE_DATA)
        buffer.putShort(totalLen.toShort())
        buffer.putShort(PPP_HDLC_HEADER)
        buffer.putShort(PPP_PROTOCOL_PAP)
        buffer.put(PAP_CODE_AUTHENTICATE_ACK)
        buffer.put(7)
        buffer.putShort(pppLen.toShort())
        buffer.put(messageBytes.size.toByte())
        buffer.put(messageBytes)
        // Sentinel bytes for next packet
        buffer.putInt(0x11223344)
        buffer.flip()

        val ack = PAPAuthenticateAck()
        ack.read(buffer)

        assertEquals(7.toByte(), ack.id)
        assertEquals(totalLen, buffer.position())
        assertEquals(0x11223344, buffer.int)
    }

    @Test
    fun papNakEmptyAndPaddedFramesConsumeEntireFrame() {
        val pppLen = 4
        val totalLen = 8 + pppLen
        val buffer = ByteBuffer.allocate(totalLen)
        buffer.putShort(SSTP_PACKET_TYPE_DATA)
        buffer.putShort(totalLen.toShort())
        buffer.putShort(PPP_HDLC_HEADER)
        buffer.putShort(PPP_PROTOCOL_PAP)
        buffer.put(PAP_CODE_AUTHENTICATE_NAK)
        buffer.put(3)
        buffer.putShort(pppLen.toShort())
        buffer.flip()

        val nak = PAPAuthenticateNak()
        nak.read(buffer)
        assertEquals(0, buffer.remaining())
    }

    @Test
    fun ipv4AndIpv6ValidationHandlesValidAndInvalidAddresses() {
        assertTrue(isValidIpv4Address("1.1.1.1"))
        assertTrue(isValidIpv4Address("192.168.0.255"))
        assertArrayEquals(byteArrayOf(10, 0, 0, 1), parseIpv4Bytes("10.0.0.1"))
        assertFalse(isValidIpv4Address("256.0.0.1"))
        assertFalse(isValidIpv4Address("1.2.3"))
        assertFalse(isValidIpv4Address("dns.example.com"))
        assertNull(parseIpv4Bytes("2001:db8::1"))

        assertTrue(isValidIpv6Address("2001:db8::1"))
        assertTrue(isValidIpv6Address("::1"))
        assertTrue(isValidIpv6Address("fe80::1"))
        assertTrue(isValidIpv6Address("2001:4860:4860::8888"))
        assertFalse(isValidIpv6Address("2001::db8::1"))
        assertFalse(isValidIpv6Address("not-an-ip"))
        assertFalse(isValidIpv6Address("1.1.1.1"))
    }

    @Test
    fun tcpMssClamperClampsIpv4SynPacket() {
        // Minimal 20B IPv4 + 24B TCP SYN with MSS=1460
        val packet = ByteArray(44)
        packet[0] = 0x45.toByte() // IPv4, IHL=5 (20B)
        packet[9] = 6 // TCP
        val tcpStart = 20
        packet[tcpStart + 12] = 0x60.toByte() // Data offset = 6 (24B)
        packet[tcpStart + 13] = 0x02.toByte() // SYN flag
        // MSS option: kind=2, len=4, value=1460 (0x05B4)
        packet[tcpStart + 20] = 2
        packet[tcpStart + 21] = 4
        packet[tcpStart + 22] = 0x05
        packet[tcpStart + 23] = 0xB4.toByte()

        val clamped = TcpMssClamper.clampIfNeeded(packet, 0, packet.size, mtu = 1360)
        assertTrue(clamped)
        val newMss = ((packet[tcpStart + 22].toInt() and 0xFF) shl 8) or (packet[tcpStart + 23].toInt() and 0xFF)
        assertEquals(1320, newMss)
    }

    @Test
    fun updaterVersionComparisonWorks() {
        assertTrue(AppUpdater.isNewerVersion("1.12.0", "1.11.0"))
        assertTrue(AppUpdater.isNewerVersion("v2.0.0", "1.12.0"))
        assertFalse(AppUpdater.isNewerVersion("1.12.0", "1.12.0"))
        assertFalse(AppUpdater.isNewerVersion("1.11.9", "1.12.0"))

        val assets = listOf(
            GitHubAssetDto("SSTPWhale-v1.14.1-universal-release.apk", 39_000_000L, "https://example.com/u.apk"),
            GitHubAssetDto("SSTPWhale-v1.14.1-arm64-v8a-release.apk", 13_000_000L, "https://example.com/64.apk"),
            GitHubAssetDto("SSTPWhale-v1.14.1-armeabi-v7a-release.apk", 12_000_000L, "https://example.com/32.apk"),
        )
        assertEquals(
            "SSTPWhale-v1.14.1-arm64-v8a-release.apk",
            AppUpdater.selectBestApkAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))?.name,
        )
        assertEquals(
            "SSTPWhale-v1.14.1-universal-release.apk",
            AppUpdater.selectBestApkAsset(assets, listOf("x86_64"))?.name,
        )
    }

    @Test
    fun appLanguageTagMappingWorks() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en-US"))
        assertEquals(AppLanguage.RUSSIAN, AppLanguage.fromTag("ru"))
        assertEquals(AppLanguage.RUSSIAN, AppLanguage.fromTag("ru-RU"))
    }

    @Test
    fun wireGuardStandardAndAmneziaConfigsParseCleanly() {
        val clientKey = KeyPair().privateKey.toBase64()
        val peerPubKey = KeyPair().publicKey.toBase64()

        val standardConf = "\uFEFF; comment line\r\n" +
            "[Interface]\r\n" +
            "PrivateKey = $clientKey\r\n" +
            "Address = 10.66.66.2/32\r\n" +
            "DNS = 1.1.1.1, 8.8.8.8\r\n" +
            "MTU = 1420\r\n\r\n" +
            "[Peer]\r\n" +
            "PublicKey = $peerPubKey\r\n" +
            "Endpoint = 203.0.113.10:51820\r\n" +
            "AllowedIPs = 0.0.0.0/0, ::/0\r\n" +
            "PersistentKeepalive = 25\r\n"

        val stdSummary = WireGuardConfigHelper.summarize(standardConf)
        assertTrue("Expected valid standard WG config: ${stdSummary.errorMessage}", stdSummary.isValid)
        assertFalse(stdSummary.isAmneziaWg)
        assertEquals(1420, stdSummary.mtu)
        assertEquals("203.0.113.10:51820", stdSummary.endpoint)
        assertEquals(25, stdSummary.persistentKeepalive)
        assertEquals(listOf("10.66.66.2/32"), stdSummary.addresses)

        val awgConf = """
            [Interface]
            PrivateKey = $clientKey
            Address = 10.8.1.2/32
            DNS = 1.1.1.1
            Jc = 4
            Jmin = 50
            Jmax = 400
            S1 = 55
            S2 = 60
            H1 = 123456
            H2 = 234567
            H3 = 345678
            H4 = 456789

            [Peer]
            PublicKey = $peerPubKey
            Endpoint = 198.51.100.7:443
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()

        val awgSummary = WireGuardConfigHelper.summarize(awgConf)
        assertTrue("Expected valid AmneziaWG config: ${awgSummary.errorMessage}", awgSummary.isValid)
        assertTrue(awgSummary.isAmneziaWg)
        assertTrue(awgSummary.awgSummary?.contains("Jc=4") == true)
        assertTrue(awgSummary.awgSummary?.contains("S1=55") == true)

        val badSummary = WireGuardConfigHelper.summarize("[Interface]\nPrivateKey = not-a-valid-key")
        assertFalse(badSummary.isValid)

        val safeName = WireGuardConfigHelper.safeInterfaceName("Москва Сервер (очень длинное имя)!")
        assertFalse(Tunnel.isNameInvalid(safeName))
    }
}
