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
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Keeps Whoops running while it listens to the strap (DESIGN §6): a foreground service of the type
 * "connected device". During a rest its notification is the countdown, which also asks for a Live Update, so
 * that it shows in the status bar. Android needs a notification for the service at all times and shows it also
 * when an app makes its channel hidden. So the notification for the time with no rest has its own channel, which
 * the user can turn off in the system settings; then only the countdown shows.
 */
class RestService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        channels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = app
        starting = false
        // Android needs startForeground() also when the service stops at once.
        if (!started && !goForeground(app.session.state.value)) {
            app.prefs.update { it.copy(on = false) }
            stopSelf()
            return START_NOT_STICKY
        }
        if (!app.prefs.settings.on) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            app.session.attach()
            scope.launch {
                // The link shows only in the countdown notification, so its changes count only during a rest.
                app.session.state.distinctUntilChangedBy { it.rest to if (it.rest is Rest.Running) it.link else null }
                    .collect { goForeground(it) }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        if (started) app.session.detach()
        super.onDestroy()
    }

    /**
     * Goes to the foreground with the notification of [s]: the countdown during a rest, the "Listening" one with
     * no rest. The two have different ids, so Android removes the notification of the other state. False when Android
     * refuses: the Nearby devices permission is gone.
     */
    private fun goForeground(s: State): Boolean {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return false
        val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        return runCatching {
            when (val r = s.rest) {
                is Rest.Running -> startForeground(ID, countdown(r, s.link), type)
                Rest.Idle -> startForeground(ID_IDLE, base(CHANNEL_IDLE).setContentTitle("Listening to the strap").build(), type)
            }
        }.onFailure { Log.w(TAG, it.javaClass.name) }.isSuccess
    }

    private fun countdown(r: Rest.Running, link: Link): Notification = base(CHANNEL)
        .setContentTitle("Rest")
        .setContentText(if (link == Link.READY) null else link.label())
        .setWhen(r.endsAtWall)
        .setShowWhen(true)
        .setUsesChronometer(true)
        .setChronometerCountDown(true)
        // At once: a short rest must not end before Android shows its countdown.
        .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        .also { if (Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) it.setRequestPromotedOngoing(true) }
        .build()

    private fun base(channel: String): Notification.Builder = Notification.Builder(this, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setShowWhen(false)
        .setCategory(Notification.CATEGORY_STOPWATCH)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))

    companion object {
        private const val TAG = "Whoops"
        private const val CHANNEL = "rest"
        const val CHANNEL_IDLE = "listening"
        private const val ID = 1
        private const val ID_IDLE = 2

        /** Makes the two notification channels. It changes nothing when they are there already. */
        fun channels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Rest timer", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_IDLE, "Listening", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) },
            )
        }

        /** True when Android shows the notification for the time with no rest: the user did not turn its channel off. */
        fun idleShown(context: Context): Boolean {
            channels(context)
            val manager = context.getSystemService(NotificationManager::class.java)
            return manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL_IDLE)?.importance != NotificationManager.IMPORTANCE_NONE
        }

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
