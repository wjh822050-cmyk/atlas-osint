package com.atlasosint.app.core.connector

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

/** Rejects URLs that resolve to non-public address space before opening a connection. */
internal object PublicNetworkAddress {
    fun requirePublicHttpUrl(value: String) {
        val uri = URI(value)
        require(uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) {
            "Only HTTP(S) URLs are allowed"
        }
        require(uri.userInfo == null) { "URLs containing credentials are not allowed" }
        val host = uri.host ?: throw IllegalArgumentException("URL must contain a valid host")
        require(!host.equals("localhost", true) && !host.endsWith(".localhost", true)) {
            "Local hostnames are not allowed"
        }
        val addresses = InetAddress.getAllByName(host)
        require(addresses.isNotEmpty() && addresses.all(::isPublicAddress)) {
            "Feed host resolves to a non-public or reserved IP address"
        }
    }

    internal fun isPublicAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress ||
            address.isLinkLocalAddress || address.isSiteLocalAddress || address.isMulticastAddress
        ) return false
        return when (address) {
            is Inet4Address -> isPublicIpv4(address.address)
            is Inet6Address -> isPublicIpv6(address.address)
            else -> false
        }
    }

    private fun isPublicIpv4(bytes: ByteArray): Boolean {
        val a = bytes[0].toInt() and 0xff
        val b = bytes[1].toInt() and 0xff
        val c = bytes[2].toInt() and 0xff
        return when {
            a == 0 || a == 10 || a == 127 -> false
            a == 100 && b in 64..127 -> false
            a == 169 && b == 254 -> false
            a == 172 && b in 16..31 -> false
            a == 192 && (b == 0 || b == 2 || b == 168) -> false
            a == 192 && b == 88 && c == 99 -> false
            a == 198 && b in 18..19 -> false
            a == 198 && b == 51 && c == 100 -> false
            a == 203 && b == 0 && c == 113 -> false
            a >= 224 -> false
            else -> true
        }
    }

    private fun isPublicIpv6(bytes: ByteArray): Boolean {
        if (bytes.size != 16) return false
        val first = bytes[0].toInt() and 0xff
        val second = bytes[1].toInt() and 0xff
        // Accept global unicast (2000::/3), excluding the documentation prefix.
        if (first and 0xe0 != 0x20) return false
        if (first == 0x20 && second == 0x01 &&
            (bytes[2].toInt() and 0xff) == 0x0d && (bytes[3].toInt() and 0xff) == 0xb8
        ) return false
        return true
    }
}
