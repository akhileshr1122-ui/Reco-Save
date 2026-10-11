package com.haloapps.reco.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.collectAsState
import com.haloapps.reco.ui.RecoViewModel
import com.haloapps.reco.util.Permissions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(vm: RecoViewModel) {
    val ctx = LocalContext.current
    val scroll = rememberScrollState()

    // Recompute permission status whenever the user comes back from a Settings screen.
    var refresh by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val notif = remember(refresh) { Permissions.notificationAccess(ctx) }
    val post = remember(refresh) { Permissions.postNotifications(ctx) }
    val mediaOk = remember(refresh) { Permissions.mediaAccess(ctx) }
    val battery = remember(refresh) { Permissions.batteryUnrestricted(ctx) }

    val postLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importExports(uris)
    }

    val importStatus by vm.importStatus.collectAsState()
    var saveMedia by remember { mutableStateOf(vm.prefs.saveMedia) }
    var alertOnDelete by remember { mutableStateOf(vm.prefs.alertOnDelete) }
    var confirmClear by remember { mutableStateOf(false) }
    val msgCount by vm.messageCount.collectAsState()
    val mediaCount by vm.mediaCount.collectAsState()

    fun open(i: Intent) = runCatching { ctx.startActivity(i) }

    Scaffold(topBar = { CenterAlignedTopAppBar(title = { Text("More", fontWeight = FontWeight.Bold) }) }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(scroll)) {

            SectionTitle("Setup")
            PermissionRow(
                "Notification access", "Lets Reco save incoming messages. This is the main switch.",
                notif, "Open",
            ) { open(Permissions.notificationAccessIntent()) }

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                PermissionRow(
                    "Show alerts", "Lets Reco alert you when a saved message is deleted.",
                    post, "Allow",
                ) { postLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
            }
            PermissionRow(
                "All files access", "Lets Reco keep copies of WhatsApp photos, videos and voice notes.",
                mediaOk, "Open",
            ) { open(Permissions.mediaAccessIntent(ctx)) }
            PermissionRow(
                "Run in background", "Stops Android from pausing Reco, so messages are not missed.",
                battery, "Open",
            ) { open(Permissions.batteryIntent(ctx)) }

            SectionTitle("Import a chat you already have")
            InfoCard(
                "In WhatsApp, open a chat → ⋮ → More → Export chat → Without media. Share the .txt to Reco, or save it and pick it here. This brings in messages you already read, which notifications never see.",
            )
            Button(
                onClick = { importLauncher.launch(arrayOf("text/plain", "application/zip", "*/*")) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) { Text("Pick exported chat (.txt)") }
            importStatus?.let {
                Text(it, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }

            SectionTitle("Settings")
            ToggleRow("Save media copies", "Keep copies of received photos, videos and voice notes", saveMedia) {
                saveMedia = it; vm.prefs.saveMedia = it; if (it) vm.rescanMedia()
            }
            ToggleRow("Alert on deletion", "Notify me when a saved message is deleted", alertOnDelete) {
                alertOnDelete = it; vm.prefs.alertOnDelete = it
            }
            OutlinedButton(onClick = { vm.rescanMedia() }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text("Scan for media now")
            }

            SectionTitle("Storage")
            InfoCard("$msgCount messages and $mediaCount media files saved on this phone. Reco keeps everything on-device; nothing is uploaded.")
            TextButton(onClick = { confirmClear = true }, modifier = Modifier.padding(horizontal = 12.dp)) {
                Text("Clear all saved data", color = MaterialTheme.colorScheme.error)
            }

            SectionTitle("About")
            InfoCard(
                "Reco saves incoming WhatsApp messages so you keep ones the sender deletes. It can't recover messages from before it was installed, or messages you delete yourself. Not affiliated with WhatsApp or Meta.",
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear all saved data?") },
            text = { Text("This permanently removes every saved message and media copy from this phone. It can't be undone.") },
            confirmButton = { TextButton(onClick = { vm.clearAll(); confirmClear = false }) { Text("Clear", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun InfoCard(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
private fun ToggleRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
}
