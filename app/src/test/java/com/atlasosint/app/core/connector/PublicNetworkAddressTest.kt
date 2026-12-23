package com.atlasosint.app.core.connector

import java.net.InetAddress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicNetworkAddressTest {
    @Test
    fun rejectsPrivateAndSpecialIpv4Ranges() {
        listOf(
            "0.1.2.3", "10.0.0.1", "100.64.0.1", "127.0.0.1",
            "169.254.1.1", "172.16.0.1", "192.168.1.1",
            "192.0.2.1", "198.18.0.1", "203.0.113.1", "224.0.0.1"
        ).forEach { assertFalse("$it must be rejected", PublicNetworkAddress.isPublicAddress(InetAddress.getByName(it))) }
    }

    @Test
    fun acceptsPublicIpv4Address() {
        assertTrue(PublicNetworkAddress.isPublicAddress(InetAddress.getByName("1.1.1.1")))
    }

    @Test
    fun rejectsIpv6LoopbackAndUniqueLocal() {
        listOf("::1", "fc00::1", "fd12:3456::1", "fe80::1").forEach {
            assertFalse("$it must be rejected", PublicNetworkAddress.isPublicAddress(InetAddress.getByName(it)))
        }
    }

    @Test
    fun acceptsPublicIpv6Address() {
        assertTrue(PublicNetworkAddress.isPublicAddress(InetAddress.getByName("2606:4700:4700::1111")))
    }
}
