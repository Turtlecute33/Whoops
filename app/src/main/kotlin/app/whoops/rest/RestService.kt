package app.whoops.rest

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import app.whoops.MainActivity
import app.whoops.R
import app.whoops.app
import app.whoops.strap.Link
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Keeps Whoops running while it listens to the strap (DESIGN §6): a foreground service of the type
 * "connected device". Its notification shows the rest; during a rest it asks for a Live Update, so the
 * countdown also shows in the status bar.
 */
class RestService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Rest timer", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = app
        starting = false
        // Android needs startForeground() also when the service stops at once.
        if (!started && !goForeground()) {
            app.prefs.update { it.copy(on = false) }
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_START -> app.session.start()
            ACTION_STOP -> app.session.stop()
            ACTION_OFF -> app.prefs.update { it.copy(on = false) }
        }
        if (!app.prefs.settings.on) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            app.session.attach()
            scope.launch {
                combine(app.session.state, app.prefs.state) { s, p -> s to p.seconds }.distinctUntilChanged()
                    .collect { (s, seconds) -> show(s, seconds) }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        if (started) app.session.detach()
        super.onDestroy()
    }

    /** False when Android refuses: the Nearby devices permission is gone. */
    private fun goForeground(): Boolean {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return false
        return runCatching {
            startForeground(ID, build(app.session.state.value, app.prefs.settings.seconds), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        }.onFailure { Log.w(TAG, it.javaClass.name) }.isSuccess
    }

    private fun show(s: State, seconds: Int) {
        getSystemService(NotificationManager::class.java).notify(ID, build(s, seconds))
    }

    private fun build(s: State, seconds: Int): Notification {
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STOPWATCH)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        val linkText = if (s.link == Link.READY) null else s.link.label()
        when (val r = s.rest) {
            is Rest.Running -> b.setContentTitle("Rest")
                .setContentText(linkText)
                .setWhen(r.endsAtWall)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .also { if (Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) it.setRequestPromotedOngoing(true) }
                .addAction(action(ACTION_START, "Restart"))
                .addAction(action(ACTION_STOP, "Stop"))
            Rest.Idle -> b.setContentTitle("Ready · ${clock(seconds)}")
                .setContentText(linkText ?: "Double tap to start")
                .setShowWhen(false)
                .addAction(action(ACTION_START, "Start"))
                .addAction(action(ACTION_OFF, "Turn off"))
        }
        return b.build()
    }

    private fun action(name: String, title: String): Notification.Action {
        val intent = Intent(this, RestService::class.java).setAction(name)
        val pending = PendingIntent.getService(this, name.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(null, title, pending).build()
    }

    companion object {
        private const val TAG = "Whoops"
        private const val CHANNEL = "rest"
        private const val ID = 1
        private const val ACTION_START = "app.whoops.action.START"
        private const val ACTION_STOP = "app.whoops.action.STOP"
        private const val ACTION_OFF = "app.whoops.action.OFF"

        /** A start is on its way to [onStartCommand]. Main thread only. */
        private var starting = false

        fun start(context: Context) {
            starting = true
            runCatching { context.startForegroundService(Intent(context, RestService::class.java)) }
                .onFailure {
                    starting = false
                    Log.w(TAG, it.javaClass.name)
                }
        }

        /**
         * Android ends the app when a service stops between startForegroundService() and startForeground(). So a
         * start that is on its way stops itself: [onStartCommand] goes to the foreground, sees the switch off and stops.
         */
        fun stop(context: Context) {
            if (!starting) context.stopService(Intent(context, RestService::class.java))
        }
    }
}

/** The link state for the user. */
fun Link.label(): String = when (this) {
    Link.OFF -> "Off"
    Link.NO_PERMISSION -> "Nearby devices permission needed"
    Link.BLUETOOTH_OFF -> "Bluetooth is off"
    Link.NOT_PAIRED -> "No WHOOP paired with this phone"
    Link.UNSUPPORTED -> "Not a WHOOP 5.0 or MG"
    Link.CONNECTING -> "Connecting…"
    Link.READY -> "Connected"
}

/** 90 → "1:30". */
fun clock(seconds: Int): String = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
