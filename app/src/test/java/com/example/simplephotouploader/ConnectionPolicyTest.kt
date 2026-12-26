package com.example.simplephotouploader

import org.junit.Assert.*
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class ConnectionPolicyTest {
    @Test fun failoverIsOnlyForKnownHttpsRoutesAndNeverForQueryStringsOrCustomServers() {
        val primary = AppPrefs.DEFAULT_BACKEND_URL
        assertEquals(listOf("$primary/upload-v2", "${ConnectionPolicy.RESERVE_API}/upload-v2"),
            ConnectionPolicy.apiAddresses("$primary/upload-v2", "POST"))
        val id = "60c4be62-4a2b-485d-964b-52d02c6a88cc"
        assertEquals(2, ConnectionPolicy.apiAddresses("$primary/upload-jobs/$id/chat-message", "DELETE").size)
        for (url in listOf("$primary/admin", "$primary/upload-v2?token=private",
            "http://194.55.235.241:8000/upload-v2", "http://127.0.0.1:1234/upload-v2",
            "https://194-55-235-241.sslip.io@evil.test/mobile-api/upload-v2")) {
            assertEquals(listOf(url), ConnectionPolicy.apiAddresses(url, "POST"))
        }
    }
    @Test fun errorIncludesFailurePhaseWithoutRawExceptionOrAddress() {
        assertEquals("dns_failed", ConnectionPolicy.error(UnknownHostException("private-host"), "dns"))
        assertEquals("tls_failed", ConnectionPolicy.error(SSLHandshakeException("secret"), "tls"))
        assertEquals("upload_timeout", ConnectionPolicy.error(SocketTimeoutException("private path"), "upload"))
        assertEquals("response_timeout", ConnectionPolicy.error(SocketTimeoutException(), "response"))
        assertFalse(ConnectionPolicy.message("tls_failed", "01234567").contains("secret"))
    }

    @Test fun capabilitiesAcceptsOnlyTheDeviceAndPackagingQueriesSentByTheApp() {
        val primary = AppPrefs.DEFAULT_BACKEND_URL + "/cook-v2/capabilities"
        val reserve = ConnectionPolicy.RESERVE_API + "/cook-v2/capabilities"
        for (suffix in listOf("", "?deviceUuid=device-a", "?deviceUuid=device-a&packagingStatus=1",
            "?packagingStatus=1&deviceUuid=device-a")) {
            assertEquals(listOf(primary + suffix, reserve + suffix), ConnectionPolicy.apiAddresses(primary + suffix, "GET"))
            assertEquals(listOf(reserve + suffix, primary + suffix), ConnectionPolicy.apiAddresses(reserve + suffix, "GET"))
            assertEquals(listOf(primary + suffix), ConnectionPolicy.apiAddresses(primary + suffix, "POST"))
        }
        for (bad in listOf("deviceUuid=", "deviceUuid", "deviceUuid=%20", "packagingStatus=1",
            "deviceUuid=a&deviceUuid=b", "deviceUuid=a&packagingStatus=0", "deviceUuid=a&packagingStatus",
            "deviceUuid=a&packagingStatus=1&packagingStatus=1", "deviceUuid=a&token=x",
            "deviceUuid=a&packagingStatus=1&token=x", "deviceUuid=a#other")) {
            val url = "$primary?$bad"
            assertEquals(listOf(url), ConnectionPolicy.apiAddresses(url, "GET"))
        }
    }

    @Test fun cookRoutesFailOverOnlyForKnownMethodAndQuery() {
        val primary = AppPrefs.DEFAULT_BACKEND_URL
        val reserve = ConnectionPolicy.RESERVE_API
        val routes = listOf(
            "GET" to "/cook-v2/capabilities", "GET" to "/cook-v2/binding?deviceUuid=device-a",
            "GET" to "/cook-v2/employees?deviceUuid=device-a",
            "GET" to "/cook-v2/employees/hidden?deviceUuid=device-a",
            "GET" to "/cook-v2/shifts?deviceUuid=device-a&operationalDate=2026-11-06",
            "GET" to "/cook-v2/branch-shift?deviceUuid=device-a&operationalDate=2026-11-06",
            "POST" to "/cook-v2/binding/initialize", "POST" to "/cook-v2/employees/manual",
            "POST" to "/cook-v2/employees/visibility",
            "POST" to "/cook-v2/shifts", "POST" to "/cook-v2/shift-presence", "POST" to "/cook-v2/upload",
            "POST" to "/cook-v2/report-upload", "PUT" to "/cook-v2/photo-context")
        routes.forEach { (method, path) ->
            assertEquals(listOf("$primary$path", "$reserve$path"), ConnectionPolicy.apiAddresses("$primary$path", method))
            assertEquals(listOf("$reserve$path", "$primary$path"), ConnectionPolicy.apiAddresses("$reserve$path", method))
        }
        for ((method, path) in listOf("POST" to "/cook-v2/photo-context", "DELETE" to "/cook-v2/shifts",
            "GET" to "/cook-v2/report-upload", "POST" to "/cook-v2/report-upload?token=secret",
            "GET" to "/cook-v2/employees?deviceUuid=a&token=secret",
            "GET" to "/cook-v2/binding?deviceUuid=a&deviceUuid=b", "GET" to "/cook-v2/admin?deviceUuid=a")) {
            assertEquals(listOf("$primary$path"), ConnectionPolicy.apiAddresses("$primary$path", method))
        }
    }
}
