package dev.kaeawc.spectra.net

import java.net.Inet4Address
import java.net.InetAddress

/** One hostname the app looked up and, when [connected], reached over HTTPS on [port]. */
data class Observation(
    val host: String,
    val addresses: List<InetAddress>,
    val connected: Boolean,
    val port: Int = HTTPS_PORT,
)

/** A packet for the engine, and whether the app sent it (so it carries the app's uid). */
class SyntheticPacket(val bytes: ByteArray, val fromApp: Boolean)

/**
 * Turns what the app observed into the packets the tunnel would have carried: the resolver's DNS
 * answer, then a TCP handshake from the device to the first address of the answer's family the app
 * connected with. Device and resolver addresses are fixed private ones; [index] keeps each
 * observation's ports and DNS id distinct.
 */
object ObservedTraffic {
    private val deviceV4: InetAddress = InetAddress.getByName("10.0.0.2")
    private val resolverV4: InetAddress = InetAddress.getByName("10.0.0.1")
    private val deviceV6: InetAddress = InetAddress.getByName("fd00::2")

    private const val DNS_PORT = 53
    private const val FIRST_LOCAL_PORT = 40000
    private const val INITIAL_SEQ = 1000L
    private const val SERVER_SEQ = 5000L

    fun packetsFor(observation: Observation, index: Int): List<SyntheticPacket> {
        if (observation.addresses.isEmpty()) return emptyList()
        val localPort = FIRST_LOCAL_PORT + index * 2
        val packets = mutableListOf<SyntheticPacket>()

        val dns = SyntheticPackets.dnsResponse(index + 1, observation.host, observation.addresses)
        packets +=
            SyntheticPacket(
                SyntheticPackets.ip(
                    resolverV4,
                    deviceV4,
                    SyntheticPackets.PROTO_UDP,
                    SyntheticPackets.udp(DNS_PORT, localPort, dns),
                ),
                fromApp = false,
            )
        if (!observation.connected) return packets

        val remote = observation.addresses.first()
        val device = if (remote is Inet4Address) deviceV4 else deviceV6
        val tcpPort = localPort + 1
        fun tcp(fromApp: Boolean, flags: Int, seq: Long, ack: Long): SyntheticPacket {
            val segment =
                if (fromApp) SyntheticPackets.tcp(tcpPort, observation.port, flags, seq, ack)
                else SyntheticPackets.tcp(observation.port, tcpPort, flags, seq, ack)
            val bytes =
                if (fromApp)
                    SyntheticPackets.ip(device, remote, SyntheticPackets.PROTO_TCP, segment)
                else SyntheticPackets.ip(remote, device, SyntheticPackets.PROTO_TCP, segment)
            return SyntheticPacket(bytes, fromApp)
        }
        packets += tcp(fromApp = true, SyntheticPackets.TCP_SYN, INITIAL_SEQ, 0)
        packets += tcp(fromApp = false, SyntheticPackets.TCP_SYN_ACK, SERVER_SEQ, INITIAL_SEQ + 1)
        packets += tcp(fromApp = true, SyntheticPackets.TCP_ACK, INITIAL_SEQ + 1, SERVER_SEQ + 1)
        return packets
    }
}

const val HTTPS_PORT = 443
