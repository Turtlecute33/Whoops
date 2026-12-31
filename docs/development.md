# Development

The fixed decisions are in [DESIGN.md](DESIGN.md). The protocol facts and their sources are in
[research/protocol.md](research/protocol.md).

## How it works inside

- Whoops looks for the WHOOP among the Bluetooth LE devices that are paired with the phone or that an
  app has connected, and connects to it. Android shares the connection between apps, so the WHOOP app
  stays connected (DESIGN §3).
- On each connection: a large MTU, service discovery, notifications on the events channel, then
  the client hello.
- A double tap arrives as event 14. The strap can send stored events again during a sync, so each
  tap counts once, by its strap time (DESIGN §5).
- A vibration is command 19 with a pattern of tested effect values.
- The strap is a companion device of Whoops. Android keeps Whoops running while the strap is
  connected or near, so Whoops needs no service and no notification while it waits (DESIGN §6).
- During a rest, a foreground service shows the countdown, and a wake lock with a timeout keeps the
  CPU on, so that the end comes on time.
- After a link loss, Android completes a background connection when the strap is in range again.

## Project layout

- `app/src/main/kotlin/app/whoops/strap`: frame encoding and checks, vibration patterns, the
  Bluetooth link and the companion device link.
- `app/src/main/kotlin/app/whoops/rest`: the rest timer, the double tap filter and the countdown
  service.
- `app/src/main/kotlin/app/whoops/data`: settings.
- `app/src/main/kotlin/app/whoops/ui`: theme, shared components, navigation and screens.

## Validation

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

Tests with a real strap: [LIVE-TESTS.md](LIVE-TESTS.md).
