package app.whoops

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import app.whoops.rest.RestService
import app.whoops.ui.nav.AppNav
import app.whoops.ui.nav.Navigator
import app.whoops.ui.theme.WhoopsTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The only activity. */
class MainActivity : ComponentActivity() {
    private val nav: Navigator by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        keepSplashUntilReady()
        setContent {
            WhoopsTheme {
                Surface(Modifier.fillMaxSize()) { AppNav(nav) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // After a reboot or an update the service is not running: start it again when the user wants it on.
        lifecycleScope.launch {
            app.ready.first { it }
            if (!app.prefs.settings.on) return@launch
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                RestService.start(this@MainActivity)
                // A strap paired or allowed while Whoops waited: look for it now, not at the next slow retry.
                app.session.retry()
            } else {
                // The permission went away while Whoops did not run: the switch must not show "on" with no service.
                app.prefs.update { it.copy(on = false) }
            }
        }
    }

    /** Holds the system splash screen until the settings are read, so that no default value flashes. */
    private fun keepSplashUntilReady() {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!app.ready.value) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }
}
