package app.whoops

import android.app.Application
import android.content.Context
import android.os.StrictMode
import app.whoops.data.Prefs
import app.whoops.rest.RestService
import app.whoops.rest.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** App-wide objects. The settings file is read off the main thread; the session starts on first use. */
class WhoopsApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val prefs by lazy { Prefs(this) }
    val session by lazy { Session(this, prefs) }

    private val _ready = MutableStateFlow(false)

    /** True after the settings are read; the splash screen stays until then. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    override fun onCreate() {
        if (BuildConfig.DEBUG) enableStrictMode()
        super.onCreate()
        scope.launch(Dispatchers.IO) {
            prefs.load()
            _ready.value = true
        }
    }

    /** Listen to the strap. The caller has the Nearby devices permission. */
    fun turnOn() {
        prefs.update { it.copy(on = true) }
        RestService.start(this)
    }

    fun turnOff() {
        prefs.update { it.copy(on = false) }
        RestService.stop(this)
    }

    /** Debug builds log disk work on the main thread, leaks and unsafe intents. */
    private fun enableStrictMode() {
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
        StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().detectAll().penaltyLog().build())
    }
}

val Context.app: WhoopsApp get() = applicationContext as WhoopsApp
