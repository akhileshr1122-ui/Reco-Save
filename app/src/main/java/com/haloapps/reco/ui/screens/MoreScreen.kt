package com.haloapps.reco.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haloapps.reco.ui.RecoViewModel
import com.haloapps.reco.ui.theme.Reco
import com.haloapps.reco.util.Permissions

@Composable
fun MoreScreen(vm: RecoViewModel) {
    val ctx = LocalContext.current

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
    val smsOk = remember(refresh) { Permissions.smsAccess(ctx) }
    val contactsOk = remember(refresh) { Permissions.contactsAccess(ctx) }
    var smsBlocked by remember { mutableStateOf(false) }
    val screenOn = remember(refresh) { Permissions.screenReader(ctx) }
    var recording by remember(refresh) { mutableStateOf(System.currentTimeMillis() < vm.prefs.layoutRecordUntil) }
    // Recording stops by itself after 2 minutes: flip the switch back when it does.
    LaunchedEffect(recording) {
        if (recording) {
            val left = vm.prefs.layoutRecordUntil - System.currentTimeMillis()
            if (left > 0) delay(left)
            recording = false
        }
    }
    val scope = rememberCoroutineScope()

    val postLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        refresh++
        if (result.values.all { it }) {
            vm.syncSms()
        } else {
            smsBlocked = true
        }
    }
    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        refresh++
        if (ok) vm.syncSms()
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importExports(uris)
    }

    val importStatus by vm.importStatus.collectAsState()
    val apps by vm.pickerApps.collectAsStateWithLifecycle()
    val blocked by vm.blocked.collectAsStateWithLifecycle()
    var saveMedia by remember { mutableStateOf(vm.prefs.saveMedia) }
    var alertOnDelete by remember { mutableStateOf(vm.prefs.alertOnDelete) }
    var confirmClear by remember { mutableStateOf(false) }
    val msgCount by vm.messageCount.collectAsState()
    val mediaCount by vm.mediaCount.collectAsState()

    fun open(i: Intent) = runCatching { ctx.startActivity(i) }
    /** Opens a Settings page and says which switch to use there. */
    fun openTo(i: Intent, hint: String) {
        if (open(i).isSuccess) android.widget.Toast.makeText(ctx, hint, android.widget.Toast.LENGTH_LONG).show()
    }
    val tiramisu = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU

    Column(Modifier.fillMaxSize().background(Reco.Grouped).verticalScroll(rememberScrollState())) {
        LargeTitle("More", background = Reco.Grouped)

        SectionHeader("Text messages")
        Section {
            PermissionRow(
                "Read text messages", "Saves every SMS, including OTP codes, and your whole inbox.", smsOk,
                onTurnOff = { openTo(Permissions.appInfoIntent(ctx), "Tap Permissions → SMS → Don't allow.") },
            ) {
                smsLauncher.launch(Permissions.SMS)
            }
            PermissionRow(
                "Contact names", "Shows names instead of numbers. Optional.", contactsOk, divider = smsBlocked && !smsOk,
                onTurnOff = { openTo(Permissions.appInfoIntent(ctx), "Tap Permissions → Contacts → Don't allow.") },
            ) {
                contactsLauncher.launch(android.Manifest.permission.READ_CONTACTS)
            }
            if (smsBlocked && !smsOk) {
                SettingRow("Open Reco's App info", titleColor = Reco.Blue, divider = false, onClick = { open(Permissions.appInfoIntent(ctx)) })
            }
        }
        SectionFooter(
            if (smsBlocked && !smsOk) "Android blocked this because Reco wasn't installed from the Play Store. In App info, tap ⋮ (top right) → Allow restricted settings, then come back and switch it on again."
            else "Android hides OTP codes from notifications, so Reco reads texts straight from your inbox. Everything stays on this phone."
        )

        SectionHeader("Chats on screen")
        Section {
            PermissionRow(
                "Read open chats", "Saves messages you read inside WhatsApp, Instagram, Facebook, Teams and more, plus your replies.",
                screenOn,
                onTurnOff = {
                    if (com.haloapps.reco.capture.ScreenReaderService.turnOff()) {
                        scope.launch { delay(400); refresh++ }
                    } else {
                        openTo(Permissions.accessibilityIntent(), "Tap Installed apps → Reco → turn it off.")
                    }
                },
            ) { open(Permissions.accessibilityIntent()) }
            SettingRow(
                "Record app layouts",
                if (recording) "Recording… open a chat in each app. Stops by itself after 2 minutes."
                else "Keeps each chat app's screen and notifications for 2 minutes.",
                trailing = {
                    IosSwitch(recording) { on ->
                        if (on) {
                            clearLayouts(ctx)
                            vm.prefs.layoutRecordUntil = System.currentTimeMillis() + 2 * 60 * 1000L
                        } else {
                            vm.prefs.layoutRecordUntil = 0L
                        }
                        recording = on
                    }
                },
            )
            SettingRow("Share recorded layouts", titleColor = Reco.Blue, divider = false, onClick = { shareLayouts(ctx) })
        }
        SectionFooter(
            if (screenOn) "Open a chat and scroll up to save older messages. If an app's chats don't appear in Reco, switch on Record app layouts, open a chat in that app, then share the layouts so the reader can be tuned. They include the messages on screen and stay on this phone unless you share them."
            else "Turn on: Settings → Accessibility → Installed apps → Reco. If it's greyed out, open App info → ⋮ → Allow restricted settings first."
        )

        SectionHeader("Setup")
        Section {
            PermissionRow(
                "Notification access", "Saves messages from your chat apps. The main switch.", notif,
                onTurnOff = { openTo(Permissions.notificationAccessDetailIntent(ctx), "Turn off Reco's notification access.") },
            ) {
                open(Permissions.notificationAccessIntent())
            }
            if (tiramisu) {
                PermissionRow(
                    "Show alerts", "Tells you when a saved message is deleted.", post,
                    onTurnOff = { openTo(Permissions.appNotificationSettingsIntent(ctx), "Turn off Allow notifications.") },
                ) {
                    postLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            PermissionRow(
                "All files access", "Keeps copies of WhatsApp photos, videos and voice notes.", mediaOk,
                onTurnOff = { openTo(Permissions.mediaAccessIntent(ctx), "Turn off Allow access to manage all files.") },
            ) {
                open(Permissions.mediaAccessIntent(ctx))
            }
            PermissionRow(
                "Run in background", "Stops Android pausing Reco, so nothing is missed.", battery, divider = false,
                onTurnOff = { openTo(Permissions.appInfoIntent(ctx), "Tap Battery → Optimized.") },
            ) {
                open(Permissions.batteryIntent(ctx))
            }
        }

        SectionHeader("Apps to save")
        Section {
            if (apps.isEmpty()) {
                SettingRow("No chat apps found yet", divider = false)
            }
            apps.forEachIndexed { i, a ->
                SettingRow(
                    title = a.name,
                    leading = { AppIcon(a.pkg, 28.dp) },
                    divider = i < apps.lastIndex,
                    trailing = { IosSwitch(a.pkg !in blocked) { on -> vm.setAppEnabled(a.pkg, on) } },
                )
            }
        }
        SectionFooter("Reco saves chat notifications from WhatsApp, SMS and any other messaging app. Switch off an app to stop saving it; messages already saved stay.")

        SectionHeader("WhatsApp")
        Section {
            SettingRow(
                "Save media copies", "Photos, videos and voice notes",
                trailing = { IosSwitch(saveMedia) { saveMedia = it; vm.prefs.saveMedia = it; if (it) vm.rescanMedia() } },
            )
            SettingRow("Scan for media now", titleColor = Reco.Blue, onClick = { vm.rescanMedia() })
            SettingRow(
                "Import exported chat (.txt)", titleColor = Reco.Blue, divider = false,
                onClick = { importLauncher.launch(arrayOf("text/plain", "application/zip", "*/*")) },
            )
        }
        SectionFooter(importStatus ?: "In WhatsApp: open a chat → ⋮ → More → Export chat → Without media. This adds messages you read in the app, which never made a notification.")

        SectionHeader("Alerts")
        Section {
            SettingRow(
                "Alert on deletion", "Notify me when a saved message is deleted", divider = false,
                trailing = { IosSwitch(alertOnDelete) { alertOnDelete = it; vm.prefs.alertOnDelete = it } },
            )
        }

        SectionHeader("Storage")
        Section {
            SettingRow("Saved messages", trailing = { Text("$msgCount", fontSize = 17.sp, color = Reco.Secondary) })
            SettingRow("Saved media", trailing = { Text("$mediaCount", fontSize = 17.sp, color = Reco.Secondary) })
            SettingRow("Clear all saved data", titleColor = Reco.Red, divider = false, onClick = { confirmClear = true })
        }
        SectionFooter("Everything stays on this phone; nothing is uploaded.")

        SectionHeader("About")
        Section {
            SettingRow("Reco", "Saves incoming messages from your chat apps' notifications, so you keep ones the sender deletes. It can't recover messages from before it was installed, or ones you delete yourself.", divider = false)
        }
        Spacer(Modifier.height(32.dp))
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear all saved data?") },
            text = { Text("This permanently removes every saved message and media copy from this phone. It can't be undone.") },
            confirmButton = { TextButton(onClick = { vm.clearAll(); confirmClear = false }) { Text("Clear", color = Reco.Red) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
            containerColor = Reco.White,
        )
    }
}

/** Starts a recording afresh, so old layouts don't get mixed in with the new ones. */
private fun clearLayouts(ctx: android.content.Context) {
    val dir = java.io.File(ctx.filesDir, com.haloapps.reco.capture.ScreenReaderService.LAYOUT_DIR)
    dir.listFiles()?.forEach { runCatching { it.delete() } }
}

/** Shares the recorded screen layouts (one text file per chat app). */
private fun shareLayouts(ctx: android.content.Context) {
    val dir = java.io.File(ctx.filesDir, com.haloapps.reco.capture.ScreenReaderService.LAYOUT_DIR)
    val files = dir.listFiles()?.filter { it.isFile && it.length() > 0 }.orEmpty()
    if (files.isEmpty()) {
        android.widget.Toast.makeText(ctx, "No layouts yet. Switch on Record app layouts, then open a chat in each app.", android.widget.Toast.LENGTH_LONG).show()
        return
    }
    val uris = ArrayList(files.map { androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", it) })
    val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "text/plain"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { ctx.startActivity(Intent.createChooser(send, "Share layouts").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
