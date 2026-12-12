package com.example.simplephotouploader

import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException

/** The primary sslip.io name already encodes its address. Never rewrite a URL or TLS hostname. */
internal class PhotoDns(private val system: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        return try {
            system.lookup(hostname)
        } catch (failure: UnknownHostException) {
            if (hostname != "194-55-235-241.sslip.io") throw failure
            listOf(InetAddress.getByAddress(hostname, byteArrayOf(194.toByte(), 55, 235.toByte(), 241.toByte())))
        }
    }

    companion object {
        val resolver: Dns = if (BuildConfig.FLAVOR == "clean") PhotoDns() else Dns.SYSTEM
    }
}
