package com.utilwatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import java.util.Locale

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

    @Test fun watchFaceLinesMatchTheAgreedFormat() {
        assertEquals("GB({\"t\":\"time\",\"local\":1793772904})\n", timeLine(1793772904))
        assertEquals("GB({\"t\":\"battery\",\"level\":82})\n", batteryLine(82))
        assertEquals("GB({\"t\":\"weather\",\"temp\":\"24\",\"kind\":\"cloud\"})\n", weatherLine(24, "cloud"))
        assertEquals("GB({\"t\":\"weather\",\"temp\":\"-3\",\"kind\":\"snow\"})\n", weatherLine(-3, "snow"))
    }

    @Test fun everyWmoCodeMapsToAWatchKind() {
        val expected = mapOf(
            "clear" to listOf(0, 1),
            "cloud" to listOf(2, 3),
            "fog" to listOf(45, 48),
            "rain" to listOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82),
            "snow" to listOf(71, 73, 75, 77, 85, 86),
            "storm" to listOf(95, 96, 99),
        )
        for ((kind, codes) in expected) for (code in codes) assertEquals("code $code", kind, weatherKind(code))
        assertNull(weatherKind(4))
        assertNull(weatherKind(100))
    }

    @Test fun weatherIsParsedFromCurrentNotUnits() {
        val json = """{"current_units":{"time":"iso8601","temperature_2m":"°C","weather_code":"wmo code"},""" +
            """"current":{"time":"2026-11-04T12:00","interval":900,"temperature_2m":-3.6,"weather_code":71}}"""
        assertEquals(-4 to "snow", parseWeather(json))
        assertEquals(0 to "clear", parseWeather("""{"current":{"temperature_2m":-0.4,"weather_code":0}}"""))
        assertNull(parseWeather("""{"error":true,"reason":"bad"}"""))
        assertNull(parseWeather("""{"current":{"temperature_2m":20.0,"weather_code":4}}"""))
    }

    @Test fun weatherUrlRoundsCoordinatesWhateverTheLocale() {
        val saved = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)  // uses a decimal comma
        try {
            val url = weatherUrl(12.3456, -76.5432)
            assertTrue(url, url.contains("latitude=12.3&longitude=-76.5&"))
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test fun onlyKnownCommandsAreAccepted() {
        assertEquals("playpause", parseCommand("{\"t\":\"music\",\"n\":\"playpause\"}\r"))
        assertEquals("volumedown", parseCommand("{\"t\":\"music\",\"n\":\"volumedown\"}"))
        assertNull(parseCommand("{\"t\":\"music\",\"n\":\"reboot\"}"))
        assertNull(parseCommand("garbage"))
    }

    @Test fun watchStatusIsParsed() {
        assertEquals(WatchBattery(3852, 61, false), parseStatus("{\"t\":\"status\",\"bat\":61,\"volt\":3.852,\"chg\":0}\r"))
        assertEquals(true, parseStatus("{\"t\":\"status\",\"bat\":20,\"volt\":3.522,\"chg\":1}")?.charging)
        assertNull(parseStatus("{\"t\":\"music\",\"n\":\"next\"}"))
        assertNull(parseCommand("{\"t\":\"status\",\"bat\":61,\"volt\":3.852,\"chg\":0}"))
    }
}
