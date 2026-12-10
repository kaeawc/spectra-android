package dev.kaeawc.spectra.apps

import dev.kaeawc.spectra.apps.XmlEvent.End
import dev.kaeawc.spectra.apps.XmlEvent.Start
import dev.kaeawc.spectra.apps.XmlEvent.Text
import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkSecurityConfigTest {
    @Test
    fun readsDomainsWithInheritedCleartext() {
        val events =
            sequenceOf(
                Start("network-security-config"),
                Start("base-config", mapOf("cleartextTrafficPermitted" to "true")),
                End("base-config"),
                Start("domain-config", mapOf("cleartextTrafficPermitted" to "true")),
                Start("domain", mapOf("includeSubdomains" to "true")),
                Text(" Example.COM "),
                End("domain"),
                Start("domain-config"),
                Start("domain"),
                Text("inner.test"),
                End("domain"),
                End("domain-config"),
                End("domain-config"),
                Start("domain-config"),
                Start("domain"),
                Text("api.test"),
                End("domain"),
                Start("domain"),
                Text("api.test"),
                End("domain"),
                End("domain-config"),
                End("network-security-config"),
            )
        assertEquals(
            listOf(
                HostEntry("api.test", includeSubdomains = false, cleartextAllowed = false),
                HostEntry("example.com", includeSubdomains = true, cleartextAllowed = true),
                HostEntry("inner.test", includeSubdomains = false, cleartextAllowed = true),
            ),
            NetworkSecurityConfig.declaredHosts(events),
        )
    }

    @Test
    fun ignoresDomainsOutsideADomainConfig() {
        val events =
            sequenceOf(
                Start("network-security-config"),
                Start("domain"),
                Text("x.test"),
                End("domain"),
            )
        assertEquals(emptyList<HostEntry>(), NetworkSecurityConfig.declaredHosts(events))
    }
}
