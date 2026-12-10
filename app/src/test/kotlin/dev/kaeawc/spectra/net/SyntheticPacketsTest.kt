package dev.kaeawc.spectra.net

import java.net.InetAddress
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyntheticPacketsTest {
    private val v4a = InetAddress.getByName("10.0.0.2")
    private val v4b = InetAddress.getByName("93.184.215.14")
    private val v6 = InetAddress.getByName("2606:2800:21f:cb07:6820:80da:af6b:8b2c")

    private fun u16(b: ByteArray, at: Int) =
        ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)

    @Test
    fun ipv4HeaderHasLengthProtocolAddressesAndAValidChecksum() {
        val payload = SyntheticPackets.tcp(40001, 443, SyntheticPackets.TCP_SYN, 1, 0)
        val packet = SyntheticPackets.ip(v4a, v4b, SyntheticPackets.PROTO_TCP, payload)
        assertEquals(0x45, packet[0].toInt())
        assertEquals(20 + payload.size, u16(packet, 2))
        assertEquals(SyntheticPackets.PROTO_TCP, packet[9].toInt())
        assertArrayEquals(v4a.address, packet.copyOfRange(12, 16))
        assertArrayEquals(v4b.address, packet.copyOfRange(16, 20))
        // A header whose checksum is right sums to zero.
        assertEquals(0, SyntheticPackets.ipv4Checksum(packet.copyOfRange(0, 20)))
    }

    @Test
    fun ipv6HeaderCarriesPayloadLengthAndNextHeader() {
        val device = InetAddress.getByName("fd00::2")
        val payload = SyntheticPackets.tcp(40001, 443, SyntheticPackets.TCP_SYN, 1, 0)
        val packet = SyntheticPackets.ip(device, v6, SyntheticPackets.PROTO_TCP, payload)
        assertEquals(6, (packet[0].toInt() and 0xFF) shr 4)
        assertEquals(payload.size, u16(packet, 4))
        assertEquals(SyntheticPackets.PROTO_TCP, packet[6].toInt())
        assertEquals(40 + payload.size, packet.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun mixedFamiliesAreRefused() {
        SyntheticPackets.ip(v4a, v6, SyntheticPackets.PROTO_TCP, ByteArray(0))
    }

    @Test
    fun tcpSegmentHasPortsFlagsAndAFiveWordHeader() {
        val segment = SyntheticPackets.tcp(40001, 443, SyntheticPackets.TCP_SYN_ACK, 7, 9)
        assertEquals(20, segment.size)
        assertEquals(40001, u16(segment, 0))
        assertEquals(443, u16(segment, 2))
        assertEquals(5, (segment[12].toInt() and 0xFF) shr 4)
        assertEquals(0x12, segment[13].toInt())
    }

    @Test
    fun dnsResponseEncodesQuestionAndOneAnswerPerAddress() {
        val msg = SyntheticPackets.dnsResponse(7, "graph.facebook.com", listOf(v4b, v6))
        assertEquals(7, u16(msg, 0))
        assertTrue(u16(msg, 2) and 0x8000 != 0) // response
        assertEquals(1, u16(msg, 4))
        assertEquals(2, u16(msg, 6))
        val name = SyntheticPackets.encodeName("graph.facebook.com")
        assertArrayEquals(name, msg.copyOfRange(12, 12 + name.size))
        // Question type A (mixed answers), then the first answer: pointer to the question name.
        var at = 12 + name.size
        assertEquals(1, u16(msg, at))
        at += 4
        assertEquals(0xC00C, u16(msg, at))
        assertEquals(1, u16(msg, at + 2))
        // pointer, type, class, TTL (4), length, data
        assertEquals(4, u16(msg, at + 10))
        assertArrayEquals(v4b.address, msg.copyOfRange(at + 12, at + 16))
        at += 16
        assertEquals(28, u16(msg, at + 2))
        assertEquals(16, u16(msg, at + 10))
        assertEquals(at + 12 + 16, msg.size)
    }

    @Test
    fun encodesNamesAsLabels() {
        val expected =
            byteArrayOf(7) +
                "example".toByteArray() +
                byteArrayOf(3) +
                "com".toByteArray() +
                byteArrayOf(0)
        assertArrayEquals(expected, SyntheticPackets.encodeName("example.com."))
    }

    @Test
    fun observedTrafficIsADnsAnswerThenAHandshakeFromTheApp() {
        val packets =
            ObservedTraffic.packetsFor(Observation("example.com", listOf(v4b), connected = true), 0)
        assertEquals(4, packets.size)
        assertFalse(packets[0].fromApp)
        assertEquals(SyntheticPackets.PROTO_UDP, packets[0].bytes[9].toInt())
        assertEquals(listOf(true, false, true), packets.drop(1).map { it.fromApp })
        // The SYN goes from the device to the answered address on 443.
        val syn = packets[1].bytes
        assertArrayEquals(v4b.address, syn.copyOfRange(16, 20))
        assertEquals(443, u16(syn, 22))
    }

    @Test
    fun observedTrafficWithoutAConnectionIsOnlyTheDnsAnswer() {
        assertEquals(
            1,
            ObservedTraffic.packetsFor(
                    Observation("example.com", listOf(v4b), connected = false),
                    0,
                )
                .size,
        )
        assertTrue(
            ObservedTraffic.packetsFor(
                    Observation("example.com", emptyList(), connected = false),
                    0,
                )
                .isEmpty(),
        )
    }
}
