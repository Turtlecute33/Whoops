# Whoops design

This file is the single source of truth. Code comments refer to its sections.

## §1 Goal

A rest timer for the gym that uses a WHOOP 5.0 or MG on the wrist:

1. Double tap the strap: the rest starts and the strap vibrates once to confirm.
2. At the end of the rest, the strap vibrates again.
3. The user sets the rest length in the app.

Goals in order: works reliably in the gym, security and privacy, minimal, fast.

Non-goals: health data, history, sets and reps, heart rate, pairing a strap, WHOOP 4.0, a cloud
account, the WHOOP developer API (it is read-only cloud data and has no vibration).

## §2 Behaviour (fixed decisions)

- A double tap or Start begins a rest. A double tap during a rest starts it again from the full
  length. Stop ends the rest with no vibration.
- Start vibration: Tap, Short or Double (default). End vibration: Long (default), Triple or Alarm.
  Each choice plays once when the user picks it.
- Rest length: 15 s to 15 min in steps of 15 s, with presets 1:00, 1:30, 2:00, 3:00, 5:00.
  Default 3:00.
- When the strap is not connected, or a vibration does not reach it (write error, timeout, link
  loss), the phone vibrates with the same rhythm.
- The WHOOP switch turns listening on and off. When it is on, a foreground service runs.
- Portrait only: the home screen does not fit the height of a phone in landscape.

## §3 Strap link

- Whoops uses the pairing that the WHOOP app made on the same phone (research P-07). It looks for a
  paired LE device named "WHOOP…" and calls `connectGatt`. Android shares the connection between
  the apps, so the WHOOP app stays connected. Whoops never scans and never pairs.
- Order on each connection: MTU 517, service discovery, notifications on `fd4b0004` only,
  hello (research P-05), then ready. A setup that is not ready 20 s after the connection starts
  again, so a lost Android callback cannot hold the link at "Connecting…".
- Whoops subscribes only to events. Heart rate and history (other channels) do not wake the app.
- First a direct connection; after a loss a background connection (`autoConnect`), which Android
  completes at low power when the strap is in range again. The background connection starts at once
  after a loss, not after a delay: a delay on the handler waits for the CPU when the phone sleeps.
  Only an error during the setup waits 5 s before the next attempt.
- Android takes one write at a time for each device, from all apps. When the WHOOP app holds the
  strap for more than about 3 s, only that vibration goes to the phone; the link stays.
- An encryption error on the hello: the pairing is not valid for the strap. State "No WHOOP paired".
  No automatic retry for that strap (Android could ask to pair again and again); opening the app
  tries again.
- More than one paired WHOOP: the one that is connected now comes first. A strap with no `fd4b`
  service (a WHOOP 4.0) is skipped, and the next one is tried.
- No strap found: the paired list is read again every 30 s. The Bluetooth app sends the pairing
  broadcast only to exported receivers, so Whoops does not listen to it.

## §4 Frames

`strap/Frame.kt` builds and checks the frame of research P-02. `Assembler` joins fragments
(P-03). Unit tests check the hello frame and a golden haptic frame of another implementation.

## §5 Double tap filter

The strap can send a stored event again during a sync (research P-06). `TapGate`:

- a tap with a strap time counts once (same time = same tap);
- not when it is more than 120 s before Whoops started to listen, or more than 300 s old;
- a strap with no set clock (time before November 2023), or a short event with no time: no time
  check;
- always a pause of 1.5 s between two counted taps. A tap that the pause refuses is still
  recorded, so that its copy in a later sync does not count.

## §6 Timing and power

- The service type is `connectedDevice`. It runs only while the WHOOP switch is on.
- During a rest, a partial wake lock with a timeout (rest + 12 s) keeps the CPU on, so that the end
  comes on time with the screen off. The 12 s tail is longer than the wait for a busy strap (about
  3 s), the 5 s write timeout and the longest pattern together, so a lost end vibration still
  reaches the phone. The end time uses `elapsedRealtime`. Estimate: a 3 min rest
  costs less than 0.1 % of a phone battery.
- Notifications have no buttons. During a rest the notification is a count-down chronometer that
  asks for a Live Update (Android 16 QPR1 and later), so that the countdown shows in the status bar.
- Android needs a notification for the foreground service also when no rest runs, and it shows
  that notification also when the app makes its channel hidden (it raises the channel again). So
  that notification has its own channel, "Listening". The user turns it off in the system
  settings; Settings › Notification › While listening opens that page. Then a notification shows
  only during a rest.

## §7 Security and privacy

- No `INTERNET` permission. Nothing leaves the phone.
- Permissions: `BLUETOOTH_CONNECT`, foreground service (connected device), notifications,
  promoted notifications, wake lock, vibrate. No scan and no location permission.
- Only the launcher activity is exported. The service is not exported and takes no commands; the
  notifications only open the app, with an immutable pending intent.
- `allowBackup="false"` and data extraction rules that exclude all data.
- `memtagMode="sync"`.
- Release logs: no `Log.v/d/i`; warnings carry only status codes and exception class names.
- Writes to the strap: only the hello (command 145) and vibrations (command 19) with tested
  effect values. No other command.

## §8 Dependencies

| Dependency | Reason |
|---|---|
| kotlinx-coroutines-android | `StateFlow` for the state; coroutines in the UI and the service |
| Compose BOM, ui, foundation, material3 | The UI (Material 3 Expressive) |
| activity-compose | `setContent`, permission requests |
| lifecycle-runtime-compose | `collectAsStateWithLifecycle` |
| navigation3 runtime + ui | Two screens with predictive back |
| profileinstaller | Faster first start on sideloaded installs |

No Bluetooth library: the platform GATT API is enough.

## §9 Tests

- Unit tests: frame encoding (published vectors), frame checks, fragment joins, event reading,
  the double tap filter.
- Emulator: UI, permissions, service start and stop, timer, notification. The emulator has no
  WHOOP, so the link stays at "No WHOOP paired".
- Not tested by the developer: anything with a real strap. See `LIVE-TESTS.md`.
