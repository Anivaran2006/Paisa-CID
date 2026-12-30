package com.paisacid.app.feature.transactions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paisacid.app.core.design.*
import com.paisacid.app.core.model.Category
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import com.paisacid.app.domain.money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun HistoryScreen(
    entries: List<Entry>,
    onEdit: (Entry) -> Unit,
    onDelete: (Entry) -> Unit,
    onAdd: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var period by rememberSaveable { mutableStateOf(Period.ALL) }
    var start by rememberSaveable { mutableStateOf<Long?>(null) }
    var end by rememberSaveable { mutableStateOf<Long?>(null) }
    var choosingRange by rememberSaveable { mutableStateOf(false) }
    var delete by remember { mutableStateOf<Entry?>(null) }
    val today = LocalDate.now()
    val month = YearMonth.from(today)
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val categories = remember {
        listOf("All entries", Kind.INCOME.label, Kind.EXPENSE.label) + Category.entries.map { it.label }
    }
    val filters = HistoryQuery(query, selected, period, start, end)
    val grouped = if (entries.size < 300) {
        remember(entries, filters, today) { filters.groups(entries, today) }
    } else {
        // Keep large ledgers off the UI thread. Cancellation drops results for stale searches.
        key(entries, filters, today) {
            produceState<Map<LocalDate, List<Entry>>?>(null) {
                value = withContext(Dispatchers.Default) { filters.groups(entries, today) }
            }.value
        }
    }
    LaunchedEffect(filters) {
        list.scrollToItem(0)
    }
    val filtered = query.isNotEmpty() || selected != null || period != Period.ALL
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val stackAmounts = minOf(maxWidth.value, 640f) / LocalDensity.current.fontScale < 400f
        LazyColumn(
            Modifier.widthIn(max = 640.dp).fillMaxSize().testTag("history_list"),
            state = list,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
        ) {
            item("filters") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Kicker("Transaction archive", color = colors.secondary)
                        Text("History", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                    }
                    FilledIconButton(onClick = onAdd, modifier = Modifier.size(48.dp),
                        shape = RoundedCornerShape(5.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Gold, contentColor = Ink)) {
                        Icon(Icons.Outlined.Add, "Add expense", Modifier.size(28.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface,
                        unfocusedBorderColor = colors.outlineVariant
                    ),
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().testTag("history_search"),
                    placeholder = { Text("Search notes, category, amount…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Outlined.Search, "Search transactions") },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear search") }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterMenu(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Outlined.FilterList,
                        current = selected ?: categories.first(),
                        options = categories
                    ) { selected = it.takeUnless { it == categories.first() } }
                    FilterMenu(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Outlined.CalendarMonth,
                        current = period.label,
                        options = Period.entries.map { it.label }
                    ) { label ->
                        val option = Period.entries.first { it.label == label }
                        if (option == Period.CUSTOM) choosingRange = true else period = option
                    }
                }
                if (filtered) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (period == Period.CUSTOM) {
                            val from = calendarFormat.format(LocalDate.ofEpochDay(requireNotNull(start)))
                            val to = calendarFormat.format(LocalDate.ofEpochDay(requireNotNull(end)))
                            Text("From $from to $to", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        TextButton(onClick = { query = ""; selected = null; period = Period.ALL }) {
                            Text("Clear filters")
                        }
                    }
                } else if (entries.isNotEmpty()) {
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Tap an entry to edit", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                        FileStamp(if (entries.size == 1) "1 entry" else "${entries.size} entries",
                            color = if (colors.background == Cover) Brass else Olive)
                    }
                }
            }
            if (grouped == null) {
                item("searching") { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 24.dp)) }
            } else if (grouped.isEmpty()) {
                item("empty") {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(Modifier.rotate(-3f)) {
                            Paper {
                                Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    Detective(Modifier.size(120.dp))
                                    FileStamp(if (filtered) "No match" else "New case")
                                }
                            }
                            PaperClip(Modifier.align(Alignment.TopEnd).offset((-16).dp, (-7).dp).width(14.dp))
                        }
                        Text(
                            if (filtered) "No matching clues" else "No entries yet",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        if (filtered) {
                            Text("Try a different date, category or search.")
                        } else {
                            Button(onClick = onAdd, shape = RoundedCornerShape(6.dp)) { Text("Add expense") }
                        }
                    }
                }
            }
            grouped?.forEach { (date, dayEntries) ->
                item("day-$date", contentType = "date") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val prefix = when (date) {
                            today -> "Today · "
                            today.minusDays(1) -> "Yesterday · "
                            else -> ""
                        }
                        Kicker(prefix + calendarFormat.format(date), Modifier.semantics { heading() },
                            color = if (colors.background == Cover) Gold else colors.primary)
                        Spacer(Modifier.width(12.dp))
                        Perforation(Modifier.weight(1f))
                    }
                }
                items(dayEntries, key = { it.id }, contentType = { "entry" }) { entry ->
                    HistoryRow(entry, stackAmounts, onEdit = { onEdit(entry) }, onDelete = { delete = entry })
                }
            }
        }
    }
    if (choosingRange) {
        ChooseRange(
            start?.let(LocalDate::ofEpochDay) ?: month.atDay(1),
            end?.let(LocalDate::ofEpochDay) ?: today,
            onDismiss = { choosingRange = false }
        ) { first, last ->
            start = first.toEpochDay()
            end = last.toEpochDay()
            period = Period.CUSTOM
            choosingRange = false
        }
    }
    delete?.let { entry ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text("Delete this entry?") },
            text = {
                Text("${entry.category?.label ?: entry.source} · ${money(entry.amountPaise)} on ${calendarFormat.format(entry.date)}")
            },
            confirmButton = {
                TextButton(onClick = { delete = null; onDelete(entry) }) { Text("Delete", color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { delete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun FilterMenu(
    modifier: Modifier,
    icon: ImageVector,
    current: String,
    options: List<String>,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Box(modifier) {
        OutlinedButton(
            onClick = { focus.clearFocus(); expanded = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            contentPadding = PaddingValues(6.dp),
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface)
        ) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(current, Modifier.weight(1f))
            Icon(Icons.Outlined.ArrowDropDown, null)
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            options.forEach { name ->
                DropdownMenuItem(
                    text = { Text(name) },
                    trailingIcon = { if (name == current) Icon(Icons.Outlined.Check, null) },
                    onClick = { expanded = false; onSelect(name) }
                )
            }
        }
    }
}

@Composable
private fun HistoryRow(entry: Entry, stackAmount: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val title = entry.category?.label ?: entry.source
    val income = entry.kind == Kind.INCOME
    val amount = (if (income) "+" else "−") + money(entry.amountPaise)
    val colors = MaterialTheme.colorScheme
    val ink = if (income) colors.primary else colors.secondary
    val stacked = stackAmount || amount.length > 13
    Paper(Modifier.fillMaxWidth().padding(top = 9.dp), receipt = true) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Edit $title", onClick = onEdit)
                .padding(start = 12.dp, end = 2.dp, top = 12.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CategoryTile(entry.category, Modifier.size(36.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                if (entry.note.isNotBlank()) {
                    Text(entry.note, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                val method = entry.payment?.label?.let { " · $it" }.orEmpty()
                Kicker(entry.kind.label + method, Modifier.padding(top = 4.dp), ink)
                if (stacked) Text(amount, style = MaterialTheme.typography.titleMedium, color = ink)
            }
            if (!stacked) {
                Spacer(Modifier.width(6.dp))
                Text(amount, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold, color = ink)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.DeleteOutline, "Delete $title $amount", tint = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ChooseRange(
    initialStart: LocalDate,
    initialEnd: LocalDate,
    onDismiss: () -> Unit,
    onApply: (LocalDate, LocalDate) -> Unit
) {
    var from by rememberSaveable { mutableLongStateOf(initialStart.toEpochDay()) }
    var to by rememberSaveable { mutableLongStateOf(initialEnd.toEpochDay()) }
    var pickingStart by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val first = LocalDate.ofEpochDay(from)
    val last = LocalDate.ofEpochDay(to)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Date range") },
        text = {
            Column {
                TextButton(onClick = { pickingStart = true }) { Text("From   ${calendarFormat.format(first)}") }
                TextButton(onClick = { pickingStart = false }) { Text("To   ${calendarFormat.format(last)}") }
            }
        },
        confirmButton = { TextButton(onClick = { onApply(first, last) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
    pickingStart?.let { start ->
        PickDate(
            initial = if (start) first else last,
            onDismiss = { pickingStart = null }
        ) {
            val day = it.toEpochDay()
            from = if (start) day else minOf(day, from)
            to = if (start) maxOf(day, to) else day
            pickingStart = null
        }
    }
}
