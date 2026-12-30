package app.whoops.rest

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import app.whoops.MainActivity
import app.whoops.R
import app.whoops.app
import app.whoops.strap.Link
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Runs only during a rest (DESIGN §6): a foreground service of the type "connected device". It keeps Whoops
 * running until the end of the rest, also when the strap goes out of range, and its notification is the countdown.
 * The countdown also asks for a Live Update, so that it shows in the status bar. The service stops at the end of
 * the rest, and the notification goes with it. With no rest there is no service and no notification.
 */
class RestService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watch: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Rest timer", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
        // Versions before 0.3.0 had a second notification, for the time with no rest.
        manager.deleteNotificationChannel("listening")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val state = app.session.state
        // Android needs startForeground() after each start, also when the rest is over already.
        show(state.value)
        watch?.cancel()
        watch = scope.launch {
            state.takeWhile { it.rest is Rest.Running }.collect(::show)
            // Only when no newer start waits: that one needs its own startForeground().
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /** Goes to the foreground with the countdown of [s]. A refusal of Android costs only the notification. */
    private fun show(s: State) {
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Rest")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_STOPWATCH)
            // The countdown has no private data: show it on the lock screen too.
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        val r = s.rest
        if (r is Rest.Running) {
            builder.setContentText(if (s.link == Link.READY) null else s.link.label())
                .setWhen(System.currentTimeMillis() + r.endsAt - SystemClock.elapsedRealtime())
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                // At once: a short rest must not end before Android shows its countdown.
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            if (Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) builder.setRequestPromotedOngoing(true)
        }
        runCatching { startForeground(ID, builder.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) }
            .onFailure { Log.w(TAG, it.javaClass.name) }
    }

    companion object {
        private const val TAG = "Whoops"
        private const val CHANNEL = "rest"
        private const val ID = 1

        /**
         * A rest started. Also from the background: Android permits that to an app with a linked strap (DESIGN §6).
         * When Android refuses, the rest runs with no notification.
         */
        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, RestService::class.java)) }
                .onFailure { Log.w(TAG, it.javaClass.name) }
        }
    }
}

/** The link state for the user. */
fun Link.label(): String = when (this) {
    Link.OFF -> "Off"
    Link.NO_PERMISSION -> "Nearby devices permission needed"
    Link.BLUETOOTH_OFF -> "Bluetooth is off"
    Link.NOT_FOUND -> "No WHOOP found. Open the WHOOP app"
    Link.NOT_PAIRED -> "Not paired. Pair it in the WHOOP app"
    Link.UNSUPPORTED -> "Not a WHOOP 5.0 or MG"
    Link.CONNECTING -> "Connecting…"
    Link.READY -> "Connected"
}

/** 90 → "1:30". */
fun clock(seconds: Int): String = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)

/** 90 → "1 minute 30 seconds", for the screen reader. */
fun spoken(seconds: Int): String = listOf(seconds / 60 to "minute", seconds % 60 to "second")
    .filter { it.first > 0 }.joinToString(" ") { (n, unit) -> if (n == 1) "1 $unit" else "$n ${unit}s" }.ifEmpty { "0 seconds" }
