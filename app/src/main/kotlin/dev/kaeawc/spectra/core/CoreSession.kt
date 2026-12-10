package dev.kaeawc.spectra.core

import dev.kaeawc.spectra.apps.InstalledApp
import dev.kaeawc.spectra.net.Observation
import dev.kaeawc.spectra.net.ObservedTraffic
import java.io.File
import java.util.UUID
import uniffi.spectra_mobile_core.AppMetadata
import uniffi.spectra_mobile_core.Capabilities
import uniffi.spectra_mobile_core.DeclaredHost
import uniffi.spectra_mobile_core.Engine
import uniffi.spectra_mobile_core.EngineConfig
import uniffi.spectra_mobile_core.Report

/** What the packets the app fed the engine did. */
data class IngestSummary(val packets: Int, val decoded: Int)

/**
 * The one mobile-core [Engine] the app holds, with its store under the app's files directory. Every
 * call blocks (persist writes SQLite), so callers stay off the main thread.
 */
class CoreSession
private constructor(
    private val engine: Engine,
    private val clock: () -> Long,
) : AutoCloseable {
    val capabilities: Capabilities = engine.capabilities()

    fun register(apps: List<InstalledApp>) {
        for (app in apps) {
            engine.setAppMetadata(
                AppMetadata(
                    uid = app.uid.toUInt(),
                    appId = app.packageName,
                    label = app.label,
                    declaredPermissions = app.permissions,
                    declaredHosts =
                        app.hosts.map {
                            DeclaredHost(it.host, it.includeSubdomains, it.cleartextAllowed)
                        },
                ),
            )
        }
    }

    /** Feeds [observations] as packets, the app's own attributed to [appUid]. */
    fun ingest(observations: List<Observation>, appUid: Int): IngestSummary {
        var packets = 0
        var decoded = 0
        observations.forEachIndexed { index, observation ->
            for (packet in ObservedTraffic.packetsFor(observation, index)) {
                packets++
                val uid = if (packet.fromApp) appUid.toUInt() else null
                if (engine.ingestPacket(packet.bytes, nowMicros(), uid)) decoded++
            }
        }
        return IngestSummary(packets, decoded)
    }

    fun report(): Report = engine.report(nowMicros())

    /** Saves a snapshot and reconciles issues; returns the touched issue ids. */
    fun persist(): List<String> = engine.persist(nowMicros())

    private fun nowMicros(): ULong = (clock() * MICROS_PER_MILLI).toULong()

    override fun close() = engine.close()

    companion object {
        private const val MICROS_PER_MILLI = 1000L
        private const val KEEP_SNAPSHOTS = 20u

        fun open(filesDir: File, clock: () -> Long = System::currentTimeMillis): CoreSession {
            val dir = filesDir.resolve("spectra").apply { mkdirs() }
            val config =
                EngineConfig(
                    storePath = dir.resolve("mobile-core.db").path,
                    deviceId = installId(dir),
                    keepSnapshots = KEEP_SNAPSHOTS,
                )
            return CoreSession(Engine(config), clock)
        }

        /** A random id made once per install, the store's device id. */
        private fun installId(dir: File): String {
            val file = dir.resolve("install-id")
            file
                .takeIf { it.isFile }
                ?.readText()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let {
                    return it
                }
            val id = UUID.randomUUID().toString()
            file.writeText(id)
            return id
        }
    }
}
