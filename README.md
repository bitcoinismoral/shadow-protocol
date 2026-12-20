# Shadow Protocol

**Blackout engaged — corp net severed.**

A one-tap "go dark" switch for Wear OS watches. Tap **GO DARK** and the watch cuts its radios. A neon grid collapses into black with glitch tears and a SIGNAL LOST overlay. A sentinel then watches for any radio that comes back on without you.

No internet permission. No accounts. Nothing leaves the watch.

## What it does

| | GO DARK | RECONNECT |
|---|---|---|
| Bluetooth | off | restored if it was on |
| Wi-Fi | off, plus Wear OS's "Wi-Fi mediator" (which otherwise switches Wi-Fi back on when the phone link drops) | restored, mediator back to its previous setting |
| Location (GPS / network) | off | restored to its previous mode |
| Background Wi-Fi / BLE scanning | off | stays off |
| Mobile data | off (best effort) | – |
| Cellular radio, NFC | **monitored only**: Android doesn't let apps switch these | – |

**Sentinel:** while blackout is engaged, a foreground service watches every radio. If one reactivates without you, the watch buzzes and posts `⚠ BREACH: WIFI`. With **AUTO-SEVER** on, it kills the radio again. Blackout survives a reboot.

## Night blackout

Goes dark every night at **23:00** and reconnects at **07:00**. Overnight breaches are severed silently (no buzz). If anything tried to come back, a quiet note in the morning says how many times. Tap **RECONNECT** during the night and it stays connected until the next night. A blackout you started yourself with GO DARK is never undone by the morning reconnect.

## Store mode

Tap **STORE MODE** before walking into a shop: the watch goes dark for **2 hours** so in-store Bluetooth and Wi-Fi beacons have nothing to track, then reconnects by itself. It can't jam or block anyone else's radios (that's illegal); it only silences your own.

## What it does *not* do

* It can't stop other devices from scanning. It stops **your watch** from emitting Bluetooth advertisements, Wi-Fi probe requests and location fixes.
* It only covers the watch. A phone in your pocket with its radios on still places you.
* Steps and heart rate from other apps keep recording on the watch and sync when you reconnect.

## Install

Needs developer mode and adb over Wi-Fi once:

```sh
adb install ShadowProtocol.apk
# lets it switch location and background-scanning settings
adb shell pm grant app.shadowprotocol android.permission.WRITE_SECURE_SETTINGS
```

Without that grant, Bluetooth and Wi-Fi still go dark, but GPS and scanning can't be switched.

Tip: Settings → Advanced features → Customize keys → Double press → Shadow Protocol.

## Build

Android Gradle Plugin 8.2, JDK 17:

```sh
gradle assembleRelease
```

`targetSdk` is deliberately **28**: Android only lets apps targeting 28 or lower switch Bluetooth and Wi-Fi off themselves. The release build is signed only if a signing key is present outside the repo (see `app/build.gradle.kts`). Otherwise it comes out unsigned.

Tested on Wear OS 5 (Android 13).
