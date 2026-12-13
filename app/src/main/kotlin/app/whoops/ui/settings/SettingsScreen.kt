package app.whoops.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.whoops.BuildConfig
import app.whoops.app
import app.whoops.strap.Buzz
import app.whoops.ui.Bar
import app.whoops.ui.GroupItem
import app.whoops.ui.ItemRow
import app.whoops.ui.SectionTitle
import app.whoops.ui.SwitchItem
import app.whoops.ui.nav.Navigator

@Composable
fun SettingsScreen(nav: Navigator) {
    val context = LocalContext.current
    val app = context.app
    val s by app.prefs.state.collectAsStateWithLifecycle()
    // "start" or "end": the buzz whose dialog is open.
    var picking by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(topBar = { Bar("Settings", onBack = nav::back) }) { padding ->
        // The bottom inset goes inside the scroll, so that the last item scrolls clear of the navigation bar.
        val dir = LocalLayoutDirection.current
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), start = padding.calculateStartPadding(dir), end = padding.calculateEndPadding(dir))
                .verticalScroll(rememberScrollState()).padding(bottom = 32.dp + padding.calculateBottomPadding()),
        ) {
            SectionTitle("Tap")
            SwitchItem(
                0, 1, "Double double tap", s.twice,
                onChange = { on -> app.prefs.update { it.copy(twice = on) } },
                subtitle = "Two double taps in 3 s start a rest. Fewer false starts.",
            )

            SectionTitle("Buzz")
            GroupItem(0, 2, onClick = { picking = "start" }) { ItemRow("Rest starts", s.start.label) }
            GroupItem(1, 2, onClick = { picking = "end" }) { ItemRow("Rest ends", s.end.label) }

            SectionTitle("About")
            GroupItem(0, 2) { ItemRow("Version", BuildConfig.VERSION_NAME) }
            GroupItem(1, 2) { ItemRow("Licence", "GPL-3.0") }
        }
    }

    when (picking) {
        "start" -> BuzzDialog("Rest starts", Buzz.starts, s.start, onDismiss = { picking = null }) { b ->
            app.prefs.update { it.copy(start = b) }
            app.session.preview(b)
        }
        "end" -> BuzzDialog("Rest ends", Buzz.ends, s.end, onDismiss = { picking = null }) { b ->
            app.prefs.update { it.copy(end = b) }
            app.session.preview(b)
        }
    }
}

/** A choice of vibrations. Each choice plays once on the strap (or on the phone), so the user can feel it. */
@Composable
private fun BuzzDialog(title: String, options: List<Buzz>, selected: Buzz, onDismiss: () -> Unit, onPick: (Buzz) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup()) {
                for (b in options) {
                    Row(
                        Modifier.fillMaxWidth().height(56.dp).selectable(selected = b == selected, role = Role.RadioButton) { onPick(b) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = b == selected, onClick = null)
                        Spacer(Modifier.width(16.dp))
                        Text(b.label)
                    }
                }
            }
        },
    )
}
