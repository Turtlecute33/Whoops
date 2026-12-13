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
  length, but not in the first 5 s (§5). Stop ends the rest with no vibration.
- The double tap that stops an alarm of the strap does not begin a rest (§5).
- Settings › Double double tap (off by default): a rest begins only after two double taps in 3 s
  (§5). The strap can see a double tap in a bump, and two in 3 s are much less likely.
- Start vibration: Tap, Short or Double (default). End vibration: Long (default), Triple or Alarm.
  Each choice plays once when the user picks it.
- Rest length: 15 s to 15 min in steps of 15 s, with presets 1:00, 1:30, 2:00, 3:00, 5:00.
  Default 3:00.
- When the strap is not connected, or a vibration does not reach it (write error, timeout, link
  loss), the phone vibrates with the same rhythm.
- The WHOOP switch turns listening on and off. While it is on, Android keeps Whoops running near the
  strap (§6). There is a notification only during a rest: the countdown. It goes away at the end of
  the rest.
- Portrait only: the home screen does not fit the height of a phone in landscape.

## §3 Strap link

- Whoops uses the pairing that the WHOOP app made on the same phone (research P-07). It looks for a
  paired LE device named "WHOOP…" and calls `connectGatt`. Android shares the connection between
  the apps, so the WHOOP app stays connected. Whoops never scans and never pairs.
- Order on each connection: MTU 517, service discovery, notifications on `fd4b0004` only,
  hello (research P-05), then ready. A setup that is not ready 20 s after the connection starts
  again, so a lost Android callback cannot hold the link at "Connecting…".
- Whoops subscribes only to events, and reads only the double tap and the start of an alarm. Heart
  rate and history (other channels) do not wake the app.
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
- always a pause of 5 s after a counted tap and after each vibration that Whoops asks for (Start
  in the app, the end of a rest, a preview). So one trigger gives one start vibration: a second
  event of the same tap, or a tap that the strap reads in its own vibration, does not start the
  rest again. The pause is longer than the wait for a busy strap (about 2 s), the longest pattern
  and the delay of an event together. A tap that the pause refuses is still recorded, so that its
  copy in a later sync does not count;
- no tap counts for 300 s after an alarm event of the strap (events 57 and 58, research P-06): a
  double tap also stops the alarm, and an alarm rings for 255 s at most. The time of the alarm is
  its strap time, so a stored alarm that the strap sends again later stops no tap of this moment.
  The rule covers the full time, not only the first tap, because the user can tap more than one
  time to stop an alarm;
- with Double double tap on: a tap that passes all the rules above only arms the filter. The next
  tap that passes them in 3 s counts. The first tap gets no vibration, because a vibration starts
  the pause and the pause stops the second tap. A tap after 3 s is a new first tap. A vibration
  clears the first tap. The same event two times (same strap time) is still one tap;
- each alarm event writes one warning to the log with its age;
- each tap event writes one warning to the log: its age (phone clock minus strap time, in seconds)
  and whether it counted. So `adb logcat` shows a second event, and tells a tap of this moment
  from a stored tap that the strap sends again.

## §6 Timing and power

- With the switch on and no rest, Whoops has no service of its own and no notification. Android
  keeps the process running: the strap is a companion device of Whoops (`CompanionDeviceManager`),
  and Whoops asks Android to observe its presence. While the strap is connected or near, Android
  binds `strap/Presence`, a `CompanionDeviceService` with no code. A bound process is not cached
  and not frozen, so each double tap reaches it. When the process ends, Android binds again after
  10 s and so starts it. The application object connects to the strap when the process starts
  and the switch is on.
- The link to the strap: when a strap is ready for the first time, the home screen asks Android for
  the association, with the address of that strap as a single device. Android finds it among the
  paired devices (no scan) and shows one dialog. So Whoops links only a strap that works. A refusal
  turns the switch off. The switch off stops the observation; the association stays, so that the
  next switch on shows no dialog.
- The address API for the observation is deprecated since Android 16. Whoops uses it because it
  also runs on Android 15; the request API does the same.
- A rest starts `RestService`, a foreground service of the type `connectedDevice`, and the service
  stops at the end of the rest. It keeps Whoops running during a rest also when the strap goes out
  of range, and Android obeys the wake lock of a foreground service in Doze. Android permits the
  start from the background to an app with an association (permission
  `REQUEST_COMPANION_START_FOREGROUND_SERVICES_FROM_BACKGROUND`). If Android refuses, the rest
  runs with no notification.
- During a rest, a partial wake lock with a timeout (rest + 12 s) keeps the CPU on, so that the end
  comes on time with the screen off. The 12 s tail is longer than the wait for a busy strap (about
  3 s), the 5 s write timeout and the longest pattern together, so a lost end vibration still
  reaches the phone. The end time uses `elapsedRealtime`. Estimate: a 3 min rest
  costs less than 0.1 % of a phone battery. After the end, the service is gone: the tail then needs
  the binding of Android (the strap is near), or the time before Android freezes a process in the
  background (about 10 s, an estimate).
- The only notification is the countdown: a count-down chronometer with no buttons, public on the
  lock screen. It asks for a Live Update (Android 16 QPR1 and later), so that the countdown shows
  in the status bar.
- VERIFY (emulator, Android 17, an association made with `cmd companiondevice` and a simulated
  presence): Android binds the service, which is not exported; the process stays out of the cached
  state with the app closed; Android starts the process again about 15 s after a kill, and Whoops
  listens again; a rest that starts in the background gets its notification (start reason
  `COMPANION_DEVICE_MANAGER`); with no association Android refuses that start. Not tested there:
  the dialog with a real strap and the presence of a real strap (`LIVE-TESTS.md` L-1, L-8, L-9).

## §7 Security and privacy

- No `INTERNET` permission. Nothing leaves the phone.
- Permissions: `BLUETOOTH_CONNECT`, companion device presence, foreground service (connected
  device, also from the background), notifications, promoted notifications, wake lock, vibrate. No
  scan and no location permission.
- Only the launcher activity is exported. The two services are not exported and take no commands;
  only Android can bind `Presence` (`BIND_COMPANION_DEVICE_SERVICE`). The notification only opens
  the app, with an immutable pending intent.
- The association gives Whoops no data and no other permission: it has no device profile.
- `allowBackup="false"` and data extraction rules that exclude all data.
- `memtagMode="sync"`.
- Release logs: no `Log.v/d/i`; warnings carry only status codes, exception class names and the
  age of a tap event or an alarm event (§5).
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
- Emulator: UI, permissions, timer, notification only during a rest, the refusal of the link dialog,
  and the background behaviour of §6 with a simulated strap presence. The emulator has no WHOOP, so
  the link stays at "No WHOOP paired".
- Not tested by the developer: anything with a real strap. See `LIVE-TESTS.md`.
