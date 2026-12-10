package dev.kaeawc.spectra.net

import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Raw IP packets describing traffic the app made itself, for the engine's `ingestPacket`.
 *
 * Until the VPN tunnel (#8) hands the engine real packets, the "Exercise network" button can only
 * tell it what the app saw: the answer to each DNS lookup and a TCP handshake to the address it
 * connected to. These builders write exactly those packets, so the engine names and classifies the
 * flows as it would from the tunnel. Checksums are computed for IPv4 headers only; the engine does
 * not verify transport checksums.
 */
object SyntheticPackets {
    const val PROTO_TCP = 6
    const val PROTO_UDP = 17

    const val TCP_SYN = 0x02
    const val TCP_ACK = 0x10
    const val TCP_SYN_ACK = TCP_SYN or TCP_ACK

    private const val DNS_TYPE_A = 1
    private const val DNS_TYPE_AAAA = 28
    private const val DNS_CLASS_IN = 1
    private const val DNS_TTL = 60
    private const val DNS_RESPONSE_FLAGS = 0x8180 // response, recursion desired and available

    /** An IPv4 or IPv6 packet from [src] to [dst] carrying [payload] (a TCP or UDP segment). */
    fun ip(src: InetAddress, dst: InetAddress, protocol: Int, payload: ByteArray): ByteArray =
        when {
            src is Inet4Address && dst is Inet4Address -> ipv4(src, dst, protocol, payload)
            src is Inet6Address && dst is Inet6Address -> ipv6(src, dst, protocol, payload)
            else -> throw IllegalArgumentException("mixed address families: $src -> $dst")
        }

    fun udp(srcPort: Int, dstPort: Int, payload: ByteArray): ByteArray {
        val out = Bytes()
        out.u16(srcPort)
        out.u16(dstPort)
        out.u16(UDP_HEADER + payload.size)
        out.u16(0) // checksum: optional over IPv4, not checked by the engine
        out.append(payload)
        return out.toByteArray()
    }

    fun tcp(srcPort: Int, dstPort: Int, flags: Int, seq: Long, ack: Long): ByteArray {
        val out = Bytes()
        out.u16(srcPort)
        out.u16(dstPort)
        out.u32(seq)
        out.u32(ack)
        out.u8((TCP_HEADER / 4) shl 4)
        out.u8(flags)
        out.u16(TCP_WINDOW)
        out.u16(0) // checksum
        out.u16(0) // urgent pointer
        return out.toByteArray()
    }

    /**
     * A DNS response to a query for [name] (type A, or AAAA when every answer is IPv6) answering
     * [answers], each as an A or AAAA record owned by [name].
     */
    fun dnsResponse(id: Int, name: String, answers: List<InetAddress>): ByteArray {
        val out = Bytes()
        out.u16(id)
        out.u16(DNS_RESPONSE_FLAGS)
        out.u16(1) // questions
        out.u16(answers.size)
        out.u16(0) // authority
        out.u16(0) // additional
        val nameOffset = out.size()
        out.append(encodeName(name))
        val allV6 = answers.isNotEmpty() && answers.all { it is Inet6Address }
        out.u16(if (allV6) DNS_TYPE_AAAA else DNS_TYPE_A)
        out.u16(DNS_CLASS_IN)
        for (address in answers) {
            out.u16(DNS_POINTER or nameOffset)
            out.u16(if (address is Inet6Address) DNS_TYPE_AAAA else DNS_TYPE_A)
            out.u16(DNS_CLASS_IN)
            out.u32(DNS_TTL.toLong())
            out.u16(address.address.size)
            out.append(address.address)
        }
        return out.toByteArray()
    }

    /** [name] as DNS labels. */
    fun encodeName(name: String): ByteArray {
        val out = Bytes()
        for (label in name.trimEnd('.').split('.')) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            require(bytes.size in 1..MAX_LABEL) { "bad DNS label in $name" }
            out.u8(bytes.size)
            out.append(bytes)
        }
        out.u8(0)
        return out.toByteArray()
    }

    /** The IPv4 header checksum: the ones' complement of the ones'-complement sum of its words. */
    fun ipv4Checksum(header: ByteArray): Int {
        var sum = 0L
        for (i in header.indices step 2) {
            val hi = header[i].toInt() and BYTE
            val lo = if (i + 1 < header.size) header[i + 1].toInt() and BYTE else 0
            sum += (hi shl 8) or lo
        }
        while (sum shr 16 != 0L) sum = (sum and WORD.toLong()) + (sum shr 16)
        return sum.inv().toInt() and WORD
    }

    private fun ipv4(
        src: Inet4Address,
        dst: Inet4Address,
        protocol: Int,
        payload: ByteArray,
    ): ByteArray {
        val header = Bytes()
        header.u8(0x45) // version 4, 5-word header
        header.u8(0)
        header.u16(IPV4_HEADER + payload.size)
        header.u16(0) // identification
        header.u16(0x4000) // don't fragment
        header.u8(HOP_LIMIT)
        header.u8(protocol)
        header.u16(0) // checksum, filled below
        header.append(src.address)
        header.append(dst.address)
        val bytes = header.toByteArray()
        val checksum = ipv4Checksum(bytes)
        bytes[CHECKSUM_OFFSET] = (checksum shr 8).toByte()
        bytes[CHECKSUM_OFFSET + 1] = checksum.toByte()
        return bytes + payload
    }

    private fun ipv6(
        src: Inet6Address,
        dst: Inet6Address,
        protocol: Int,
        payload: ByteArray,
    ): ByteArray {
        val out = Bytes()
        out.u32(0x6000_0000L) // version 6, no traffic class or flow label
        out.u16(payload.size)
        out.u8(protocol)
        out.u8(HOP_LIMIT)
        out.append(src.address)
        out.append(dst.address)
        out.append(payload)
        return out.toByteArray()
    }

    private const val IPV4_HEADER = 20
    private const val UDP_HEADER = 8
    private const val TCP_HEADER = 20
    private const val TCP_WINDOW = 65535
    private const val HOP_LIMIT = 64
    private const val CHECKSUM_OFFSET = 10
    private const val DNS_POINTER = 0xC000
    private const val MAX_LABEL = 63
    private const val BYTE = 0xFF
    private const val WORD = 0xFFFF

    private class Bytes : ByteArrayOutputStream() {
        fun u8(v: Int) = write(v and BYTE)

        fun u16(v: Int) {
            u8(v shr 8)
            u8(v)
        }

        fun u32(v: Long) {
            u16((v shr 16).toInt())
            u16(v.toInt())
        }

        fun append(b: ByteArray) = write(b, 0, b.size)
    }
}
