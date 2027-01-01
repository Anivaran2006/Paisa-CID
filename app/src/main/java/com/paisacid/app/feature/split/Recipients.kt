package com.paisacid.app.feature.split

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.paisacid.app.core.design.Kicker
import com.paisacid.app.domain.*
import java.util.Locale

private val fieldShape = RoundedCornerShape(14.dp)

@Composable
internal fun RecipientPicker(
    recipients: List<Recipient>, targets: List<SplitPart>, busy: Boolean, error: String?,
    onSave: (Recipient) -> Unit, onDelete: (Recipient) -> Unit,
    onAssign: (List<Int>, List<String>) -> Unit, onDismiss: () -> Unit,
    collect: Boolean, usedEmails: Set<String>
) {
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var picks by rememberSaveable { mutableStateOf(listOf<String>()) }
    val scroll = rememberLazyListState()
    val editing = if (editingId == "") Recipient("", "", "", "") else recipients.find { it.id == editingId }
    val single = targets.singleOrNull()
    val managing = targets.isEmpty()
    // Keep selection order independent of alphabetical sorting, search and edits.
    val byId = recipients.associateBy { it.id }
    fun usable(person: Recipient) = if (collect)
        validRecipientEmail(person.email) && person.email !in usedEmails else validUpiId(person.upiId)
    val selected = picks.mapNotNull { byId[it] }.filter(::usable)
        .distinctBy { if (collect) it.email else it.id }.take(targets.size).map { it.id }
    val visible = recipients.filter {
        it.name.contains(query.trim(), true) || it.email.contains(query.trim(), true) ||
            it.upiId.contains(query.trim(), true) || it.mobile.contains(query.trim())
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    fun close() {
        if (busy) return
        if (editing == null) onDismiss() else editingId = null
    }
    fun assign(ids: List<String>) {
        onAssign(targets.take(ids.size).map { it.index }, ids)
        onDismiss()
    }
    LaunchedEffect(query) { if (query.isNotEmpty()) scroll.scrollToItem(0) }
    Dialog(onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val focus = LocalFocusManager.current
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
            contentAlignment = Alignment.Center) {
            Surface(Modifier.widthIn(max = 520.dp).fillMaxWidth(), shape = RoundedCornerShape(22.dp),
                color = colors.surfaceContainer, border = BorderStroke(1.dp, colors.outlineVariant)) {
                if (editing != null) {
                    RecipientEditor(editing, recipients, busy, error, collect, onSave,
                        onDelete = { onDelete(editing); editingId = null },
                        onClose = { editingId = null; query = "" })
                } else {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (managing) "People" else if (collect) "Payers" else "Recipients",
                                Modifier.weight(1f).semantics { heading() }, style = type.titleLarge)
                            TextButton(onClick = { editingId = "" }, enabled = !busy,
                                modifier = Modifier.testTag("recipientAdd")) {
                                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                                Text("Add")
                            }
                            IconButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.testTag("recipientClose")) {
                                Icon(Icons.Outlined.Close, "Close recipients")
                            }
                        }
                        if (recipients.size > 4 || query.isNotEmpty()) {
                            OutlinedTextField(
                                value = query, onValueChange = { if (it.length <= 128) query = it },
                                modifier = Modifier.fillMaxWidth().testTag("recipientSearch"), shape = fieldShape,
                                singleLine = true, placeholder = { Text("Name, mobile, email or UPI ID") },
                                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                                trailingIcon = {
                                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                        Icon(Icons.Outlined.Close, "Clear search")
                                    }
                                }
                            )
                        }
                        LazyColumn(Modifier.weight(1f, fill = false).testTag("recipientList"), state = scroll,
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                Text(when {
                                    recipients.isEmpty() && collect -> "Add each payer’s name, mobile number and PAISA CID login email."
                                    recipients.isEmpty() -> "Tap Add to save a name, mobile number and UPI ID on this device."
                                    managing -> "Saved on this device. Tap a person to edit their details."
                                    collect && single != null -> "Choose who pays part ${single.index} · ${money(single.paise)}."
                                    collect -> "Choose up to ${targets.size} payers in order. Check each login email and amount before sending."
                                    single != null -> "Choose a recipient for part ${single.index} · ${money(single.paise)}."
                                    else -> "Select up to ${targets.size} people in order, starting with part ${targets.first().index}. Only selected parts will change."
                                }, color = colors.onSurfaceVariant, style = type.bodyMedium)
                            }
                            if (error != null) item { RecipientProblem(error) }
                            if (visible.isEmpty() && recipients.isNotEmpty()) item { Text("No matches") }
                            items(visible, key = { it.id }) { person ->
                                val target = targets.getOrNull(selected.indexOf(person.id))
                                val canPick = single != null || selected.size < targets.size || target != null
                                val existing = targets.filter { it.recipient?.id == person.id }
                                val edit = { editingId = person.id }
                                val unavailable = when {
                                    managing -> null
                                    !collect && !usable(person) -> "Edit to add a UPI ID"
                                    collect && person.email in usedEmails -> "Already assigned"
                                    collect && !usable(person) -> "Edit to add a login email"
                                    collect && target == null && selected.any { byId[it]?.email == person.email } ->
                                        "Email already selected"
                                    else -> null
                                }
                                RecipientRow(person, target, existing, !busy, managing || canPick && unavailable == null,
                                    unavailable, edit) {
                                    if (managing) edit() else {
                                        focus.clearFocus()
                                        picks = when {
                                            target != null -> selected - person.id
                                            single != null -> listOf(person.id)
                                            else -> selected + person.id
                                        }
                                        query = ""
                                    }
                                }
                            }
                        }
                        if (!collect && single?.recipient != null) {
                            TextButton(onClick = { assign(listOf("")) }, enabled = !busy,
                                modifier = Modifier.fillMaxWidth().testTag("recipientUnassign")) {
                                Text("Remove assignment from part ${single.index}")
                            }
                        }
                        if (!managing) {
                            if (collect) Text("Each payer sees only their own share. You can’t change an assignment after sending.",
                                style = type.bodySmall, color = colors.onSurfaceVariant)
                            Button(onClick = { assign(selected) }, enabled = selected.isNotEmpty() && !busy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("recipientAssign"),
                                shape = fieldShape) {
                                Text(if (collect) "Assign & send" else when (selected.size) {
                                    0 -> "Assign recipients"
                                    1 -> "Assign part ${targets.first().index}"
                                    else -> "Assign ${selected.size} parts"
                                }, style = type.titleMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipientRow(
    person: Recipient, target: SplitPart?, existing: List<SplitPart>, enabled: Boolean,
    selectable: Boolean, unavailable: String?, onEdit: () -> Unit, onSelect: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val bg = if (target != null) colors.primaryContainer else colors.surfaceVariant
    val tint = if (target != null) colors.primary else colors.onSurfaceVariant
    Row(Modifier.fillMaxWidth().clip(fieldShape).background(bg), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).testTag("recipientSelect${person.mobile}")
            .semantics { selected = target != null }
            .clickable(enabled = enabled && selectable, role = Role.Button, onClick = onSelect)
            .padding(start = 10.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(34.dp).background(tint.copy(.15f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (target != null) Icons.Outlined.Check else Icons.Outlined.Person,
                    null, Modifier.size(21.dp), tint = tint)
            }
            Column(Modifier.weight(1f)) {
                Text(person.name, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(person.mobile, color = colors.onSurfaceVariant, style = type.bodySmall)
                if (person.email.isNotEmpty()) Text(person.email, color = colors.onSurfaceVariant, style = type.bodySmall)
                if (person.upiId.isNotEmpty()) Text(person.upiId, color = colors.onSurfaceVariant, style = type.bodySmall)
                if (unavailable != null) Text(unavailable, color = colors.secondary, style = type.bodySmall)
                if (target != null) {
                    Text("Part ${target.index} · ${money(target.paise)}", Modifier.padding(top = 5.dp),
                        color = colors.primary, style = type.titleSmall)
                } else if (existing.isNotEmpty()) {
                    Text("Assigned to " + existing.joinToString { "#${it.index}" }, color = colors.primary,
                        style = type.bodySmall)
                }
            }
        }
        IconButton(onClick = onEdit, enabled = enabled, modifier = Modifier.testTag("recipientEdit${person.mobile}")) {
            Icon(Icons.Outlined.Edit, "Edit ${person.name}", Modifier.size(18.dp), tint = colors.primary)
        }
    }
}

@Composable
private fun RecipientEditor(
    person: Recipient, recipients: List<Recipient>, busy: Boolean, error: String?, collect: Boolean,
    onSave: (Recipient) -> Unit, onDelete: () -> Unit, onClose: () -> Unit
) {
    val adding = person.id.isEmpty()
    var name by rememberSaveable { mutableStateOf(person.name) }
    var mobile by rememberSaveable { mutableStateOf(person.mobile) }
    var upi by rememberSaveable { mutableStateOf(person.upiId) }
    var email by rememberSaveable { mutableStateOf(person.email) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var saving by rememberSaveable { mutableStateOf(false) }
    val originalCount = rememberSaveable { recipients.size }
    val problem = recipientError(name, mobile, upi, email)
        ?: if (upi.isBlank() && email.isBlank()) "Add a login email or a UPI ID." else null
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val focus = LocalFocusManager.current
    val draft = Recipient(person.id, name.trim(), normalizeIndianMobile(mobile).orEmpty(), upi.trim(),
        email.trim().lowercase(Locale.ROOT))

    // Wait for the saved row before leaving the editor. A rejected duplicate keeps the draft intact.
    LaunchedEffect(saving, busy, error, recipients) {
        if (saving && !busy && error == null) {
            val stored = if (adding) recipients.size > originalCount else draft in recipients
            if (stored) onClose()
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Kicker("Saved on this device")
        Text(if (adding) "Add person" else "Edit person", Modifier.semantics { heading() },
            style = type.headlineSmall)
        Text(if (collect) "Use their PAISA CID login email for payment requests. A UPI ID is optional."
            else "Use a UPI ID for payouts and a PAISA CID login email for requests.",
            style = type.bodySmall, color = colors.onSurfaceVariant)
        OutlinedTextField(
            value = name, onValueChange = { name = it.takeIf { s -> s.length <= 180 }.orEmpty(); saving = false },
            modifier = Modifier.fillMaxWidth().testTag("recipientName"), label = { Text("Name") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            singleLine = true, enabled = !busy, shape = fieldShape
        )
        OutlinedTextField(
            value = mobile, onValueChange = { mobile = it.takeIf { s -> s.length <= 42 }.orEmpty(); saving = false },
            modifier = Modifier.fillMaxWidth().testTag("recipientMobile"), label = { Text("Mobile number") },
            placeholder = { Text("+91 or 10 digits") }, enabled = !busy, shape = fieldShape, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next)
        )
        OutlinedTextField(
            value = email, onValueChange = { email = it.takeIf { s -> s.length <= 280 }.orEmpty(); saving = false },
            modifier = Modifier.fillMaxWidth().testTag("recipientEmail"), label = { Text("Login email") },
            placeholder = { Text("person@example.com") }, enabled = !busy, shape = fieldShape, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next)
        )
        OutlinedTextField(
            value = upi, onValueChange = { upi = it.takeIf { s -> s.length <= 160 }.orEmpty(); saving = false },
            modifier = Modifier.fillMaxWidth().testTag("recipientUpi"), label = { Text("UPI ID") },
            placeholder = { Text("name@bank") }, enabled = !busy, shape = fieldShape, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done)
        )
        if (saving && error != null) RecipientProblem(error)
        if (problem != null && name.isNotEmpty() && mobile.isNotEmpty()) RecipientProblem(problem)
        if (!adding) Text("Existing parts keep their saved details. New assignments use your edits.",
            style = type.bodySmall, color = colors.onSurfaceVariant)
        Button(onClick = { focus.clearFocus(); saving = true; onSave(draft) }, enabled = !busy && problem == null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("recipientSave"), shape = fieldShape) {
            Text(if (adding) "Save person" else "Save changes", style = type.titleMedium)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onClose, enabled = !busy) { Text("Cancel") }
            if (!adding) TextButton(onClick = { confirm = true }, enabled = !busy,
                modifier = Modifier.testTag("recipientDelete")) {
                Text("Delete", color = colors.secondary)
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("Delete recipient?") },
        text = { Text("Remove ${person.name} from this directory? Existing parts will keep their saved details.") },
        confirmButton = {
            TextButton(onClick = { confirm = false; onDelete() }, enabled = !busy,
                modifier = Modifier.testTag("recipientDeleteConfirm")) { Text("Delete", color = colors.secondary) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
}

@Composable
private fun RecipientProblem(message: String) {
    Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}
