package dev.kaeawc.spectra.apps

/** An XML parse event, so the config reader does not depend on Android's parser. */
sealed interface XmlEvent {
    data class Start(val name: String, val attributes: Map<String, String> = emptyMap()) : XmlEvent

    data class Text(val text: String) : XmlEvent

    data class End(val name: String) : XmlEvent
}

/** One `<domain>` of a network security config. */
data class HostEntry(
    val host: String,
    val includeSubdomains: Boolean,
    val cleartextAllowed: Boolean,
)

/**
 * Reads the `<domain>` entries of an Android network security config
 * (`res/xml/network_security_config.xml`). A `<domain-config>` without `cleartextTrafficPermitted`
 * inherits its parent's; the outermost defaults to not permitted (the platform default from Android
 * 9). Entries come back sorted and deduplicated, as the engine keeps them.
 */
object NetworkSecurityConfig {
    fun declaredHosts(events: Sequence<XmlEvent>): List<HostEntry> {
        val reader = Reader()
        events.forEach(reader::accept)
        return reader.hosts
            .distinct()
            .sortedWith(compareBy({ it.host }, { it.includeSubdomains }, { it.cleartextAllowed }))
    }

    private class Reader {
        val hosts = mutableListOf<HostEntry>()
        private val cleartext = ArrayDeque<Boolean>()
        private var domain: StringBuilder? = null
        private var includeSubdomains = false

        fun accept(event: XmlEvent) {
            when (event) {
                is XmlEvent.Start -> start(event)
                is XmlEvent.Text -> domain?.append(event.text)
                is XmlEvent.End -> end(event.name)
            }
        }

        private fun start(event: XmlEvent.Start) {
            when (event.name) {
                "domain-config" -> {
                    val own = event.bool("cleartextTrafficPermitted")
                    cleartext.addLast(own ?: cleartext.lastOrNull() ?: false)
                }
                "domain" -> {
                    domain = StringBuilder()
                    includeSubdomains = event.bool("includeSubdomains") ?: false
                }
            }
        }

        private fun end(name: String) {
            when (name) {
                "domain-config" -> cleartext.removeLastOrNull()
                "domain" -> {
                    val host = domain?.toString()?.trim()?.lowercase()
                    if (!host.isNullOrEmpty() && cleartext.isNotEmpty()) {
                        hosts += HostEntry(host, includeSubdomains, cleartext.last())
                    }
                    domain = null
                }
            }
        }

        private fun XmlEvent.Start.bool(name: String) = attributes[name]?.toBooleanStrictOrNull()
    }
}
