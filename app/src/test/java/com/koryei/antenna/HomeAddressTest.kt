package com.koryei.antenna

import com.koryei.antenna.net.Lan
import com.koryei.antenna.net.addressAtHome
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeAddressTest {
    private fun at(vararg addresses: String) = addresses.map(InetAddress::getByName)

    @Test
    fun aVpnsAddressIsNeverOfferedToThePhone() {
        val vpn = Lan(vpn = true, atHome = true, active = true, addresses = at("10.8.0.2"))
        val wifi = Lan(vpn = false, atHome = true, active = false, addresses = at("fe80::1", "192.168.1.23"))
        val other = Lan(vpn = false, atHome = false, active = false, addresses = at("10.1.1.1"))

        assertEquals(InetAddress.getByName("192.168.1.23"), addressAtHome(listOf(vpn, other, wifi)))
        assertNull(addressAtHome(listOf(vpn)))
    }
}
