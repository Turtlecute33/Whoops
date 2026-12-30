package app.whoops.strap

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import java.util.UUID

/** The state of the link to the strap, in the order of the checks. */
enum class Link { OFF, NO_PERMISSION, BLUETOOTH_OFF, NOT_FOUND, NOT_PAIRED, UNSUPPORTED, CONNECTING, READY }

/**
 * The Bluetooth LE link to a WHOOP 5.0 or MG (DESIGN §3). It uses the connection and the pairing of the WHOOP app:
 * Android shares one connection between the apps, so both stay connected and Whoops never asks for a new pairing. It
 * listens only to the events channel (double tap, alarm) and writes only the hello and vibrations. A vibration that
 * does not reach the strap goes to [onBuzzLost], so that the phone can vibrate instead.
 *
 * All methods and callbacks run on [handler]; no state is shared with other threads.
 */
@SuppressLint("MissingPermission") // connect() checks BLUETOOTH_CONNECT first.
class Strap(
    private val context: Context,
    private val handler: Handler,
    private val onLink: (Link) -> Unit,
    private val onDoubleTap: (EventTime?) -> Unit,
    private val onAlarm: (EventTime?) -> Unit,
    private val onBuzzLost: (Buzz) -> Unit,
) {
    private val manager: BluetoothManager? = context.getSystemService(BluetoothManager::class.java)
    private var gatt: BluetoothGatt? = null

    /** The device of [gatt] is in the paired list. */
    private var paired = false

    /** The device of [gatt] is a WHOOP, by its name, its link to Whoops or its services. */
    private var known = false
    private var command: BluetoothGattCharacteristic? = null
    private var stage = Stage.IDLE
    private var running = false
    private var direct = true

    /** The connection of [gatt] is a background one (`autoConnect`). */
    private var background = false
    private var seq = 0
    private val queue = ArrayDeque<Write>()
    private var inFlight: Write? = null
    private var busyTries = 0

    /** How many times [subscribe] looked for the encryption of the link. */
    private var checks = 0
    private val events = Assembler()
    private var receiver: BroadcastReceiver? = null

    /** The last ready strap is not paired: only the WHOOP app can connect it again, and Whoops waits for that. */
    private var awaited = false

    /** The time of the last failure of a setup or a write. */
    private var failedMs = Long.MIN_VALUE / 2

    /** Devices that Whoops does not use again until [retry], with the reason: UNSUPPORTED, NOT_PAIRED or NOT_FOUND. */
    private val skipped = LinkedHashMap<String, Link>()

    var link = Link.OFF
        private set

    /** The address of the strap of the current connection. */
    val address: String? get() = gatt?.device?.address

    fun start() {
        if (running) return
        running = true
        direct = true
        listenToBluetooth()
        connect()
    }

    fun stop() {
        running = false
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
        handler.removeCallbacks(reconnect)
        close(lost = false)
        skipped.clear()
        awaited = false
        set(Link.OFF)
    }

    /** Sends [buzz] when the link is ready. False when it is not: the caller uses the phone. */
    fun buzz(buzz: Buzz): Boolean {
        if (link != Link.READY) return false
        // A newer vibration replaces one that still waits: old vibrations would play late.
        if (queue.size >= MAX_QUEUE) queue.removeFirst()
        send(Write(Frame.haptics(nextSeq(), buzz), buzz))
        return true
    }

    /** Forgets each vibration that did not go out yet, so that it plays neither on the strap nor on the phone. */
    fun cancelBuzz() {
        queue.removeAll { it.buzz != null }
        inFlight = inFlight?.let { Write(it.frame, buzz = null) }
        busyTries = 0
    }

    /**
     * Looks for the strap again now, also among the skipped devices. A connection that waits for one strap gives way
     * when another one is connected now. Does nothing while a link is up or in its setup.
     */
    fun retry() {
        if (!running || link == Link.READY) return
        skipped.clear()
        if (gatt != null) {
            if (stage != Stage.CONNECTING) return
            val best = manager?.adapter?.let(::find)?.second ?: return
            if (!best.connected || best.address == address) return
        }
        direct = true
        connect()
    }

    private fun connect() {
        handler.removeCallbacks(reconnect)
        if (!running) return
        close()
        val adapter = manager?.adapter
        when {
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED ->
                set(Link.NO_PERMISSION)
            adapter == null || !adapter.isEnabled -> set(Link.BLUETOOTH_OFF)
            else -> {
                val (device, found) = find(adapter) ?: run {
                    // Android does not tell this app about a new pairing or a connection of another app (the Bluetooth
                    // app sends those broadcasts only to exported receivers). Reading the lists again is cheap.
                    pause(skipped.values.lastOrNull { it != Link.NOT_FOUND } ?: if (awaited) Link.CONNECTING else Link.NOT_FOUND)
                    return
                }
                set(Link.CONNECTING)
                stage = Stage.CONNECTING
                paired = found.paired
                known = found.named || found.linked
                // First a direct connection: the WHOOP app keeps the strap connected, so it is fast. After a loss,
                // a background connection: Android connects when the strap is in range again, at low power. Not for a
                // strap that is not paired: Android can lose its address type, and a wrong entry in the list that all
                // apps share could stop the WHOOP app from connecting.
                background = !direct && paired
                gatt = device.connectGatt(context, background, callback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, handler)
                direct = false
                if (gatt == null) later()
            }
        }
    }

    /**
     * The best device to try, from the paired devices and the devices that any app on this phone has connected. So
     * Whoops also finds a strap that only the WHOOP app knows and that is not in the Bluetooth settings.
     */
    private fun find(adapter: BluetoothAdapter): Pair<BluetoothDevice, Candidate>? {
        val connected = runCatching { manager?.getConnectedDevices(BluetoothProfile.GATT) }.getOrNull().orEmpty().associateBy { it.address }
        val paired = runCatching { adapter.bondedDevices }.getOrNull().orEmpty().associateBy { it.address }
        val linked = Presence.addresses(context)
        val devices = connected + paired
        val best = Candidate.best(
            devices.values.filter { it.type != BluetoothDevice.DEVICE_TYPE_CLASSIC && it.address !in skipped }
                .map { Candidate(it.address, it.name, it.address in paired, it.address in connected, it.address in linked) },
        )
        // Only counts: they tell why Whoops found no strap.
        if (best == null && link != Link.NOT_FOUND) Log.w(TAG, "no strap: paired=${paired.size} connected=${connected.size} skipped=${skipped.size}")
        return best?.let { devices.getValue(it.address) to it }
    }

    private val reconnect = Runnable { connect() }

    /**
     * A setup or a write failed: connect again. The first time at once, because the handler clock stops while the
     * phone sleeps. After one more failure in [CALM_MS] with a delay, so that a bad link cannot make a fast loop.
     */
    private fun later() {
        val g = gatt
        if (g != null && !paired && stage == Stage.HELLO && !SEES_ENCRYPTION) {
            // Android can have asked the user to pair. Do not ask again and again.
            skip(g, Link.NOT_PAIRED)
            return
        }
        val other = address.takeIf { !known }
        close()
        if (!running) return
        if (other != null) {
            // Not a WHOOP as far as Whoops knows: try it only once.
            skipped[other] = Link.NOT_FOUND
            direct = true
        }
        set(Link.CONNECTING)
        val now = SystemClock.elapsedRealtime()
        val calm = now - failedMs > CALM_MS
        failedMs = now
        handler.removeCallbacks(reconnect)
        handler.postDelayed(reconnect, if (calm || other != null) 0 else RETRY_MS)
    }

    /** No strap to use now, because of [reason]: look again after a while. */
    private fun pause(reason: Link) {
        close()
        set(reason)
        direct = true
        handler.removeCallbacks(reconnect)
        handler.postDelayed(reconnect, IDLE_RETRY_MS)
    }

    /** Ends the connection. With [lost], the newest vibration that did not reach the strap goes to [onBuzzLost]. */
    private fun close(lost: Boolean = true) {
        handler.removeCallbacks(pump)
        handler.removeCallbacks(subscribe)
        handler.removeCallbacks(timeout)
        val unsent = (listOfNotNull(inFlight) + queue).mapNotNull { it.buzz }.lastOrNull()
        gatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        gatt = null
        command = null
        stage = Stage.IDLE
        queue.clear()
        inFlight = null
        busyTries = 0
        events.clear()
        if (lost && unsent != null) onBuzzLost(unsent)
    }

    private fun set(value: Link) {
        if (link == value) return
        link = value
        onLink(value)
    }

    private fun nextSeq(): Int {
        seq = (seq + 1) and 0xFF
        return seq
    }

    private fun send(write: Write) {
        queue.addLast(write)
        pump.run()
    }

    /** Writes the next frame. Android takes one GATT operation at a time for each app. */
    private val pump: Runnable = Runnable {
        val g = gatt
        val c = command
        if (inFlight != null || g == null || c == null) return@Runnable
        val next = queue.firstOrNull() ?: return@Runnable
        // With response: the strap needs the encrypted, confirmed write (research P-05).
        // The call throws when the Bluetooth process is gone.
        val status = runCatching { g.writeCharacteristic(c, next.frame, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) }
            .getOrDefault(BluetoothStatusCodes.ERROR_UNKNOWN)
        val busy = status == BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY
        if (status == BluetoothStatusCodes.SUCCESS) {
            queue.removeFirst()
            inFlight = next
            busyTries = 0
            handler.removeCallbacks(timeout)
            handler.postDelayed(timeout, WRITE_TIMEOUT_MS)
        } else if (busy && ++busyTries <= MAX_BUSY_TRIES) {
            // Android takes one write at a time for each device, from all apps: a write of the WHOOP app holds the
            // strap for a moment. One waiting retry only.
            handler.removeCallbacks(pump)
            handler.postDelayed(pump, BUSY_RETRY_MS)
        } else {
            Log.w(TAG, "write refused: $status")
            if (busy && next.buzz != null) {
                // The other app still holds the strap, so the link is good: only this vibration goes to the phone.
                queue.removeFirst()
                busyTries = 0
                onBuzzLost(next.buzz)
                handler.post(pump)
            } else {
                later()
            }
        }
    }

    /**
     * No answer to a write, or to a step of the link setup. Android does not always send the callback of a step;
     * without this limit the link would wait at "Connecting…" with no end.
     */
    private val timeout = Runnable {
        Log.w(TAG, "timed out: $stage")
        later()
    }

    /** Bluetooth on and off. Android sends this broadcast itself, so a not-exported receiver gets it. */
    private fun listenToBluetooth() {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                    BluetoothAdapter.STATE_ON -> retry()
                    BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                        handler.removeCallbacks(reconnect)
                        close()
                        set(Link.BLUETOOTH_OFF)
                    }
                }
            }
        }
        context.registerReceiver(r, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), null, handler, Context.RECEIVER_NOT_EXPORTED)
        receiver = r
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g != gatt) {
                // A late callback of a closed connection.
                return
            }
            when {
                newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS -> {
                    stage = Stage.MTU
                    handler.postDelayed(timeout, SETUP_TIMEOUT_MS)
                    // A large MTU keeps each frame in one notification. The WHOOP app asked for one already. Change
                    // nothing on a device that can be something else.
                    if (!known || !g.requestMtu(MTU)) discover(g)
                }
                newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS -> {
                    Log.i(TAG, "disconnected: $status")
                    // A lost link, or a direct attempt that found no strap: start the background connection at once.
                    // Android completes it with no work in this app. A delayed retry would wait for the CPU (the
                    // handler clock stops while the phone sleeps), and until then no double tap reaches Whoops.
                    val open = stage == Stage.READY || (stage == Stage.CONNECTING && !background)
                    if (open && paired && known) connect() else later()
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            if (g == gatt && stage == Stage.MTU) discover(g)
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g != gatt || stage != Stage.DISCOVER) return
            // Android also reports a failed discovery as a success with an empty list.
            if (status != BluetoothGatt.GATT_SUCCESS || g.services.isEmpty()) {
                later()
                return
            }
            val service = g.getService(SERVICE)
            val cmd = service?.getCharacteristic(COMMAND_CHAR)
            val ev = service?.getCharacteristic(EVENTS_CHAR)
            if (cmd == null || ev == null) {
                // No fd4b service: not a WHOOP 5.0 or MG (a WHOOP 4.0 uses another protocol). Try the next one.
                skip(g, if (known) Link.UNSUPPORTED else Link.NOT_FOUND)
                return
            }
            known = true
            command = cmd
            checks = 0
            subscribe.run()
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            if (g == gatt && stage == Stage.SUBSCRIBE) hello()
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (g != gatt) return
            handler.removeCallbacks(timeout)
            val done = inFlight
            inFlight = null
            if (stage == Stage.HELLO) {
                when (status) {
                    BluetoothGatt.GATT_SUCCESS -> {
                        stage = Stage.READY
                        awaited = !paired
                        set(Link.READY)
                    }
                    // The strap refuses the encrypted write: the pairing on this phone is not valid for it. No
                    // automatic retry, so that Android does not ask the user to pair again and again.
                    BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION, BluetoothGatt.GATT_INSUFFICIENT_ENCRYPTION -> {
                        skip(g, Link.NOT_PAIRED)
                        return
                    }
                    else -> {
                        later()
                        return
                    }
                }
            } else if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.w(TAG, "write failed: $status")
                done?.buzz?.let(onBuzzLost)
            }
            pump.run()
        }

        /** The services changed (a firmware update of the strap): Android dropped the notifications. Start again. */
        override fun onServiceChanged(g: BluetoothGatt) {
            if (g != gatt || stage < Stage.SUBSCRIBE) return
            direct = true
            connect()
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            if (g != gatt || c.uuid != EVENTS_CHAR) return
            for (f in events.feed(value)) {
                when (Frame.event(f)) {
                    Frame.DOUBLE_TAP -> onDoubleTap(Frame.eventTime(f))
                    Frame.ALARM_STRAP, Frame.ALARM_APP -> onAlarm(Frame.eventTime(f))
                }
            }
        }
    }

    /** Turns the events on, then sends the hello. */
    private val subscribe: Runnable = Runnable {
        val g = gatt ?: return@Runnable
        // The strap takes only encrypted writes (research P-05). With no pairing and no encryption, a write makes
        // Android ask the user to pair, and that can break the pairing of the WHOOP app. So wait for that app: it
        // encrypts the link just after it connects.
        if (!paired && SEES_ENCRYPTION && g.device.getEncryptionStatus(BluetoothDevice.TRANSPORT_LE) == null) {
            if (++checks > MAX_CHECKS) pause(Link.NOT_PAIRED) else handler.postDelayed(subscribe, CHECK_MS)
            return@Runnable
        }
        val ev = g.getService(SERVICE)?.getCharacteristic(EVENTS_CHAR)
        // Without this, Android does not pass the events to Whoops: the link would look ready but hear no tap.
        if (ev == null || !g.setCharacteristicNotification(ev, true)) {
            later()
            return@Runnable
        }
        stage = Stage.SUBSCRIBE
        // The WHOOP app turned the notifications on already: if this write fails, they still come. With no pairing,
        // leave it out: one write less that can start a pairing.
        val cccd = ev.getDescriptor(CCCD).takeIf { paired }
        val sent = cccd?.let { runCatching { g.writeDescriptor(it, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }.getOrNull() }
        if (sent != BluetoothStatusCodes.SUCCESS) hello()
    }

    private fun discover(g: BluetoothGatt) {
        stage = Stage.DISCOVER
        if (!g.discoverServices()) later()
    }

    private fun hello() {
        stage = Stage.HELLO
        send(Write(Frame.hello(nextSeq()), buzz = null))
    }

    /** Leaves this device out until [retry] and looks for another one. */
    private fun skip(g: BluetoothGatt, reason: Link) {
        skipped[g.device.address] = reason
        direct = true
        connect()
    }

    /** A frame for the strap; [buzz] when it is a vibration. */
    private class Write(val frame: ByteArray, val buzz: Buzz?)

    private enum class Stage { IDLE, CONNECTING, MTU, DISCOVER, SUBSCRIBE, HELLO, READY }

    private companion object {
        const val TAG = "Whoops"
        // research P-01: the WHOOP 5.0 / MG service and the two characteristics that Whoops uses.
        val SERVICE: UUID = UUID.fromString("fd4b0001-cce1-4033-93ce-002d5875f58a")
        val COMMAND_CHAR: UUID = UUID.fromString("fd4b0002-cce1-4033-93ce-002d5875f58a")
        val EVENTS_CHAR: UUID = UUID.fromString("fd4b0004-cce1-4033-93ce-002d5875f58a")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val MTU = 517

        /** Android 16 QPR2 and later tell if a link is encrypted. */
        val SEES_ENCRYPTION = Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1
        const val CHECK_MS = 1_000L
        const val MAX_CHECKS = 10
        const val RETRY_MS = 5_000L
        const val CALM_MS = 60_000L
        const val IDLE_RETRY_MS = 30_000L
        const val WRITE_TIMEOUT_MS = 5_000L
        const val SETUP_TIMEOUT_MS = 20_000L
        const val BUSY_RETRY_MS = 60L
        const val MAX_BUSY_TRIES = 30
        const val MAX_QUEUE = 2
    }
}
