package com.atlasosint.app.core.connector

import java.net.Inet4Address
import java.net.InetAddress
import java.net.URI

/**
 * Rejects URLs that resolve to non-public address space before a connector opens a socket.
 * This is a conservative SSRF guard for user-supplied public-source URLs.
 */
internal object PublicNetworkAddress {
    fun requirePublicHttpUrl(url: String) {
        val uri = URI(url)
        require(uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) {
            "Only HTTP(S) URLs are supported"
        }
        require(!uri.host.isNullOrBlank()) { "URL must contain a host" }
        require(uri.userInfo == null) { "URLs containing user credentials are not allowed" }

        val addresses = InetAddress.getAllByName(uri.host)
        require(addresses.isNotEmpty() && addresses.all(::isPublicAddress)) {
            "Feed host resolves to a non-public or reserved IP address"
        }
    }

    internal fun isPublicAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress ||
            address.isLinkLocalAddress || address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) return false

        val bytes = address.address
        if (address is Inet4Address) {
            val a = bytes[0].toInt() and 0xff
            val b = bytes[1].toInt() and 0xff
            val c = bytes[2].toInt() and 0xff
            return when {
                a == 0 || a == 10 || a == 127 || a >= 224 -> false
                a == 100 && b in 64..127 -> false // shared address space (100.64/10)
                a == 169 && b == 254 -> false
                a == 172 && b in 16..31 -> false
                a == 192 && (b == 168 || (b == 0 && c == 0) || (b == 0 && c == 2)) -> false
                a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100)) -> false
                a == 203 && b == 0 && c == 113 -> false
                else -> true
            }
        }

        // IPv6 unique-local (fc00::/7), including IPv4-mapped addresses handled by the JVM.
        if (bytes.size == 16) {
            val first = bytes[0].toInt() and 0xff
            if ((first and 0xfe) == 0xfc) return false
        }
        return true
    }
}
