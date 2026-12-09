# UtilWatch Android app

Sends the current song, progress and a 48x48 cover to the watch over Bluetooth LE, along with the time, phone battery and weather, and takes play, skip and volume commands back. It works with any player that publishes a media session, including Spotify and YouTube Music. The wire format is in [PROTOCOL.md](PROTOCOL.md).

Needs Android 12 or newer. It replaces Gadgetbridge, so remove the watch from Gadgetbridge first.

## Build

Needs a JDK (built with 27) and the Android SDK with platform 36 and build-tools 36.1.0.

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=$HOME/Library/Android/sdk
```

```bash
./gradlew test assembleDebug
```

The APK is `app/build/outputs/apk/debug/app-debug.apk`.

## Install

With USB debugging on:

```bash
$ANDROID_HOME/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
```

1. Open UtilWatch and allow Nearby devices, and approximate location if you want the weather. The app sends rounded coordinates to Open-Meteo to get it.
2. Tap **Grant notification access** and turn on UtilWatch. If the switch is greyed out, go to the app's App info, open the ⋮ menu and choose **Allow restricted settings**.
3. Tap **Pair watch** with the watch switched on and pick it in Android's dialog. From then on Android wakes the app whenever the watch comes into range, so it reconnects by itself, even after the app was closed.
4. Play something. The app shows the title, artist, position and dithered cover.

## See what it's doing

```bash
$ANDROID_HOME/platform-tools/adb logcat -s UtilWatch
```

This logs each song change, where the cover came from, the cover as `#` and `.` characters, each line sent, and each command received.

For a different or reflashed watch whose address changed, tap **Pair again**.
