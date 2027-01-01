package com.paisacid.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.paisacid.app.core.design.Kicker
import com.paisacid.app.core.model.ConflictVersion
import com.paisacid.app.core.model.Ledger
import com.paisacid.app.domain.money
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayLabel = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val monthLabel = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

/** Review one record at a time. A different version arriving dismisses any pending confirmation. */
@Composable
fun ConflictPanel(ledger: Ledger, onResolve: (key: String, keepMine: Boolean) -> Unit) {
    val item = ledger.unresolved.firstOrNull() ?: return
    var decision by remember(item.key) { mutableStateOf<Boolean?>(null) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val title = item.budgetMonth?.let { "Budget · ${it.format(monthLabel)}" } ?: "Transaction"
    Column(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(18.dp))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Kicker("Sync conflict  /  ${ledger.conflicts} to review", color = colors.secondary)
            Text(title, Modifier.semantics { heading() }, style = type.headlineSmall)
            Text("This record changed on two devices. Choose which version to keep.", style = type.bodyMedium)
            HorizontalDivider(color = colors.outlineVariant)
            VersionPreview("This phone", "Use phone version", item.local) { decision = true }
            HorizontalDivider(color = colors.outlineVariant)
            VersionPreview("Cloud", "Use cloud version", item.remote) { decision = false }
        }
    }
    decision?.let { keepMine ->
        val version = if (keepMine) item.local else item.remote
        val delete = version.entry == null && version.limitPaise == null
        AlertDialog(
            onDismissRequest = { decision = null },
            title = { Text(if (delete) "Keep the deletion?" else "Keep this version?") },
            text = {
                Text(
                    when {
                        delete -> "This record will be removed from all devices after sync."
                        keepMine -> "This phone’s version will replace the cloud copy on the next sync."
                        else -> "The cloud copy will replace this phone’s unsynced changes."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { decision = null; onResolve(item.key, keepMine) }) {
                    Text("Confirm", color = colors.secondary)
                }
            },
            dismissButton = { TextButton(onClick = { decision = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun VersionPreview(label: String, action: String, version: ConflictVersion, select: () -> Unit) {
    val entry = version.entry
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Kicker(label)
        Text(
            when {
                entry != null -> "${entry.kind.label} · ${money(entry.amountPaise)}"
                version.limitPaise != null -> money(version.limitPaise)
                else -> "Deleted"
            },
            style = MaterialTheme.typography.titleMedium,
        )
        if (entry != null) {
            val details = listOfNotNull(
                entry.date.format(dayLabel), entry.category?.label, entry.payment?.label,
                entry.source.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            Text(details, style = MaterialTheme.typography.bodyMedium)
            if (entry.note.isNotBlank()) Text(entry.note, style = MaterialTheme.typography.bodyMedium)
        }
        OutlinedButton(select, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(action) }
    }
}
