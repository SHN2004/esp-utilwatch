package com.utilwatch

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryLogTest {
    @Test fun appendsLinesThenRotatesPast100Kb() {
        val log = BatteryLog(Files.createTempDirectory("batterylog").toFile())
        log.add(WatchBattery(3852, 61, false), atMs = 1000)
        log.add(WatchBattery(3860, 62, true), atMs = 31000)
        assertEquals("1000,3852,61,0\n31000,3860,62,1\n", log.current.readText())

        repeat(6000) { log.add(WatchBattery(3800, 55, false), atMs = 1_796_833_701_000 + it * 30_000L) }  // about 2 days
        assertTrue("rotated", log.previous.exists())
        assertTrue("both files stay capped", log.previous.length() < 101_000 && log.current.length() < 101_000)
    }
}
