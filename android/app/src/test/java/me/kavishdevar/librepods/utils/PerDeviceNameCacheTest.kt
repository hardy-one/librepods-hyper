package me.kavishdevar.librepods.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerDeviceNameCacheTest {
    private val macA = "AA:AA:AA:AA:AA:01"
    private val macB = "BB:BB:BB:BB:BB:02"

    @Test
    fun switchingToSecondDeviceImmediatelySwitchesItsNameAndClearsForeignModel() {
        val cache = PerDeviceNameCache()
        val (firstName, changedA) = cache.onDeviceConnected(macA, "小林的 AirPods", "")
        assertEquals("小林的 AirPods", firstName)
        assertTrue(changedA)
        assertTrue(cache.onDeviceInformation(macA, "AirPods Pro 3-甲", "A3063", "SN1"))

        // Switch to a brand-new second AirPods: must not reuse macA's name.
        val (secondName, changedB, secondModel) = cache.onDeviceConnected(macB, "耳机二", "A3063")
        assertTrue(changedB)
        assertEquals("耳机二", secondName)
        assertEquals("", secondModel)

        // Late 0x1D from device A after switch is ignored.
        assertFalse(cache.onDeviceInformation(macA, "旧耳机名字", "A3063", "SN1"))
        assertEquals("耳机二", cache.onDeviceConnected(macB, "耳机二", "A3063").first)
    }

    @Test
    fun revisitingFirstDeviceUsesItsCachedCustomNameBefore0x1DArrives() {
        val cache = PerDeviceNameCache()
        cache.onDeviceConnected(macA, "BT-甲", "")
        cache.onDeviceInformation(macA, "AirPods Pro 3-甲", "A3063", "SN1")
        cache.onDeviceConnected(macB, "BT-乙", "")
        cache.onDeviceInformation(macB, "AirPods Pro 2-乙", "A2698", "SN2")

        val (revisitName, _, revisitModel) = cache.onDeviceConnected(macA, "BT-甲", "A2698")
        assertEquals("AirPods Pro 3-甲", revisitName)
        assertEquals("A3063", revisitModel)
    }

    @Test
    fun jsonRoundTripPreservesEntriesAndSkipsMalformedData() {
        val cache = PerDeviceNameCache()
        cache.onDeviceConnected(macA, "BT-甲", "")
        cache.onDeviceInformation(macA, "耳机甲", "A3063", "SN1")
        val restored = PerDeviceNameCache.fromJson(cache.toJson())
        assertEquals("耳机甲", restored.onDeviceConnected(macA, "BT-甲").first)

        assertEquals("BT-乙", PerDeviceNameCache.fromJson("not-json").onDeviceConnected(macB, "BT-乙").first)
        assertEquals("BT-乙", PerDeviceNameCache.fromJson(null).onDeviceConnected(macB, "BT-乙").first)
    }

    @Test
    fun renameAppliesOnlyToActiveDevice() {
        val cache = PerDeviceNameCache()
        assertFalse(cache.onRenamed("新名字")) // no activeMac yet
        cache.onDeviceConnected(macA, "BT-甲", "")
        assertTrue(cache.onRenamed("甲-改名"))
        cache.clearSession()
        assertFalse(cache.onRenamed("新名字2"))
        cache.onDeviceConnected(macB, "BT-乙", "")
        assertTrue(cache.onRenamed("新名字"))
        assertEquals("新名字", cache.onDeviceConnected(macB, "BT-乙").first)
    }
}
