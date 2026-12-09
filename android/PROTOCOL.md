# UtilWatch phone-to-watch protocol

## Recommendation: replace Gadgetbridge

Run the UtilWatch app instead of Gadgetbridge, not next to it.

- **Commands would fire twice.** Both apps would subscribe to the watch's TX characteristic, so one press of play/pause toggles twice and does nothing, and one press of next skips two tracks.
- **Two apps would write song info.** Gadgetbridge's `musicinfo` and the app's would race, so the screen could flicker or show a cover from a different track.
- **The app can cover what Gadgetbridge offered.** It already sends the time, battery and weather. If the watch needs phone notifications, the notification listener the app already runs makes them cheap to add.

To switch, remove the watch from Gadgetbridge, otherwise it keeps reconnecting.

## Transport

| | |
|---|---|
| Roles | Watch is the GATT server and advertiser, phone is the central |
| Advertised name | `UtilWatch` (the app also accepts today's `Bangle.js UtilWatch`) |
| Service | Nordic UART, `6e400001-b5a3-f393-e0a9-e50e24dcca9e` |
| RX (phone to watch) | `6e400002-...`, write with response |
| TX (watch to phone) | `6e400003-...`, notify |

The phone requests an MTU of 247 and splits each line into writes of MTU - 3 bytes (20 bytes if the request fails). It waits for each write's response before sending the next, which is the flow control.

There is no pairing. On every connection the phone first sends a bare `\n`, which ends any half-received line from the last connection, then the current info, cover and state.

## Phone to watch

ASCII lines ending in `\n`, at most 1024 bytes (the limit in `pollPhone`). This is the Gadgetbridge envelope, so the existing line reader and `gbField` keep working.

```
GB({"t":"musicinfo","artist":"Daft Punk","track":"Around the World","dur":429,"source":"com.spotify.music"})
GB({"t":"musicstate","state":"play","position":12})
GB({"t":"musicart","art":atob("...384 base64 characters...")})
GB({"t":"time","local":1793772904})
GB({"t":"battery","level":82})
GB({"t":"weather","temp":"24","kind":"cloud"})
```

| Message | Field | Meaning |
|---|---|---|
| `musicinfo` | `artist`, `track` | At most 64 characters each. Non-ASCII is sent as `\uXXXX`, which `gbField` turns into Latin-1, or `?` above 255 |
| | `dur` | Length in whole seconds, `0` if unknown |
| | `source` | Package name of the active player, such as `com.spotify.music` or `com.google.android.apps.youtube.music`. Other players send their own package name, and patched builds differ (`app.morphe.android.apps.youtube.music`), so match YouTube Music on the `youtube.music` suffix. Sent on connect and whenever the player changes |
| `musicstate` | `state` | `play`, `pause` or `stop` |
| | `position` | Whole seconds at the moment of sending |
| `musicart` | `art` | The cover, or `""` if there is none |
| `time` | `local` | The phone's wall-clock time in seconds: Unix time plus the current timezone offset, so the watch never needs UTC |
| `battery` | `level` | Phone battery, a whole percent from 0 to 100 |
| `weather` | `temp` | Whole degrees Celsius, as a string because it can be negative |
| | `kind` | One of `clear`, `cloud`, `rain`, `snow`, `storm` or `fog` |

**When the watch-face lines are sent:**

- `time`: on connect, every 30 minutes, and when the phone's time or timezone changes.
- `battery`: on connect and when the percentage changes.
- `weather`: on connect and every 30 minutes, even if the reading hasn't changed, so the watch can tell how old it is from when it arrived. The watch hides weather over 3 hours old. With no location permission, location off or no network, the phone sends nothing. A reading over 30 minutes old is never resent on connect.

The 30-minute timer doesn't wake a sleeping phone, so these can arrive late while it's idle.

**Weather source:** [Open-Meteo](https://open-meteo.com), which needs no API key. The phone sends it coordinates rounded to one decimal place (about 10 km), and only while the watch is connected. It stores only those rounded coordinates, and uses them if Android hides the location from the app in the background. WMO codes map to `kind` like this:

| `kind` | WMO codes |
|---|---|
| `clear` | 0, 1 |
| `cloud` | 2, 3 |
| `fog` | 45, 48 |
| `rain` | 51-67, 80-82 |
| `snow` | 71-77, 85, 86 |
| `storm` | 95, 96, 99 |

**Order:** each message stands alone and they can arrive in any order, because a cover can take seconds to load. Until a new `musicart` arrives the watch shows the previous cover. Only the latest unsent line of each type goes out, and a line identical to the last one sent is skipped.

**Nothing playing:** `musicinfo` with empty strings (including `source`) and `dur` 0, an empty `musicart`, and `state` `stop`.

**Progress:** `musicstate` is only sent when the player reports a change, such as play, pause or seek. The watch advances `position` by itself while `state` is `play`, assuming 1x speed.

### Cover format

48x48, 1 bit, 288 bytes, in `u8g2.drawXBM` layout:

- Rows run top to bottom, 6 bytes per row.
- Within a byte, the least significant bit is the leftmost pixel.
- `1` is a lit pixel.

```cpp
gbField(line, "art", art);  // gb.h already decodes atob(); art.size() is 288 or 0
if (art.size() == 288) u8g2.drawXBM(0, 8, 48, 48, (const uint8_t *)art.data());
```

The phone center-crops the art to a square, scales it to 48x48, converts to grey, stretches the contrast and applies Floyd-Steinberg dithering.

## Watch to phone

The same lines `send()` already notifies, in any chunk size. The phone splits on `\n` and ignores surrounding whitespace.

```
{"t":"music","n":"playpause"}
```

`n` is one of `playpause`, `next`, `previous`, `volumeup` or `volumedown`. Anything else is ignored.

Every 30 seconds while connected, the watch also sends its own battery as Bangle.js's status line:

```
{"t":"status","bat":61,"volt":3.852,"chg":0}
```

`bat` is a percent, `volt` the cell in volts, `chg` 1 while charging. The charger lifts the reading, so `bat` and `volt` overstate the cell while `chg` is 1. The app logs each one (`adb logcat -s UtilWatch`) and appends it to a CSV in its own storage, about the last 1-2 days, which is how to measure the watch's drain:

```bash
adb shell run-as com.utilwatch cat files/battery-old.csv files/battery.csv
```

Each line is epoch milliseconds, millivolts, percent, and 1 while charging.

## What the firmware needs

From reading the code, today's `music.ino` should already show title, artist and play state from this app, and its buttons should work, with no changes. This hasn't been run on the watch yet. To finish the planned screen it needs to:

1. Advertise as `UtilWatch` instead of `Bangle.js UtilWatch`.
2. Read `dur` and `position`, which needs a small number parser because `gbField` only reads strings.
3. Store `art` and draw it with `drawXBM`.
4. Read `source` with `gbField` to choose the player logo.
5. Read `time`, `battery` and `weather` for the watch face.
