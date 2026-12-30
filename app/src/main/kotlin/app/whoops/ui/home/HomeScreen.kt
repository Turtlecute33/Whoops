package app.whoops.ui.home

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.whoops.app
import app.whoops.data.Settings
import app.whoops.rest.Rest
import app.whoops.rest.clock
import app.whoops.rest.label
import app.whoops.rest.spoken
import app.whoops.strap.Link
import app.whoops.strap.Presence
import app.whoops.ui.Bar
import app.whoops.ui.Icons
import app.whoops.ui.SwitchItem
import app.whoops.ui.confirm
import app.whoops.ui.nav.Navigator
import app.whoops.ui.nav.Route
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val PRESETS = listOf(60, 90, 120, 180, 300)

@Composable
fun HomeScreen(nav: Navigator) {
    val context = LocalContext.current
    val app = context.app
    val haptics = LocalHapticFeedback.current
    val state by app.session.state.collectAsStateWithLifecycle()
    val settings by app.prefs.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var startAfterGrant by rememberSaveable { mutableStateOf(false) }

    /** Shows a message in place of an older one. */
    fun say(message: String, action: String? = null, onAction: () -> Unit = {}) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(message, action, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) onAction()
        }
    }

    fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (granted(Manifest.permission.BLUETOOTH_CONNECT)) {
            snackbar.currentSnackbarData?.dismiss()
            app.turnOn()
            if (startAfterGrant) app.session.start()
        } else {
            app.prefs.update { it.copy(on = false) }
            say("Whoops needs the Nearby devices permission to reach the WHOOP", "Settings") {
                val uri = Uri.fromParts("package", context.packageName, null)
                runCatching { context.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)) }
            }
        }
        startAfterGrant = false
    }

    /** Turns listening on; asks for the permissions first when they are missing. */
    fun enable(thenStart: Boolean) {
        val missing = listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS).filterNot(::granted)
        if (missing.isEmpty()) {
            app.turnOn()
            if (thenStart) app.session.start()
        } else {
            // The answer turns listening on. Whoops works without the notification permission, with no countdown.
            startAfterGrant = thenStart
            permissions.launch(missing.toTypedArray())
        }
    }

    // The strap works: ask the user once to link it to Whoops. Then Android keeps Whoops running near the strap,
    // with no notification (DESIGN §6). Without the link, Whoops would hear a double tap only while it is open. Android
    // can take its dialog away with no answer (a call, a new theme): then ask again when the user comes back.
    val dialog = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {}
    val address = state.address
    LifecycleStartEffect(address) {
        if (address != null && address !in Presence.addresses(context)) {
            Presence.link(app, address, onDialog = { dialog.launch(IntentSenderRequest.Builder(it).build()) }) { refused ->
                if (refused) app.turnOff()
                say("Whoops needs the link to the WHOOP to hear a double tap in the background")
            }
        }
        onStopOrDispose {}
    }

    Scaffold(
        topBar = {
            Bar("Whoops") {
                IconButton(onClick = { nav.go(Route.Settings) }) { Icon(Icons.Settings, contentDescription = "Settings") }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val running = state.rest as? Rest.Running
        Column(
            Modifier.fillMaxSize().padding(padding).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val link = if (settings.on && state.link == Link.OFF) Link.CONNECTING else state.link
            val problem = settings.on && link in PROBLEMS
            SwitchItem(
                0, 1, "WHOOP", settings.on,
                onChange = { on -> if (on) enable(thenStart = false) else app.turnOff() },
                subtitle = if (settings.on) link.label() else "Off",
                subtitleColor = if (problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // This part scrolls in a short window, so that Start and Stop always stay on the screen.
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Dial(running, settings.seconds)
                Spacer(Modifier.height(32.dp))
                Length(settings.seconds, enabled = running == null) { s -> app.prefs.update { it.copy(seconds = s) } }
            }
            Button(
                onClick = {
                    haptics.confirm()
                    when {
                        running != null -> app.session.stop()
                        settings.on -> app.session.start()
                        else -> enable(thenStart = true)
                    }
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(ButtonDefaults.LargeContainerHeight),
                contentPadding = ButtonDefaults.LargeContentPadding,
            ) {
                Icon(if (running != null) Icons.Stop else Icons.Play, contentDescription = null, modifier = Modifier.size(ButtonDefaults.LargeIconSize))
                Spacer(Modifier.width(ButtonDefaults.LargeIconSpacing))
                Text(if (running != null) "Stop" else "Start", style = ButtonDefaults.textStyleFor(ButtonDefaults.LargeContainerHeight))
            }
        }
    }
}

private val PROBLEMS = setOf(Link.NO_PERMISSION, Link.BLUETOOTH_OFF, Link.NOT_FOUND, Link.NOT_PAIRED, Link.UNSUPPORTED)

/** The ring and the time: the rest length when idle, the time left during a rest. */
@Composable
private fun Dial(running: Rest.Running?, seconds: Int) {
    // A new value for each rest: with an old one, the first frame would show a wrong time.
    var now by remember(running) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(running) {
        // One read for each frame, only during a rest and only while the screen is visible.
        if (running != null) while (isActive) withFrameMillis { now = SystemClock.elapsedRealtime() }
    }
    val left by remember(running, seconds) {
        derivedStateOf {
            if (running == null) seconds else ((running.endsAt - now + 999) / 1000).toInt().coerceAtLeast(0)
        }
    }
    val stroke = with(LocalDensity.current) { Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round) }
    Box(
        // One item for the screen reader. It reads a new length aloud, but not each second of a rest.
        Modifier.size(272.dp).clearAndSetSemantics {
            contentDescription = if (running == null) "Rest length ${spoken(left)}" else "${spoken(left)} left"
            if (running == null) liveRegion = LiveRegionMode.Polite
        },
        contentAlignment = Alignment.Center,
    ) {
        CircularWavyProgressIndicator(
            progress = {
                if (running == null) 1f else ((running.endsAt - now).toFloat() / running.totalMs).coerceIn(0f, 1f)
            },
            modifier = Modifier.fillMaxSize(),
            stroke = stroke,
            trackStroke = stroke,
        )
        Text(
            clock(left),
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 76.sp, fontFeatureSettings = "tnum"),
            textAlign = TextAlign.Center,
        )
    }
}

/** The rest length: steps of 15 seconds and five presets. */
@Composable
private fun Length(seconds: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onChange((seconds - Settings.STEP_SECONDS).coerceAtLeast(Settings.MIN_SECONDS))
                },
                enabled = enabled && seconds > Settings.MIN_SECONDS,
                modifier = Modifier.size(56.dp),
            ) { Icon(Icons.Remove, contentDescription = "15 seconds less") }
            FilledTonalIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onChange((seconds + Settings.STEP_SECONDS).coerceAtMost(Settings.MAX_SECONDS))
                },
                enabled = enabled && seconds < Settings.MAX_SECONDS,
                modifier = Modifier.size(56.dp),
            ) { Icon(Icons.Add, contentDescription = "15 seconds more") }
        }
        Spacer(Modifier.height(16.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            PRESETS.forEachIndexed { i, s ->
                SegmentedButton(
                    selected = seconds == s,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onChange(s)
                    },
                    shape = SegmentedButtonDefaults.itemShape(i, PRESETS.size),
                    enabled = enabled,
                    // No check mark: with it, "1:30" does not fit in a fifth of a narrow phone.
                    icon = {},
                ) { Text(clock(s), Modifier.semantics { contentDescription = spoken(s) }) }
            }
        }
    }
}
