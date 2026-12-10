package app.whoops

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.StrictMode
import app.whoops.data.Prefs
import app.whoops.rest.Session
import app.whoops.strap.Presence
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** App-wide objects. The settings file is read off the main thread. When the switch is on, the session starts with the process. */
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
            // Android starts the process when the strap comes near (Presence), or the user opens the app. Listen
            // again at once. Without the permission, the activity turns the switch off.
            if (prefs.settings.on && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                session.attach()
            }
            _ready.value = true
        }
    }

    /** Listen to the strap. The caller has the Nearby devices permission. */
    fun turnOn() {
        prefs.update { it.copy(on = true) }
        Presence.watch(this, true)
        session.attach()
    }

    fun turnOff() {
        prefs.update { it.copy(on = false) }
        Presence.watch(this, false)
        session.detach()
    }

    /** Debug builds log disk work on the main thread, leaks and unsafe intents. */
    private fun enableStrictMode() {
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
        StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().detectAll().penaltyLog().build())
    }
}

val Context.app: WhoopsApp get() = applicationContext as WhoopsApp
