package dev.kaeawc.spectra.net

import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/** What one host's lookup and HTTPS request did. */
data class ExerciseResult(
    val host: String,
    val addresses: List<InetAddress>,
    val httpStatus: Int?,
    val bytesReceived: Long,
    val error: String?,
    val millis: Long,
) {
    val observation: Observation
        get() = Observation(host, addresses, connected = httpStatus != null)
}

/**
 * Real DNS lookups and HTTPS requests to a few well-known hosts, one of them a tracker
 * (graph.facebook.com is in the Exodus list), so the engine has something to classify.
 */
class NetworkExercise(
    private val resolve: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
    private val fetch: (String) -> Fetched = ::httpsGet,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class Fetched(val status: Int, val bytes: Long)

    fun run(hosts: List<String> = DEFAULT_HOSTS): List<ExerciseResult> = hosts.map(::exercise)

    // Any failure, whatever its type, is the result to show for that host.
    @Suppress("TooGenericExceptionCaught")
    private fun exercise(host: String): ExerciseResult {
        val start = clock()
        val addresses =
            try {
                resolve(host)
            } catch (e: Exception) {
                return ExerciseResult(
                    host,
                    emptyList(),
                    null,
                    0,
                    "DNS: ${e.describe()}",
                    clock() - start,
                )
            }
        return try {
            val fetched = fetch(host)
            ExerciseResult(host, addresses, fetched.status, fetched.bytes, null, clock() - start)
        } catch (e: Exception) {
            ExerciseResult(host, addresses, null, 0, "HTTPS: ${e.describe()}", clock() - start)
        }
    }

    companion object {
        val DEFAULT_HOSTS =
            listOf("example.com", "github.com", "graph.facebook.com", "app-measurement.com")

        private const val TIMEOUT_MS = 10_000
        private const val MAX_BODY = 64 * 1024

        private fun Exception.describe() = message ?: javaClass.simpleName

        /** Reads at most [MAX_BODY] bytes; returns how many. */
        private fun drain(input: java.io.InputStream): Long {
            val buffer = ByteArray(8192)
            var total = 0L
            while (total < MAX_BODY) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
            }
            return total
        }

        /** GET https://[host]/, reading at most 64 KiB of the body. */
        fun httpsGet(host: String): Fetched {
            val connection = URL("https://$host/").openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.instanceFollowRedirects = false
                val status = connection.responseCode
                val stream =
                    if (status >= HttpURLConnection.HTTP_BAD_REQUEST) connection.errorStream
                    else connection.inputStream
                return Fetched(status, stream?.use(::drain) ?: 0L)
            } finally {
                connection.disconnect()
            }
        }
    }
}
