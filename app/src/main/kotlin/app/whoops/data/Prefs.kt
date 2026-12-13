package app.whoops.data

import android.content.Context
import androidx.compose.runtime.Immutable
import app.whoops.strap.Buzz
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The user's choices. [on]: Whoops listens to the strap. [seconds]: the rest length. [twice]: a rest starts only
 * after two double taps (DESIGN §5).
 */
@Immutable
data class Settings(
    val on: Boolean = false,
    val seconds: Int = 180,
    val start: Buzz = Buzz.DOUBLE,
    val end: Buzz = Buzz.LONG,
    val twice: Boolean = false,
) {
    companion object {
        const val MIN_SECONDS = 15
        const val MAX_SECONDS = 15 * 60
        const val STEP_SECONDS = 15
    }
}

/** The settings in one small SharedPreferences file in the app's private storage (no backup, DESIGN §7). */
class Prefs(context: Context) {
    private val app = context.applicationContext
    private val sp by lazy { app.getSharedPreferences("whoops", Context.MODE_PRIVATE) }
    private val _state = MutableStateFlow(Settings())
    val state: StateFlow<Settings> = _state.asStateFlow()

    @Volatile
    private var loaded = false

    /** Reads the file once. The first call reads the disk: call it off the main thread. */
    fun load() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val d = Settings()
            _state.value = Settings(
                on = sp.getBoolean(ON, d.on),
                seconds = sp.getInt(SECONDS, d.seconds).coerceIn(Settings.MIN_SECONDS, Settings.MAX_SECONDS),
                start = buzz(sp.getString(START, null), d.start),
                end = buzz(sp.getString(END, null), d.end),
                twice = sp.getBoolean(TWICE, d.twice),
            )
            loaded = true
        }
    }

    /** The current settings, read from the disk on the first call. */
    val settings: Settings
        get() {
            load()
            return _state.value
        }

    fun update(change: (Settings) -> Settings) {
        load()
        val s = synchronized(this) { change(_state.value).also { _state.value = it } }
        sp.edit()
            .putBoolean(ON, s.on)
            .putInt(SECONDS, s.seconds)
            .putString(START, s.start.name)
            .putString(END, s.end.name)
            .putBoolean(TWICE, s.twice)
            .apply()
    }

    private fun buzz(name: String?, default: Buzz) = Buzz.entries.firstOrNull { it.name == name } ?: default

    private companion object {
        const val ON = "on"
        const val SECONDS = "seconds"
        const val START = "start"
        const val END = "end"
        const val TWICE = "twice"
    }
}
