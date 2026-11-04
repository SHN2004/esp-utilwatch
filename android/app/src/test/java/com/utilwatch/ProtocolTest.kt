package com.utilwatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

private const val WHITE = 0xFFFFFFFF.toInt()
private const val BLACK = 0xFF000000.toInt()
private const val PIXELS = ART_SIDE * ART_SIDE

class ProtocolTest {
    @Test fun blackAndWhiteStayPure() {
        assertTrue(ditherToXbm(IntArray(PIXELS) { BLACK }).all { it == 0.toByte() })
        assertTrue(ditherToXbm(IntArray(PIXELS) { WHITE }).all { it == 0xFF.toByte() })
    }

    @Test fun leftmostPixelIsLeastSignificantBit() {
        val xbm = ditherToXbm(IntArray(PIXELS) { if (it % ART_SIDE < 4) WHITE else BLACK })
        assertEquals(288, xbm.size)
        assertEquals(0x0F.toByte(), xbm[0])
        assertEquals(0.toByte(), xbm[1])
        assertEquals(0x0F.toByte(), xbm[6])  // next row
    }

    @Test fun midGreyIsAboutHalfLit() {
        val xbm = ditherToXbm(IntArray(PIXELS) { 0xFF808080.toInt() })
        val lit = xbm.sumOf { Integer.bitCount(it.toInt() and 0xFF) }
        assertTrue("lit=$lit", lit in PIXELS * 45 / 100..PIXELS * 55 / 100)
    }

    @Test fun darkCoverIsStretched() {
        // Dim gradient from 0 to 60: without the stretch nearly every pixel would be off.
        val xbm = ditherToXbm(IntArray(PIXELS) {
            val v = (it % ART_SIDE) * 60 / (ART_SIDE - 1)
            0xFF000000.toInt() or (v shl 16) or (v shl 8) or v
        })
        val lit = xbm.sumOf { Integer.bitCount(it.toInt() and 0xFF) }
        assertTrue("lit=$lit", lit in PIXELS * 40 / 100..PIXELS * 60 / 100)
        assertFalse(xbmPixel(xbm, 0, 24))
        assertTrue(xbmPixel(xbm, ART_SIDE - 1, 24))
    }

    @Test fun textIsEscapedForTheWatch() {
        assertEquals(
            "GB({\"t\":\"musicinfo\",\"artist\":\"A\\\"B\\\\\",\"track\":\"caf\\u00e9\\u000a\",\"dur\":429,\"source\":\"com.spotify.music\"})\n",
            musicInfo("A\"B\\", "café\n", 429, "com.spotify.music"),
        )
    }

    @Test fun worstCaseInfoFitsTheWatchLine() {
        val line = musicInfo("€".repeat(500), "€".repeat(500), 100000, "p".repeat(500))
        assertTrue(line.length <= 1024)
        assertEquals(1, line.count { it == '\n' })
    }

    @Test fun artRoundTripsThroughBase64() {
        val xbm = ByteArray(288) { it.toByte() }
        val line = musicArt(xbm)
        val b64 = line.substringAfter("atob(\"").substringBefore('"')
        assertEquals(384, b64.length)
        assertEquals(xbm.toList(), Base64.getDecoder().decode(b64).toList())
        assertTrue(line.length <= 1024)
        assertEquals("GB({\"t\":\"musicart\",\"art\":\"\"})\n", musicArt(null))
    }

    @Test fun onlyKnownCommandsAreAccepted() {
        assertEquals("playpause", parseCommand("{\"t\":\"music\",\"n\":\"playpause\"}\r"))
        assertEquals("volumedown", parseCommand("{\"t\":\"music\",\"n\":\"volumedown\"}"))
        assertNull(parseCommand("{\"t\":\"music\",\"n\":\"reboot\"}"))
        assertNull(parseCommand("garbage"))
    }
}
