<div align="center">

<img src="docs/logo.svg" width="96" alt="Whoops logo">

# Whoops

**Open-source gym rest timer for your WHOOP 5.0 or MG.**<br>
Double tap the strap to start the rest. The strap vibrates when the rest ends. No account, no
internet, no Google Play Services.

[![Android 15+](https://img.shields.io/badge/Android-15%2B-3DDC84?logo=android&logoColor=white)](#build)
[![GrapheneOS](https://img.shields.io/badge/GrapheneOS-ready-4338CA)](#security)
[![Release](https://img.shields.io/github/v/release/Turtlecute33/Whoops?include_prereleases&color=4338CA)](https://github.com/Turtlecute33/Whoops/releases)
[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue)](LICENSE)

<img src="docs/banner.png" width="100%" alt="Whoops for Android: the choice of the end vibration, a rest with 1:24 left, and the home screen in dark mode">

</div>

## About

Between two sets you want to rest for a fixed time, without looking at your phone. Whoops uses the
WHOOP strap on your wrist as the remote control and the alarm:

1. Finish the set and double tap the strap (the same tap that stops a WHOOP alarm).
2. The strap vibrates to confirm: the rest has started.
3. When the rest ends, the strap vibrates again. Start the next set.

Whoops connects to the strap over Bluetooth, next to the WHOOP app. The WHOOP app stays connected
and keeps its data.

WHOOP has no public interface for taps and vibrations. Whoops uses the Bluetooth protocol that
other open-source projects documented (see [`docs/research/protocol.md`](docs/research/protocol.md)).
A firmware update of the strap can change that protocol; then Whoops needs an update too.

## Features

- **Double tap to start.** A double tap during a rest starts it again from the full length. The
  double tap that stops a WHOOP alarm does not start a rest.
- **Double double tap**: an option for fewer false starts. A rest starts only after two double
  taps in 3 s.
- **Rest length**: 15 s to 15 min in steps of 15 s, and the presets 1:00, 1:30, 2:00, 3:00 and 5:00.
- **Vibrations that you choose**: Tap, Short or Double at the start; Long, Triple or Alarm at the
  end. Each choice plays once on the strap when you pick it.
- **Phone fallback**: when the strap is not connected, or a vibration does not reach it, the phone
  vibrates.
- **A notification only during a rest**: the countdown, also as a Live Update chip in the status
  bar on Android 16 QPR1 and later. It goes away when the rest ends. While Whoops waits for a tap,
  there is no notification: Android keeps Whoops running near the strap that you linked to it.
- **Works with the screen off.** The end comes on time with the phone in a pocket or a bag.
- **Finds the strap that the WHOOP app uses**, also when it is not in the Bluetooth settings of the
  phone, or when it has another name.
- **Comes back by itself**: when you go out of range and come back, Whoops connects again with no
  action from you.
- **Material 3 Expressive**: your wallpaper colours, light and dark.

## Requirements

- A WHOOP 5.0 or WHOOP MG. A WHOOP 4.0 uses a different protocol and does not work.
- The WHOOP app, connected to the strap on the same phone. Whoops uses that connection and never
  pairs by itself.
- Android 15 or later with Bluetooth LE.

## Security

- **Two commands only.** Whoops writes to the strap only the connection hello and vibrations with
  tested values. It never sends other commands (no settings, no data, no firmware).
- **No scan, no location.** Whoops finds the strap in the lists of paired and connected devices. The
  only Bluetooth permission is "Nearby devices" (`BLUETOOTH_CONNECT`). When no device there has a
  WHOOP name, Whoops reads the service list of the other connected Bluetooth LE devices to find the
  strap. It writes nothing to them.
- **Only the launcher screen is exported.** The services are internal and take no commands; the
  notification has no buttons.
- **Memory tagging** (MTE) in sync mode on phones that have it, such as Pixel 8 and later.

## Privacy

- No `INTERNET` permission: Whoops cannot connect to any server.
- No analytics, no crash reporting, no Google Play Services, no third-party SDKs, no account.
- Whoops reads no health data. It listens only to strap events (the double tap and the start of
  an alarm), not to heart rate or history.
- Settings stay in the app's private storage, out of cloud backup and device transfer.

## Download

Get the APK from [Releases](https://github.com/Turtlecute33/Whoops/releases).
Report problems in [Issues](https://github.com/Turtlecute33/Whoops/issues).

Before you install, check the signing certificate. Its SHA-256 fingerprint is:

```text
ebc3053c95f2d7b5999c3cc51e5d788c80b49e693a3297114a547e63bfbe4d69
```

Compare it with the output of `apksigner verify --print-certs <file>.apk`, or use AppVerifier.
Do not install an APK with a different certificate.

After the first start, turn on the WHOOP switch and allow "Nearby devices" and notifications when
Android asks. When the strap connects for the first time, Android asks one more time: allow Whoops
to access the WHOOP. With that link, Android keeps Whoops running near the strap. Whoops listens to
the strap only while the switch is on. If a double tap does nothing after a restart of the phone, open
Whoops once.

## Build

Requirements: JDK 21 and the Android SDK with platform 37.2.

```sh
JAVA_HOME=/opt/homebrew/opt/openjdk@21 ./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Release builds are signed with the key that `scripts/make-release-key.sh` makes; without it,
`assembleRelease` makes an unsigned APK. The release APK is about 1.8 MB.

<details>
<summary><b>How it works</b></summary>

- Whoops looks for the WHOOP among the Bluetooth LE devices that are paired with the phone or that an
  app has connected, and connects to it. Android shares the connection between apps, so the WHOOP app
  stays connected.
- On each connection: a large MTU, service discovery, notifications on the events channel, then
  the client hello.
- A double tap arrives as event 14. The strap can send stored events again during a sync, so each
  tap counts once, by its strap time.
- A vibration is command 19 with a pattern of tested effect values.
- The strap is a companion device of Whoops. Android keeps Whoops running while the strap is
  connected or near, so Whoops needs no service and no notification while it waits.
- During a rest, a foreground service shows the countdown, and a wake lock with a timeout keeps the
  CPU on, so that the end comes on time.
- After a link loss, Android completes a background connection when the strap is in range again.

The protocol facts and their sources are in [`docs/research/protocol.md`](docs/research/protocol.md).
The code is a clean-room implementation of these facts.

</details>

<details>
<summary><b>Project layout</b></summary>

- `app/src/main/kotlin/app/whoops/strap`: frame encoding and checks, vibration patterns, the
  Bluetooth link and the companion device link.
- `app/src/main/kotlin/app/whoops/rest`: the rest timer, the double tap filter and the countdown
  service.
- `app/src/main/kotlin/app/whoops/data`: settings.
- `app/src/main/kotlin/app/whoops/ui`: theme, shared components, navigation and screens.

</details>

<details>
<summary><b>Validation</b></summary>

Run the JVM tests, lint and the two builds:

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
```

The JVM tests check the frames against the published hello frame and a golden vibration frame of
another implementation, the frame checks, the join of split frames, the event reader and the double
tap filter.

On an Android 17 emulator (no strap), these steps were tested: permissions, Bluetooth off and on,
the rest timer with the screen off (the end came after 15.02 s for a 0:15 rest, an estimate from
one run), the phone fallback vibration, the notification countdown and its Live Update, no
notification before and after a rest, settings, and turning off. With a simulated strap presence:
Android keeps Whoops running with the app closed, starts it again after a process kill, and a rest
that starts in the background shows its countdown.

Tests with a real strap: [`docs/LIVE-TESTS.md`](docs/LIVE-TESTS.md).

</details>

## License

Whoops is free software under the [GNU General Public License v3.0](LICENSE). It uses AndroidX,
Jetpack Compose and Kotlin coroutines (Apache-2.0), and Material Symbols icons (Apache-2.0).

---

<sub>Whoops is an independent project. It is not affiliated with, endorsed by or connected to
WHOOP, Inc. "WHOOP" is a trademark of its owner, used here only to name the device that Whoops
works with.</sub>
