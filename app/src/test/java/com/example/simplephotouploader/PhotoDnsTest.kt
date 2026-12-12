package com.example.simplephotouploader

import okhttp3.Dns
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException
import java.net.URI

class PhotoDnsTest {
    private val primary = URI(AppPrefs.DEFAULT_BACKEND_URL).host
    private val missing = UnknownHostException("offline")
    private val failed = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> = throw missing
    }

    @Test fun onlyPrimaryCanUseTheAddressEncodedInItsName() {
        val resolver = PhotoDns(failed)
        val address = resolver.lookup(primary).single()
        assertEquals(primary, address.hostName)
        assertEquals(primary.removeSuffix(".sslip.io").replace('-', '.'), address.hostAddress)
        for (host in listOf(URI(ConnectionPolicy.RESERVE_API).host, "other.sslip.io", "$primary.invalid")) {
            assertSame(missing, runCatching { resolver.lookup(host) }.exceptionOrNull())
        }
    }

    @Test fun successfulResolutionAlwaysWinsIncludingAfterOutage() {
        val system = object : Dns {
            var available = false
            override fun lookup(hostname: String): List<InetAddress> {
                if (!available) throw missing
                return listOf(InetAddress.getLoopbackAddress())
            }
        }
        val resolver = PhotoDns(system)
        assertFalse(resolver.lookup(primary).single().isLoopbackAddress)
        system.available = true
        assertTrue(resolver.lookup(primary).single().isLoopbackAddress)
    }

    @Test fun noFallbackForOtherErrors() {
        val failure = SecurityException("not permitted")
        val resolver = PhotoDns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = throw failure
        })
        assertSame(failure, runCatching { resolver.lookup(primary) }.exceptionOrNull())
    }
}
