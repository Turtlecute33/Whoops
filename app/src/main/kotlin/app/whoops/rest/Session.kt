package app.whoops.rest

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import androidx.compose.runtime.Immutable
import app.whoops.data.Prefs
import app.whoops.strap.Buzz
import app.whoops.strap.EventTime
import app.whoops.strap.Link
import app.whoops.strap.Strap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@Immutable
sealed interface Rest {
    data object Idle : Rest

    /** [endsAt]: `SystemClock.elapsedRealtime()` at the end. */
    data class Running(val totalMs: Long, val endsAt: Long) : Rest
}

/** [address]: the strap, while the link is ready. */
@Immutable
data class State(val link: Link = Link.OFF, val rest: Rest = Rest.Idle, val address: String? = null)

/**
 * The rest timer and the strap (DESIGN §2). A double tap, or Start, begins a rest; the strap vibrates at the start
 * and at the end. When the strap is not connected, the phone vibrates. All work runs on one background thread;
 * [state] is the output, and each rest start also starts [RestService].
 */
class Session(private val context: Context, private val prefs: Prefs) {
    private val handler = Handler(HandlerThread("whoops").apply { start() }.looper)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val strap = Strap(
        context = context,
        handler = handler,
        onLink = ::linked,
        onDoubleTap = ::tapped,
        onAlarm = ::alarm,
        onBuzzLost = ::phone,
    )
    private val wake = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "whoops:rest")
        .apply { setReferenceCounted(false) }
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val gate = TapGate()

    /** Whoops is on: connect to the strap. */
    fun attach() {
        handler.post {
            gate.listen(SystemClock.elapsedRealtime())
            strap.start()
        }
    }

    /** Whoops is off: end the rest and let the strap go. */
    fun detach() {
        handler.post {
            finish(buzz = false)
            strap.stop()
            _state.update { State() }
        }
    }

    /** Starts a rest, or starts it again from the full length. */
    fun start() {
        handler.post(::begin)
    }

    fun stop() {
        handler.post { finish(buzz = false) }
    }

    /** Plays [buzz] once, so that the user can feel it. */
    fun preview(buzz: Buzz) {
        handler.post { buzz(buzz) }
    }

    fun retry() {
        handler.post(strap::retry)
    }

    private fun linked(link: Link) {
        val address = if (link == Link.READY) strap.address else null
        _state.update { it.copy(link = link, address = address) }
    }

    private fun tapped(time: EventTime?) {
        val now = System.currentTimeMillis() / 1000
        val counted = gate.accept(time, now, SystemClock.elapsedRealtime(), prefs.settings.twice)
        // The age tells a tap of this moment (about 0 s) from a stored tap that the strap sends again later.
        Log.w(TAG, "tap age=${time?.let { now - it.seconds }} s counted=$counted")
        if (counted) begin()
    }

    private fun alarm(time: EventTime?) {
        val now = System.currentTimeMillis() / 1000
        gate.alarm(time, now)
        // The age tells an alarm of this moment from a stored event, as for a tap.
        Log.w(TAG, "alarm age=${time?.let { now - it.seconds }} s")
    }

    private fun begin() {
        val s = prefs.settings
        val total = s.seconds * 1000L
        _state.update { it.copy(rest = Rest.Running(total, SystemClock.elapsedRealtime() + total)) }
        // The CPU stays on until the end, so that the end comes on time also with the screen off (DESIGN §6).
        // A timeout: the lock can never stay held.
        wake.acquire(total + TAIL_MS)
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, total)
        RestService.start(context)
        buzz(s.start)
    }

    /** At the end time. The handler clock stops when the CPU sleeps, so the elapsed clock decides. */
    private val tick = object : Runnable {
        override fun run() {
            val r = _state.value.rest as? Rest.Running ?: return
            val left = r.endsAt - SystemClock.elapsedRealtime()
            if (left > 0) handler.postDelayed(this, left) else finish(buzz = true)
        }
    }

    private fun finish(buzz: Boolean) {
        handler.removeCallbacks(tick)
        // Stop gives no vibration: also not the one of the start, when it still waits for the strap.
        if (!buzz) strap.cancelBuzz()
        val running = _state.value.rest is Rest.Running
        _state.update { it.copy(rest = Rest.Idle) }
        if (buzz && running) {
            buzz(prefs.settings.end)
            // A tail longer than the wait for a busy strap, the write timeout and the longest pattern together: a
            // lost write still reaches the phone before the CPU can sleep.
            wake.acquire(TAIL_MS)
        } else if (wake.isHeld) {
            wake.release()
        }
    }

    private fun buzz(buzz: Buzz) {
        // Also for Start in the app, the end and a preview: each of them makes the strap vibrate (DESIGN §5).
        gate.hold(SystemClock.elapsedRealtime())
        if (!strap.buzz(buzz)) phone(buzz)
    }

    private fun phone(buzz: Buzz) {
        vibrator.vibrate(
            VibrationEffect.createWaveform(buzz.phone, -1),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
        )
    }

    private companion object {
        const val TAG = "Whoops"
        const val TAIL_MS = 12_000L
    }
}
