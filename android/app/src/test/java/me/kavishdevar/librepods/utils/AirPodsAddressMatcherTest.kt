package me.kavishdevar.librepods.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AirPodsAddressMatcherTest {
    private val savedMac = "AA:AA:AA:AA:AA:01"
    private val otherMac = "BB:BB:BB:BB:BB:02"

    @Test
    fun savedMacMatchesOnlyExactAddressNotOtherAirPodsByName() {
        assertTrue(
            AirPodsAddressMatcher.looksLikeAirPods(
                savedMac.lowercase(), "随机蓝牙名", null, null, savedMac
            )
        )
        assertFalse(
            AirPodsAddressMatcher.looksLikeAirPods(
                otherMac, "AirPods Pro", "AirPods Pro", null, savedMac
            )
        )
    }

    @Test
    fun nameFallbackOnlyAppliesWhenNoSavedAddressExists() {
        assertTrue(
            AirPodsAddressMatcher.looksLikeAirPods(
                otherMac, "我的 AirPods", null, null, ""
            )
        )
        assertTrue(
            AirPodsAddressMatcher.looksLikeAirPods(
                otherMac, "BT", "AirPods Max", null, "   "
            )
        )
        assertFalse(
            AirPodsAddressMatcher.looksLikeAirPods(
                otherMac, "Xiaomi Buds", null, null, ""
            )
        )
    }

    @Test
    fun confirmedXiaomiBatteryAddressAlwaysMatches() {
        assertTrue(
            AirPodsAddressMatcher.looksLikeAirPods(
                savedMac.lowercase(), "其他名字", null, savedMac, otherMac
            )
        )
    }
}
