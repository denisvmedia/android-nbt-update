package dev.nbtupdate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualWifiTest {
    private val once = ManualWifi(password = " personal password ")
    private val known = once.copy(rememberNetwork = true, ssid = "BMW Example", key = "12345678")
    private val saved = known.login()!!.copy(ssid = "BMW Other", password = "previous")

    @Test fun joinedNetworkNeedsNoWifiPassword() {
        val login = once.login()!!
        assertTrue(login.joinedOnly)
        assertFalse(login.network.requestOnly)
        assertEquals(Target("192.168.105.1", 8000, " personal password ", "admin"), login.target)
        assertEquals(login, known.copy(rememberNetwork = false).login())
        assertNull(ManualWifi().login())
        assertNull(once.copy(user = " ").login())
        assertNull(once.copy(password = "  ").login())
    }

    @Test fun rememberedWifiRequiresTheSelectedNetworkAndKeepsOlderProfilesCompatible() {
        val manual = known.login()!!
        assertTrue(manual.network.requestOnly)
        assertTrue(WifiAccess.from(manual.json()).manual)
        val previous = manual.json().apply { remove("manual") }
        val original = WifiAccess.from(previous)
        assertFalse(original.manual)
        assertFalse(original.network.requestOnly)
        assertEquals(manual.target, original.target)
    }

    @Test fun rejectsInvalidNetworksAndPortsBeforeAskingAndroid() {
        for (port in listOf("", "0", "65536", "abc", "-1")) assertNull(known.copy(port = port).login())
        for (ssid in listOf("", " ", "a\u0000b", "я".repeat(17))) assertNull(known.copy(ssid = ssid).login())
        for (key in listOf("", "1234567", "a".repeat(64), "passwörd", "pass\nword")) assertNull(known.copy(key = key).login())
        assertNotNull(known.copy(ssid = "я".repeat(16), key = "x".repeat(63), port = "65535").login())
    }

    @Test fun oneTimeLoginKeepsSavedCarAndCableSettings() {
        val initial = Ui(access = saved, cable = Target(port = 22), link = Link.Address("169.254.1.1"))
        val manual = initial.tryWifi(once.login()!!)
        assertEquals(Link.Joining, manual.link)
        assertEquals(Road.Wifi, manual.road)
        assertEquals(once.login()!!.target, manual.target)
        assertSame(manual, manual.verifiedWifi())
        assertEquals(saved, manual.access)
        assertEquals(initial.target, manual.copy(road = Road.Cable, pendingWifi = null).target)
    }

    @Test fun saveOnlyAfterSuccessfulLoginAndKeepLinkOnPasswordRetry() {
        val login = known.copy(user = " owner ", port = "8123").login()!!
        val first = Ui(access = saved).tryWifi(login).copy(link = Link.Address("192.168.105.10"))
        assertEquals(saved, first.access)
        assertEquals("owner", first.target.user)
        assertEquals(8123, first.target.port)
        val corrected = login.copy(password = "corrected")
        val second = first.tryWifi(corrected)
        assertEquals(first.link, second.link)
        assertEquals(saved, second.access)
        val accepted = second.verifiedWifi()
        assertNull(accepted.pendingWifi)
        assertEquals(corrected, accepted.access)
        assertEquals(corrected, WifiAccess.from(accepted.access!!.json()))
        assertEquals(corrected.target, accepted.target)
        assertEquals(Link.Joining, second.tryWifi(once.login()!!).link)
    }
}
