package com.paisacid.app.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.paisacid.app.SessionModel
import com.paisacid.app.core.design.*
import com.paisacid.app.core.model.Ledger
import java.time.LocalDate

@Composable
fun SettingsScreen(
    session: SessionModel, ledger: Ledger, status: String,
    onSync: () -> Unit, onResolve: (String, Boolean) -> Unit, onExport: (android.net.Uri) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val guest = session.guest
    var logout by rememberSaveable { mutableStateOf(false) }
    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        it?.let(onExport)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp, 10.dp, 18.dp, 26.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)) {
        CaseTitle("Agency files", "Settings")
        Paper(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().background(Olive).crosshatch().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(17.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(83.dp).rotate(-5f).background(Cream).border(1.dp, Ink)
                    .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 11.dp)) {
                    Detective(Modifier.fillMaxWidth().background(Brass.copy(.4f)))
                    Box(Modifier.align(Alignment.TopCenter).offset(y = (-9).dp).rotate(8f)
                        .size(38.dp, 14.dp).background(Brass.copy(.84f)))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FileStamp(if (guest) "Local only" else "Signed in", color = Gold)
                    Text(if (guest) "Local casebook" else "Cloud casebook",
                        style = MaterialTheme.typography.headlineSmall, color = Cream)
                    Text(if (guest) "On this device only" else status,
                        style = MaterialTheme.typography.bodyMedium, color = Cream)
                }
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (guest) {
                    Text("Anyone using this device can open the local casebook. It stays separate from cloud accounts. Export your entries before uninstalling.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                } else {
                    session.account?.email?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                    OutlinedButton(onClick = onSync, shape = RoundedCornerShape(5.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Icon(Icons.Outlined.Sync, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Sync now")
                    }
                    TextButton(enabled = !session.busy, onClick = session::reset) { Text("Send password reset email") }
                }
                session.message?.let { Text(it) }
                session.error?.let { Text(it, color = colors.error) }
                if (session.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        if (!guest && ledger.conflicts > 0) ConflictPanel(ledger, onResolve)
        Kicker("Preferences")
        Column(Modifier.fillMaxWidth().background(colors.surface).border(1.dp, colors.outlineVariant)) {
            Setting("Dark theme", Icons.Outlined.DarkMode, session.dark, session::setDarkMode)
            Perforation(Modifier.padding(horizontal = 14.dp))
            Setting("Animations", Icons.Outlined.AutoAwesome, session.motion, session::setAnimations)
            Perforation(Modifier.padding(horizontal = 14.dp))
            Setting("Sound effects", Icons.AutoMirrored.Outlined.VolumeUp, session.sound, session::setEffects)
        }
        Kicker("Transaction archive")
        Text("CSV includes every entry and note in plain text. Save it somewhere private.",
            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        Button(onClick = { createFile.launch("paisa-cid-${LocalDate.now()}.csv") },
            enabled = ledger.entries.isNotEmpty(), shape = RoundedCornerShape(5.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Outlined.FileDownload, null)
            Spacer(Modifier.width(8.dp))
            Text("Export CSV (${ledger.entries.size})")
        }
        Perforation()
        TextButton(enabled = !session.busy, onClick = { logout = true },
            modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Icon(Icons.Outlined.Lock, null, tint = colors.secondary)
            Spacer(Modifier.width(8.dp))
            Text(if (guest) "Close local casebook" else "Log out", color = colors.secondary)
        }
    }
    if (logout) AlertDialog(
        onDismissRequest = { logout = false },
        title = { Text(if (guest) "Close casebook?" else "Log out?") },
        text = { Text(when {
            guest -> "Reopen the local casebook on this device to see your entries again."
            ledger.pending > 0 -> "${ledger.pending} changes haven’t synced. They’ll stay on this device until you sign in to this account again. Uninstalling first will erase them."
            else -> "Your local records will remain available to this account when you sign back in."
        }) },
        confirmButton = { TextButton(onClick = { logout = false; session.signOut() }) {
            Text(when {
                guest -> "Close"
                ledger.pending > 0 -> "Keep changes and log out"
                else -> "Log out"
            })
        } },
        dismissButton = { TextButton(onClick = { logout = false }) { Text("Cancel") } }
    )
}

@Composable
private fun Setting(label: String, icon: ImageVector, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange)
        .padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), if (checked) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked, onCheckedChange = null)
    }
}
