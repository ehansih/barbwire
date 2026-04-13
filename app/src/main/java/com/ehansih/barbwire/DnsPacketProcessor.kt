package com.ehansih.barbwire

object DnsPacketProcessor {

    /**
     * Extract queried domain name from a raw IP/UDP/DNS packet.
     * Packet layout: IP header (20 bytes) + UDP header (8 bytes) + DNS payload
     */
    fun extractDomain(packet: ByteArray): String? {
        return try {
            if (packet.size < 41) return null // 20+8+12+1 minimum
            var pos = 28 + 12 // skip IP(20) + UDP(8) + DNS header(12)
            val sb = StringBuilder()
            while (pos < packet.size) {
                val len = packet[pos++].toInt() and 0xFF
                if (len == 0) break
                // Pointer compression — shouldn't appear in queries, skip if so
                if (len and 0xC0 == 0xC0) break
                if (sb.isNotEmpty()) sb.append('.')
                repeat(len) {
                    if (pos < packet.size) sb.append(packet[pos++].toChar())
                }
            }
            sb.toString().lowercase().ifEmpty { null }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Build an NXDOMAIN response for the given query packet.
     */
    fun buildNxdomainResponse(query: ByteArray): ByteArray? {
        return try {
            val dnsOffset = 28
            if (query.size < dnsOffset + 12) return null

            val dnsQuery = query.copyOfRange(dnsOffset, query.size)
            val dnsResponse = dnsQuery.copyOf()

            // Flip QR bit to 1 (response), AA=1, set RCODE=3 (NXDOMAIN)
            dnsResponse[2] = ((dnsResponse[2].toInt() and 0xFF) or 0x84).toByte()
            dnsResponse[3] = ((dnsResponse[3].toInt() and 0xF0) or 0x03).toByte()

            wrapDnsResponse(query, dnsResponse)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Wrap a DNS payload back into a full IP/UDP packet,
     * reversing src/dst of the original query.
     */
    fun wrapDnsResponse(originalQuery: ByteArray, dnsPayload: ByteArray): ByteArray? {
        return try {
            val totalLen = 20 + 8 + dnsPayload.size
            val pkt = ByteArray(totalLen)

            // --- IP Header ---
            pkt[0] = 0x45.toByte()          // Version=4, IHL=5
            pkt[1] = 0x00                    // DSCP/ECN
            pkt[2] = (totalLen shr 8).toByte()
            pkt[3] = totalLen.toByte()
            pkt[4] = originalQuery[4]        // ID (copy)
            pkt[5] = originalQuery[5]
            pkt[6] = 0x40                    // Don't fragment
            pkt[7] = 0x00
            pkt[8] = 0x40.toByte()           // TTL = 64
            pkt[9] = 0x11                    // Protocol = UDP
            pkt[10] = 0x00                   // Checksum (computed below)
            pkt[11] = 0x00
            // Swap src ↔ dst addresses
            System.arraycopy(originalQuery, 16, pkt, 12, 4) // orig dst → new src
            System.arraycopy(originalQuery, 12, pkt, 16, 4) // orig src → new dst
            // Compute IP checksum
            val ipChecksum = ipChecksum(pkt, 0, 20)
            pkt[10] = (ipChecksum shr 8).toByte()
            pkt[11] = ipChecksum.toByte()

            // --- UDP Header ---
            pkt[20] = originalQuery[22]      // swap ports: orig dst → new src
            pkt[21] = originalQuery[23]
            pkt[22] = originalQuery[20]      // orig src → new dst
            pkt[23] = originalQuery[21]
            val udpLen = 8 + dnsPayload.size
            pkt[24] = (udpLen shr 8).toByte()
            pkt[25] = udpLen.toByte()
            pkt[26] = 0x00                   // UDP checksum (optional, skip)
            pkt[27] = 0x00

            // --- DNS Payload ---
            System.arraycopy(dnsPayload, 0, pkt, 28, dnsPayload.size)

            pkt
        } catch (e: Exception) {
            null
        }
    }

    private fun ipChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0
        var i = offset
        while (i < offset + length - 1) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if ((offset + length) % 2 != 0) {
            sum += (data[offset + length - 1].toInt() and 0xFF) shl 8
        }
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.inv() and 0xFFFF
    }
}
