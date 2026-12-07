package com.gray.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPickerTest {
    @Test
    fun stutterNeedsEnoughDropsInsideTheWindow() {
        val meter = StutterMeter(windowMs = 10_000, threshold = 24)
        assertFalse(meter.add(10, 0))
        assertFalse(meter.add(10, 5_000))
        assertTrue(meter.add(5, 9_000))
    }

    @Test
    fun oldDropsExpire() {
        val meter = StutterMeter(windowMs = 10_000, threshold = 24)
        assertFalse(meter.add(20, 0))
        assertFalse(meter.add(10, 20_000))
    }

    @Test
    fun typeKeyGroupsByContainerAndCodecs() {
        assertEquals("mkv|video/hevc|audio/vnd.dts", Probe("video/hevc", "audio/vnd.dts", 1920, 1080, "mkv").typeKey)
        assertEquals("wmv|-|-", Probe(null, null, 0, 0, "wmv").typeKey)
    }
}
