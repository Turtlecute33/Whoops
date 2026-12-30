# Live tests (owner only)

These tests need a real WHOOP 5.0 or MG. The developer cannot do them. Write the results with
dates in `docs/research/device-test.md`.

Before you start: the WHOOP app is installed and paired with the strap on this phone.

## L-1 Connection

1. Open Whoops. Turn on the WHOOP switch. Allow "Nearby devices" and notifications.
2. Expected: under WHOOP, "Connecting…", then "Connected" in a few seconds. Then Android asks to
   let Whoops access the WHOOP (one time for each strap). Allow it.
3. Expected: no notification of Whoops in the notification shade.
4. Open the WHOOP app. Expected: it still shows the strap as connected, with live data, and a
   sync completes as before. (Whoops's hello and vibration replies also reach the WHOOP app.)

## L-2 Vibration

1. Settings › Rest starts: tap Tap, Short, Double. Expected: the strap vibrates for each.
2. Settings › Rest ends: tap Long, Triple, Alarm. Expected: the strap vibrates for each.

## L-3 Double tap (the main open question)

1. Wear the strap. Set the rest to 1:00.
2. Double tap the strap firmly (the gesture that stops a WHOOP alarm).
3. Expected: the strap plays the start vibration one time (two pulses with the default, Double),
   and the app and the notification show the countdown.
4. Wait to the end. Expected: the end vibration on the strap.
5. Double tap again during a rest. Expected: the rest starts again from 1:00.

If nothing happens at step 2: write down whether the strap LED showed the battery level (the strap
saw the tap) and whether the app shows "Connected".

## L-4 Screen off and pocket

1. Start a 1:00 rest, lock the phone, put it in a pocket or a bag.
2. Expected: the end vibration comes on time (±2 s).

## L-5 Out of range

1. Turn on Whoops. Leave the phone in another room for 1 min, then come back.
2. Expected: "Connecting…" while away, then "Connected" again with no action.
3. Start a rest while away. Expected: the phone vibrates instead of the strap.

## L-5b Back in range with the screen off

1. Turn on Whoops, lock the phone and put it down. Do not touch the phone during this test.
2. Take the strap out of range for 1 min, then come back and wait 30 s.
3. Double tap the strap. Expected: the strap vibrates and the rest starts.

## L-6 No replay after a WHOOP sync

1. Double tap to start a rest. Stop it in the app.
2. Open the WHOOP app and let it sync.
3. Expected: no new rest starts during the sync.

## L-7 Live Update

1. Start a rest. Expected: a countdown chip in the status bar (Android 16 QPR1 and later; the
   user can turn Live Updates off in the system settings).

## L-8 Background, with no notification

1. Turn on Whoops. Remove Whoops from the recent apps. Lock the phone and wait 10 min.
2. Expected: no notification of Whoops.
3. Double tap the strap. Expected: the strap vibrates, and the countdown notification shows.
4. Wait to the end. Expected: the end vibration, and the notification goes away.

## L-9 Restart of the phone

1. Turn on Whoops. Restart the phone and unlock it. Do not open Whoops.
2. Wait until the WHOOP app shows the strap as connected. Double tap the strap.
3. Expected: the rest starts. If not, write it down: then Whoops needs one start after a restart.

## L-10 Alarm

1. In the WHOOP app, set an alarm 2 min from now. Keep Whoops on.
2. When the strap rings, double tap it to stop the alarm.
3. Expected: the alarm stops and no rest starts. The log has a line `alarm age=… s`.
4. Wait 5 min after the alarm, then double tap. Expected: a rest starts.

## L-11 Double double tap

1. Settings › Double double tap: turn it on.
2. Double tap the strap one time. Expected: no vibration, and no rest starts.
3. Double tap two times, with less than 3 s between them. Expected: the strap vibrates once, and
   the rest starts.
4. Double tap one time, wait 5 s, double tap one time again. Expected: no rest starts.
5. Do a set with the option on. Expected: no rest starts by itself.

## L-12 A strap that is not in the Bluetooth settings

1. The WHOOP app shows the strap as connected, and the Bluetooth settings do not show it.
2. Open Whoops and turn on the switch. Expected: "Connected" in a few seconds. Android does not ask
   to pair. If it asks, press Cancel and write it down.
3. Do L-2, L-3 and L-8.
4. Go out of range for 1 min, then come back. Expected: "Connected" again, a short time after the
   WHOOP app.
5. Turn Bluetooth off and on. Expected: the same.
6. Expected: the WHOOP app still syncs.

If Whoops does not connect, write down the text under WHOOP and the log line `no strap: paired=…
connected=… skipped=…`.

## L-13 Switch off over a restart

1. Link the strap (L-1), then turn the switch off. Restart the phone and wait until the WHOOP app
   shows the strap as connected.
2. Turn the switch on, close Whoops, lock the phone and wait 10 min.
3. Double tap the strap. Expected: the rest starts.
