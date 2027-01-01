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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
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
    val local = !session.configured
    var logout by rememberSaveable { mutableStateOf(false) }
    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        it?.let(onExport)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp, 10.dp, 18.dp, 26.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)) {
        CaseTitle("Agency files", "Settings")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.surface)) {
            Row(Modifier.fillMaxWidth().background(Midnight).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
                Detective(Modifier.size(74.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(if (local) "Device account" else "Cloud casebook",
                        style = MaterialTheme.typography.headlineSmall, color = Frost)
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(if (local) Icons.Outlined.PhoneAndroid else Icons.Outlined.CloudQueue, null,
                            Modifier.size(16.dp), Periwinkle)
                        Text(if (local) "On this device only" else status,
                            style = MaterialTheme.typography.bodyMedium, color = Periwinkle)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant.copy(.6f))
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (local) {
                    Text(session.registeredEmail.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    if (session.cloudAvailable) {
                        Text("For automatic split requests, log out and choose “Use cloud account”. Your device entries stay separate.",
                            style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                    }
                    Text("Your casebook and saved people stay on this phone. Keep your password safe. This account has no email recovery. Uninstalling deletes local data.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                } else {
                    session.account?.email?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                    OutlinedButton(onClick = onSync, shape = RoundedCornerShape(12.dp),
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
        if (!local && ledger.conflicts > 0) ConflictPanel(ledger, onResolve)
        Kicker("Preferences")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.surface)) {
            Setting("Dark theme", Icons.Outlined.DarkMode, session.dark, session::setDarkMode)
            HorizontalDivider(Modifier.padding(start = 62.dp, end = 14.dp), color = colors.outlineVariant.copy(.65f))
            Setting("Animations", Icons.Outlined.AutoAwesome, session.motion, session::setAnimations)
            HorizontalDivider(Modifier.padding(start = 62.dp, end = 14.dp), color = colors.outlineVariant.copy(.65f))
            Setting("Sound effects", Icons.AutoMirrored.Outlined.VolumeUp, session.sound, session::setEffects)
        }
        Kicker("Transaction archive")
        Text("CSV includes every entry and note in plain text. Save it somewhere private.",
            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        Button(onClick = { createFile.launch("paisa-cid-${LocalDate.now()}.csv") },
            enabled = ledger.entries.isNotEmpty(), shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
            Icon(Icons.Outlined.FileDownload, null)
            Spacer(Modifier.width(8.dp))
            Text("Export CSV (${ledger.entries.size})", style = MaterialTheme.typography.titleMedium)
        }
        TextButton(enabled = !session.busy, onClick = { logout = true },
            modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Icon(Icons.Outlined.Lock, null, tint = colors.secondary)
            Spacer(Modifier.width(8.dp))
            Text("Log out", color = colors.secondary)
        }
    }
    if (logout) AlertDialog(
        onDismissRequest = { logout = false },
        title = { Text("Log out?") },
        text = { Text(when {
            local -> "Your entries and saved people will remain on this phone. You’ll need your password to log in again."
            ledger.pending > 0 -> "${ledger.pending} changes haven’t synced. They’ll stay on this device until you sign in to this account again. Uninstalling first will erase them."
            else -> "Your local records will remain available to this account when you sign back in."
        }) },
        confirmButton = { TextButton(modifier = Modifier.testTag("confirm_logout"),
            onClick = { logout = false; session.signOut() }) {
            Text(when {
                !local && ledger.pending > 0 -> "Keep changes and log out"
                else -> "Log out"
            })
        } },
        dismissButton = { TextButton(onClick = { logout = false }) { Text("Cancel") } }
    )
}

@Composable
private fun Setting(label: String, icon: ImageVector, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange)
        .padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        Box(Modifier.size(36.dp).background(tint.copy(.11f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint)
        }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked, onCheckedChange = null)
    }
}
