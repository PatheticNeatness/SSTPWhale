package kittoku.osc.io

/**
 * Clamps TCP MSS option in IPv4/IPv6 TCP SYN and SYN-ACK packets so segments fit
 * cleanly inside the configured VPN MTU (equivalent to router "Adjustment of TCP MSS").
 *
 * Updates the TCP checksum incrementally per RFC 1624.
 */
internal object TcpMssClamper {
    private const val IP_PROTO_TCP = 6
    private const val TCP_FLAG_SYN = 0x02
    private const val TCP_OPT_EOL = 0
    private const val TCP_OPT_NOP = 1
    private const val TCP_OPT_MSS = 2
    private const val TCP_OPT_MSS_LEN = 4

    internal fun ipv4MssForMtu(mtu: Int): Int = (mtu - 40).coerceAtLeast(28)

    internal fun ipv6MssForMtu(mtu: Int): Int = (mtu - 60).coerceAtLeast(28)

    internal fun clampIfNeeded(data: ByteArray, offset: Int, length: Int, mtu: Int): Boolean {
        if (length < 40 || offset < 0 || offset + length > data.size) return false

        val version = (data[offset].toInt() ushr 4) and 0x0F
        val tcpOffset: Int
        val maxMss: Int

        when (version) {
            4 -> {
                val ihl = (data[offset].toInt() and 0x0F) * 4
                if (ihl < 20 || length < ihl + 20) return false
                val protocol = data[offset + 9].toInt() and 0xFF
                if (protocol != IP_PROTO_TCP) return false
                // Skip non-first IPv4 fragments
                val fragOffset = ((data[offset + 6].toInt() and 0x1F) shl 8) or
                    (data[offset + 7].toInt() and 0xFF)
                if (fragOffset != 0) return false

                tcpOffset = offset + ihl
                maxMss = ipv4MssForMtu(mtu)
            }

            6 -> {
                if (length < 60) return false
                val nextHeader = data[offset + 6].toInt() and 0xFF
                if (nextHeader != IP_PROTO_TCP) return false

                tcpOffset = offset + 40
                maxMss = ipv6MssForMtu(mtu)
            }

            else -> return false
        }

        val packetEnd = offset + length
        if (tcpOffset + 20 > packetEnd) return false

        val flags = data[tcpOffset + 13].toInt() and 0xFF
        if ((flags and TCP_FLAG_SYN) == 0) return false

        val tcpHeaderLen = ((data[tcpOffset + 12].toInt() ushr 4) and 0x0F) * 4
        if (tcpHeaderLen <= 20 || tcpOffset + tcpHeaderLen > packetEnd) return false

        var pos = tcpOffset + 20
        val optionsEnd = tcpOffset + tcpHeaderLen
        while (pos < optionsEnd) {
            val kind = data[pos].toInt() and 0xFF
            if (kind == TCP_OPT_EOL) break
            if (kind == TCP_OPT_NOP) {
                pos += 1
                continue
            }
            if (pos + 1 >= optionsEnd) break
            val optLen = data[pos + 1].toInt() and 0xFF
            if (optLen < 2 || pos + optLen > optionsEnd) break

            if (kind == TCP_OPT_MSS && optLen == TCP_OPT_MSS_LEN) {
                val mssPos = pos + 2
                val oldMss = ((data[mssPos].toInt() and 0xFF) shl 8) or
                    (data[mssPos + 1].toInt() and 0xFF)
                if (oldMss > maxMss) {
                    val checksumOffset = tcpOffset + 16
                    if (((mssPos - tcpOffset) and 1) == 0) {
                        data[mssPos] = (maxMss ushr 8).toByte()
                        data[mssPos + 1] = (maxMss and 0xFF).toByte()
                        updateChecksum16(data, checksumOffset, oldMss, maxMss)
                    } else {
                        // Odd alignment relative to TCP header start: update both straddled 16-bit words
                        val word1Start = mssPos - 1
                        val oldWord1 = readUInt16(data, word1Start)
                        val oldWord2 = if (mssPos + 2 < packetEnd) {
                            readUInt16(data, mssPos + 1)
                        } else {
                            (data[mssPos + 1].toInt() and 0xFF) shl 8
                        }

                        data[mssPos] = (maxMss ushr 8).toByte()
                        data[mssPos + 1] = (maxMss and 0xFF).toByte()

                        val newWord1 = readUInt16(data, word1Start)
                        val newWord2 = if (mssPos + 2 < packetEnd) {
                            readUInt16(data, mssPos + 1)
                        } else {
                            (data[mssPos + 1].toInt() and 0xFF) shl 8
                        }
                        updateChecksum16(data, checksumOffset, oldWord1, newWord1)
                        updateChecksum16(data, checksumOffset, oldWord2, newWord2)
                    }
                    return true
                }
                return false
            }

            pos += optLen
        }

        return false
    }

    private fun readUInt16(data: ByteArray, index: Int): Int {
        return ((data[index].toInt() and 0xFF) shl 8) or (data[index + 1].toInt() and 0xFF)
    }

    private fun updateChecksum16(data: ByteArray, checksumOffset: Int, oldWord: Int, newWord: Int) {
        // RFC 1624 incremental checksum update: HC' = ~(~HC + ~m + m')
        val oldChecksum = readUInt16(data, checksumOffset)
        var sum = (oldChecksum.inv() and 0xFFFF) + (oldWord.inv() and 0xFFFF) + (newWord and 0xFFFF)
        while (sum ushr 16 != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        val newChecksum = sum.inv() and 0xFFFF
        data[checksumOffset] = (newChecksum ushr 8).toByte()
        data[checksumOffset + 1] = (newChecksum and 0xFF).toByte()
    }
}
