// The lines the watch reads and the cover bitmap format, as described in android/PROTOCOL.md.
// No Android code here, so ProtocolTest can check it on the Mac.
package com.utilwatch

import java.util.Base64
import java.util.Locale
import kotlin.math.roundToInt

const val ART_SIDE = 48
private const val ART_BYTES_PER_ROW = ART_SIDE / 8
private const val MAX_TEXT = 64  // artist and track at 6 bytes a character plus an ASCII source fit the watch's 1024-byte line
private const val MIN_CONTRAST_RANGE = 32  // flatter covers aren't stretched, it would only amplify noise
private val COMMANDS = setOf("playpause", "next", "previous", "volumeup", "volumedown")
private val COMMAND_FIELD = Regex(""""n"\s*:\s*"(\w+)"""")
private val STATUS_TYPE = Regex(""""t"\s*:\s*"status"""")
private fun number(line: String, name: String) = Regex(""""$name"\s*:\s*([0-9.]+)""").find(line)?.groupValues?.get(1)
private val WEATHER_TEMP = Regex(""""temperature_2m"\s*:\s*(-?[0-9.]+)""")
private val WEATHER_CODE = Regex(""""weather_code"\s*:\s*([0-9]+)""")

private fun quote(s: String) = buildString {
    append('"')
    for (c in s.take(MAX_TEXT)) {
        when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c < ' ' || c > '~' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
    }
    append('"')
}

fun musicInfo(artist: String, track: String, durationSec: Long, source: String) =
    """GB({"t":"musicinfo","artist":${quote(artist)},"track":${quote(track)},"dur":$durationSec,"source":${quote(source)}})""" + "\n"

fun musicState(state: String, positionSec: Long) =
    """GB({"t":"musicstate","state":"$state","position":$positionSec})""" + "\n"

fun musicArt(xbm: ByteArray?): String {
    val art = xbm?.let { "atob(\"${Base64.getEncoder().encodeToString(it)}\")" } ?: "\"\""
    return """GB({"t":"musicart","art":$art})""" + "\n"
}

fun timeLine(localSec: Long) = """GB({"t":"time","local":$localSec})""" + "\n"

fun batteryLine(percent: Int) = """GB({"t":"battery","level":$percent})""" + "\n"

fun weatherLine(tempC: Int, kind: String) = """GB({"t":"weather","temp":"$tempC","kind":"$kind"})""" + "\n"

/** Open-Meteo's forecast address. Coordinates are rounded to about 10 km, plenty for weather. */
fun weatherUrl(latitude: Double, longitude: Double) =
    "https://api.open-meteo.com/v1/forecast?latitude=%.1f&longitude=%.1f&current=temperature_2m,weather_code"
        .format(Locale.US, latitude, longitude)

/** What the watch calls a WMO weather code, or null for a code that isn't in the WMO table. */
fun weatherKind(code: Int) = when (code) {
    0, 1 -> "clear"
    2, 3 -> "cloud"
    45, 48 -> "fog"
    in 51..67, in 80..82 -> "rain"
    in 71..77, 85, 86 -> "snow"
    95, 96, 99 -> "storm"
    else -> null
}

/** Whole degrees and kind from an Open-Meteo response, or null if either is missing. */
fun parseWeather(json: String): Pair<Int, String>? {
    // Numbers only, which skips current_units: it repeats these names with strings like "°C".
    val temp = WEATHER_TEMP.find(json)?.groupValues?.get(1)?.toDoubleOrNull() ?: return null
    val code = WEATHER_CODE.find(json)?.groupValues?.get(1)?.toIntOrNull() ?: return null
    return weatherKind(code)?.let { temp.roundToInt() to it }
}

/** The command in a line from the watch, or null if it isn't one we know. */
fun parseCommand(line: String) = COMMAND_FIELD.find(line)?.groupValues?.get(1)?.takeIf { it in COMMANDS }

/** The watch's own battery, from its Bangle.js status line. While charging, the volts read high. */
data class WatchBattery(val millivolts: Int, val percent: Int, val charging: Boolean)

fun parseStatus(line: String): WatchBattery? {
    if (!STATUS_TYPE.containsMatchIn(line)) return null
    val volts = number(line, "volt")?.toDoubleOrNull() ?: return null
    return WatchBattery((volts * 1000).toInt(), number(line, "bat")?.toIntOrNull() ?: 0, number(line, "chg") == "1")
}

fun xbmPixel(xbm: ByteArray, x: Int, y: Int) = xbm[y * ART_BYTES_PER_ROW + x / 8].toInt() shr (x % 8) and 1 == 1

/** Turns 48x48 ARGB pixels into 288 bytes of 1-bit XBM, using Floyd-Steinberg dithering. */
fun ditherToXbm(argb: IntArray): ByteArray {
    val gray = IntArray(argb.size) {
        val p = argb[it]
        ((p shr 16 and 255) * 299 + (p shr 8 and 255) * 587 + (p and 255) * 114) / 1000
    }

    // Stretch contrast, ignoring the darkest and brightest 2% so a few stray pixels don't defeat it.
    // Most covers would otherwise come out mostly dark.
    val sorted = gray.sorted()
    val lo = sorted[sorted.size / 50]
    val hi = sorted[sorted.size - 1 - sorted.size / 50]
    val stretch = hi - lo > MIN_CONTRAST_RANGE
    val g = FloatArray(gray.size) {
        if (stretch) ((gray[it] - lo) * 255f / (hi - lo)).coerceIn(0f, 255f) else gray[it].toFloat()
    }

    val out = ByteArray(ART_BYTES_PER_ROW * ART_SIDE)
    for (y in 0 until ART_SIDE) {
        for (x in 0 until ART_SIDE) {
            val i = y * ART_SIDE + x
            val lit = g[i] >= 128
            if (lit) {
                val at = y * ART_BYTES_PER_ROW + x / 8
                out[at] = (out[at].toInt() or (1 shl (x % 8))).toByte()
            }
            val err = g[i] - if (lit) 255 else 0
            if (x < ART_SIDE - 1) g[i + 1] += err * 7 / 16
            if (y < ART_SIDE - 1) {
                if (x > 0) g[i + ART_SIDE - 1] += err * 3 / 16
                g[i + ART_SIDE] += err * 5 / 16
                if (x < ART_SIDE - 1) g[i + ART_SIDE + 1] += err / 16
            }
        }
    }
    return out
}

/** The bitmap as text, for logcat. */
fun asciiPreview(xbm: ByteArray) = (0 until ART_SIDE).joinToString("\n") { y ->
    (0 until ART_SIDE).joinToString("") { x -> if (xbmPixel(xbm, x, y)) "##" else ".." }
}
