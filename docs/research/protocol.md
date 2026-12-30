# WHOOP 5.0 / MG Bluetooth protocol: the facts that Whoops uses

Whoops is a clean-room implementation. This file records protocol facts only, with their sources.
No code was copied. NOOP (PolyForm Noncommercial) and WhoopBuzz (no licence) were read for facts only.

Each finding has an ID. Code comments refer to these IDs. A VERIFY note tells what a device test
must confirm.

## Sources

- S1: LeonardSEO/wearable5.0, `protocol/whoop5_protocol.json` and tests (MIT).
- S2: Sophonbot0/whoop-vault, `ble/whoop_ble/events.py` (MIT).
- S3: ryanbr/noop, `docs/PROTOCOL_WHOOP5.md`, `PROTOCOL_TRANSPORT.md`, `PROTOCOL_COMMANDS.md`,
  `PROTOCOL_IMPLEMENTATION.md` (PolyForm Noncommercial; facts only).
- S4: RobFalc99/WhoopBuzz, `docs/WHOOP_HAPTIC_REFERENCE.md` (no licence; facts only).
- S5: nnoahh8778-ai/whoopv5, `test/protocol_test.dart` (golden frames).
- S6: b-nnett/goose, `Rust/core/src/openwhoop_reference.rs`.

## P-01 GATT

| Role | UUID |
|---|---|
| Service | `fd4b0001-cce1-4033-93ce-002d5875f58a` |
| Commands to the strap (write) | `fd4b0002-…` |
| Command replies (notify) | `fd4b0003-…` |
| Events (notify) | `fd4b0004-…` |
| Data (notify) | `fd4b0005-…` |
| Memfault (notify) | `fd4b0007-…` |

Sources: S1, S3, S6. A WHOOP 4.0 uses another service (`61080001-…`) and another frame. Whoops
shows "Not a WHOOP 5.0 or MG" when the `fd4b` service is not there.

The strap advertises as "WHOOP …". While the WHOOP app is connected, the strap does not
advertise. Android shares the connection with each app that calls `connectGatt` on the paired
device (S4). So Whoops uses the paired device and never scans.

VERIFY (device): Whoops and the WHOOP app stay connected at the same time.

## P-02 Frame ("format 1")

All numbers are little-endian. Offsets are from the start of the frame.

| Offset | Size | Field |
|---:|---:|---|
| 0 | 1 | `0xAA` |
| 1 | 1 | Format `0x01` |
| 2 | 2 | Declared length = frame size − 8 |
| 4 | 2 | Header bytes: requests `00 01`, replies `01 00` |
| 6 | 2 | CRC-16/Modbus (reflected, polynomial `0xA001`, start `0xFFFF`) of bytes 0–5 |
| 8 | n | Body: packet type, sequence, command or event, data; zero padding to a multiple of 4 |
| end − 4 | 4 | CRC-32 (zlib) of the padded body |

Sources: S1, S3, S4. Checked by the unit tests against the published hello frame (P-05) and a
golden haptic frame (P-04).

## P-03 Fragments

A frame can come in more than one notification when the link MTU is small (S3, WHOOP 4 captures).
Whoops asks for MTU 517 and joins chunks with a header-CRC search (`Assembler`).

## P-04 Vibration: command 19 (`RUN_HAPTIC_PATTERN_MAVERICK`)

Arguments (12 bytes): revision `0x01`, eight effect bytes, a u16 effect loop (0), an overall
repeat byte (0). The strap accepts effect bytes up to 251 and a repeat byte below 8 (S3).

Effects tested on a real WHOOP 5.0 / MG (S4):

| Byte | Effect |
|---:|---|
| 1 | Very short tap |
| 14 | Short buzz |
| 47 | Normal buzz |
| 15 | Medium-strong buzz |
| 52 | Four fast pulses |
| 152 | Pause of about 240 ms |

Effects with no pause between them join into one long vibration. Whoops uses only these values.
Golden frame (S5): sequence 2, effects 47 and 152:
`AA0114000001E1E1230213012F9800000000000000000000E1A1FEB4`.

Command 122 (`STOP_HAPTICS`, argument `[0x01]`) stops a vibration (S3). Whoops does not use it.

VERIFY (device): each of the six patterns in `Buzz` vibrates as its name tells.

## P-05 Hello: command 145 (`GET_HELLO`)

Send it on each new connection, after the notifications are on, as a write with response (S3, S4).
With sequence 1 the frame is `AA0108000001E67123019101363E5C8D` (S1, S3, S4, S5).
The command characteristic needs an encrypted link: a write without the pairing fails with
"insufficient encryption" (S3, S5).

## P-06 Events: packet type 48

| Offset | Size | Field |
|---:|---:|---|
| 8 | 1 | Packet type 48 |
| 9 | 1 | Sequence |
| 10 | 1 | Event number |
| 12 | 4 | Strap time, Unix seconds |
| 16 | 2 | Fraction of a second |

Event 14 is `DOUBLE_TAP` (S1, S2, S3). A short event frame (16 bytes) has no time (S1).
The strap sends events on `fd4b0004` (S1, S6). NOOP uses event 14 to move to the next set of its
lift log (S3, v11.8.0).

The strap can send stored events again during a history sync (S3, kvnloo/noop PR 164). Whoops
counts each strap time once (`TapGate`).

A double tap also stops an alarm of the strap. Event 57 is `STRAP_DRIVEN_ALARM_EXECUTED` and event
58 is `APP_DRIVEN_ALARM_EXECUTED` (S1, S2; the names come from the WHOOP app, not from captured
traffic). The alarm pattern has its length in one byte, `alarmDurationInSeconds` (S1, command 66),
so an alarm rings for 255 s at most. Whoops counts no tap for 300 s after an alarm event
(`TapGate`).

VERIFY (device): the strap sends event 57 or 58 on `fd4b0004` when an alarm starts to ring, before
the double tap that stops it. No public source confirms it with captured traffic.

VERIFY (device): a double tap on the worn strap sends event 14 while the WHOOP app is connected.
This is the main open question: no public source confirms it for the 5.0 / MG on the wrist.

## P-07 Pairing

The strap holds one encrypted pairing at a time. Whoops does not pair. It uses the Android pairing
that the WHOOP app made on the same phone (S3, S4). Commands and events need that pairing; the
standard heart-rate service does not (S3).

The WHOOP app makes or uses the Android pairing before it subscribes (public reports, not checked
here). No public source tells if the strap accepts commands on an encrypted link with no pairing.

## P-08 A strap that is not in the paired list

- `BluetoothManager.getConnectedDevices(GATT)` returns the devices of all apps, with no check of the
  pairing or the caller. It needs only `BLUETOOTH_CONNECT` (AOSP `GattService`
  `getDevicesMatchingConnectionStates`, Android 15 to 17).
- `connectGatt` joins the connection that is there, with no check of the pairing (AOSP
  `stack_le_connection.cc`, `gatt_main.cc`).
- The Bluetooth settings show only paired devices. The name of a device that is not paired can be
  null for a time.
- A write that the strap refuses for missing encryption makes Android start a pairing by itself
  (AOSP `BluetoothGatt.onCharacteristicWrite`).
- `BluetoothDevice.getEncryptionStatus` is public since API 36.1.
- The companion device dialog with one address also looks in the connected devices, and the presence
  has no check of the pairing (AOSP `CompanionDeviceDiscoveryService`, `DevicePresenceProcessor`).
- The name of a strap can be "WHOOP …" or "<owner>'s WHOOP", and the WHOOP app can change it on a
  4.0 (WHOOP support pages, public issues).

VERIFY (device): `LIVE-TESTS.md` L-12.
