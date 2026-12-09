package com.utilwatch

import java.io.File

private const val MAX_BYTES = 100_000L  // about a day at one reading every 30 s

/**
 * The watch's battery readings as CSV lines: epoch ms, millivolts, percent, charging (0/1).
 * Keeps the current file and the one before it, so at most 2 x 100 KB, about the last 1-2 days.
 * Read them with: adb shell run-as com.utilwatch cat files/battery-old.csv files/battery.csv
 */
class BatteryLog(private val dir: File) {
    val current get() = File(dir, "battery.csv")
    val previous get() = File(dir, "battery-old.csv")

    fun add(b: WatchBattery, atMs: Long = System.currentTimeMillis()) {
        if (current.length() >= MAX_BYTES) current.renameTo(previous)  // replaces the older file
        current.appendText("$atMs,${b.millivolts},${b.percent},${if (b.charging) 1 else 0}\n")
    }
}
