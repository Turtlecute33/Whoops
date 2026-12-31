<div align="center">

<img src="docs/logo.svg" width="96" alt="Whoops logo">

# Whoops

**Open-source gym rest timer for Android and the WHOOP 5.0 or MG.**<br>
Double tap the strap to start the rest. The strap vibrates when the rest ends. No account, no
internet, no Google Play Services.

[![Android 15+](https://img.shields.io/badge/Android-15%2B-3DDC84?logo=android&logoColor=white)](#build)
[![GrapheneOS](https://img.shields.io/badge/GrapheneOS-ready-4338CA)](#security)
[![Release](https://img.shields.io/github/v/release/Turtlecute33/Whoops?include_prereleases&color=4338CA)](https://github.com/Turtlecute33/Whoops/releases)
[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue)](LICENSE)

<img src="docs/banner.png" width="100%" alt="Whoops for Android: the choice of the end vibration, a rest with 1:24 left, and the home screen in dark mode">

[Download](#download) · [How it works](#how-it-works) · [Requirements](#requirements) ·
[Features](#features) · [Security](#security) · [Privacy](#privacy)

</div>

## Why Whoops

Between two sets you want to rest for a fixed time, without looking at your phone. The WHOOP strap
is already on your wrist, it feels a double tap, and it can vibrate. So I made Whoops, a timer that
uses the strap as its remote control and its alarm. Whoops is:

- **Hands-free**: the phone stays in your pocket or your bag, with the screen off.
- **Offline**: the app has no `INTERNET` permission, so it cannot connect to any server.
- **Careful with the strap**: it sends only vibrations and the connection hello. It reads no health
  data.

## How it works

1. **Finish the set and double tap the strap**, the same tap that stops a WHOOP alarm.
2. **The strap vibrates to confirm.** The rest has started.
3. **The strap vibrates again when the rest ends.** Start the next set.

Whoops connects to the strap over Bluetooth, next to the WHOOP app. The WHOOP app stays connected
and keeps its data.

## Requirements

- A WHOOP 5.0 or WHOOP MG. A WHOOP 4.0 uses a different protocol and does not work.
- The WHOOP app, connected to the strap on the same phone. Whoops uses that connection and never
  pairs by itself.
- Android 15 or later with Bluetooth LE.

WHOOP has no public interface for taps and vibrations. Whoops uses the Bluetooth protocol that other
open-source projects [documented](docs/research/protocol.md). A firmware update of the strap can
change that protocol; then Whoops needs an update too.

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
  bar on Android 16 QPR1 and later.
- **Finds the strap that the WHOOP app uses**, also when it is not in the Bluetooth settings of the
  phone, or when it has another name. After you go out of range and come back, it connects again.
- **Material 3 Expressive**: your wallpaper colours, light and dark.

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

- **No connections**: without the `INTERNET` permission, there is no host to list.
- **No health data**: Whoops listens only to strap events (the double tap and the start of an
  alarm), not to heart rate or history.
- **No analytics**, no crash reporting, no Google Play Services, no third-party SDKs, no account.
- **No backups**: the settings stay in the private storage of the app, out of cloud backup and
  device transfer.

## Download

<a href="https://fonte.turtlecute.org/add/#https://github.com/Turtlecute33/Whoops"><img src="https://fonte.turtlecute.org/badge/get-it-on-fonte.svg" alt="Get Whoops on Fonte" height="80"></a>

[Fonte](https://github.com/Turtlecute33/Fonte) installs Whoops from this repository and keeps it up
to date. You can also get the APK from [Releases](https://github.com/Turtlecute33/Whoops/releases)
or from [Zapstore](https://zapstore.dev/apps/app.whoops).
Report problems in [Issues](https://github.com/Turtlecute33/Whoops/issues).

Before you install, check the signing certificate. Its SHA-256 fingerprint is:

```text
ebc3053c95f2d7b5999c3cc51e5d788c80b49e693a3297114a547e63bfbe4d69
```

Compare it with the output of `apksigner verify --print-certs <file>.apk`, or use AppVerifier.
Do not install an APK with a different certificate.

At the first start:

1. Turn on the WHOOP switch. Allow "Nearby devices" and notifications when Android asks.
2. When the strap connects for the first time, allow Whoops to access the WHOOP. With that link,
   Android keeps Whoops running near the strap.

Whoops listens to the strap only while the switch is on. If a double tap does nothing after a
restart of the phone, open Whoops once.

## Build

Requirements: JDK 21 and the Android SDK with platform 37.2.

```sh
JAVA_HOME=/opt/homebrew/opt/openjdk@21 ./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Release builds are signed with the key that `scripts/make-release-key.sh` makes; without it,
`assembleRelease` makes an unsigned APK. The release APK is about 1.8 MB (estimate). The internals,
the project layout and the tests are in [docs/development.md](docs/development.md).

## License

Whoops is free software under the [GNU General Public License v3.0](LICENSE). It is a clean-room
implementation of the protocol facts. It uses AndroidX, Jetpack Compose and Kotlin coroutines
(Apache-2.0), and Material Symbols icons (Apache-2.0).

---

<sub>Whoops is an independent project. It is not affiliated with, endorsed by or connected to
WHOOP, Inc. "WHOOP" is a trademark of its owner, used here only to name the device that Whoops
works with. More open-source apps by Turtlecute:
<a href="https://apps.turtlecute.org">apps.turtlecute.org</a>.</sub>
