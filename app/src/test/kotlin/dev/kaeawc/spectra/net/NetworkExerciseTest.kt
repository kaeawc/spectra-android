package dev.kaeawc.spectra.net

import java.net.InetAddress
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkExerciseTest {
    private val address = InetAddress.getByName("192.0.2.1")

    @Test
    fun recordsLookupsRequestsAndFailures() {
        val exercise =
            NetworkExercise(
                resolve = { host ->
                    if (host == "missing.test") throw UnknownHostException(host)
                    else listOf(address)
                },
                fetch = { host ->
                    if (host == "down.test") error("refused") else NetworkExercise.Fetched(200, 12)
                },
                clock = { 0L },
            )
        val (ok, missing, down) = exercise.run(listOf("ok.test", "missing.test", "down.test"))

        assertEquals(200, ok.httpStatus)
        assertNull(ok.error)
        assertEquals(Observation("ok.test", listOf(address), connected = true), ok.observation)

        assertEquals(true, missing.error?.startsWith("DNS:"))
        assertTrue(missing.addresses.isEmpty())

        assertEquals(true, down.error?.startsWith("HTTPS:"))
        assertEquals(Observation("down.test", listOf(address), connected = false), down.observation)
    }
}
