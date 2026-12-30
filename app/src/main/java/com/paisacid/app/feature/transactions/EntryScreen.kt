package com.paisacid.app.feature.transactions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.paisacid.app.core.design.*
import com.paisacid.app.core.model.Category
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import com.paisacid.app.core.model.Payment
import com.paisacid.app.domain.amountText
import com.paisacid.app.domain.parsePaise
import com.paisacid.app.domain.validationError
import java.time.LocalDate
import java.util.UUID

@Composable
fun EntryScreen(
    income: Boolean,
    editing: Entry?,
    busy: Boolean,
    error: String?,
    onBack: () -> Unit,
    onSave: (Entry) -> Unit
) = key(editing?.id, income) {
    // Keep the snapshot used to start editing stable even if Room emits an update.
    val original = remember { editing }
    val id = rememberSaveable { original?.id ?: UUID.randomUUID().toString() }
    val kind = original?.kind ?: if (income) Kind.INCOME else Kind.EXPENSE
    val isIncome = kind == Kind.INCOME
    val initialAmount = original?.amountPaise?.let(::amountText).orEmpty()
    val initialDay = rememberSaveable { (original?.date ?: LocalDate.now()).toEpochDay() }
    val initialPayment = original?.payment ?: Payment.UPI
    var amount by rememberSaveable { mutableStateOf(initialAmount) }
    var day by rememberSaveable { mutableLongStateOf(initialDay) }
    var category by rememberSaveable { mutableStateOf(original?.category) }
    var source by rememberSaveable { mutableStateOf(original?.source.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(original?.note.orEmpty()) }
    var payment by rememberSaveable { mutableStateOf(initialPayment) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val date = LocalDate.ofEpochDay(day)
    val title = when {
        original != null -> if (isIncome) "Edit income" else "Edit expense"
        isIncome -> "Add money"
        else -> "Add expense"
    }
    val dirty = amount != initialAmount || day != initialDay || category != original?.category ||
        payment != initialPayment || source != original?.source.orEmpty() || note != original?.note.orEmpty()
    val goBack = {
        if (!busy) {
            if (dirty) confirmDiscard = true else onBack()
        }
    }
    BackHandler(onBack = goBack)
    val paise = parsePaise(amount)
    val draft = Entry(
        id = id,
        kind = kind,
        amountPaise = paise ?: 0L,
        date = date,
        category = if (isIncome) null else category,
        payment = if (isIncome) null else payment,
        source = if (isIncome) source.trim() else "",
        note = note.trim()
    )
    val invalid = validationError(draft)
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().crosshatch().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.widthIn(max = 580.dp).fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(enabled = !busy, onClick = goBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
                }
                Column(Modifier.weight(1f)) {
                    Kicker(if (isIncome) "Income voucher" else "Expense receipt", color = colors.secondary)
                    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                }
                Detective(Modifier.size(64.dp), if (isIncome) Mood.HAPPY else Mood.CURIOUS)
            }
            Paper(Modifier.fillMaxWidth(), receipt = true) {
                AmountPanel(amount, !busy, submitted && paise == null, isIncome) { amount = it }
                Column(
                    Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isIncome) {
                        OutlinedTextField(
                            value = source,
                            onValueChange = { source = it },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().testTag("entry_source"),
                            label = { Text("Income source") },
                            leadingIcon = { Icon(Icons.Outlined.Savings, null) },
                            placeholder = { Text("Salary, refund, freelance…") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            isError = draft.source.codePointCount(0, draft.source.length) > 80 ||
                                submitted && draft.source.isBlank()
                        )
                    } else {
                        SectionRule("Category")
                        ExpenseChoices(category, payment, !busy, { category = it }, { payment = it })
                    }
                    OutlinedButton(
                        onClick = { focus.clearFocus(); showPicker = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        enabled = !busy,
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer)
                    ) {
                        Icon(Icons.Outlined.CalendarMonth, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Date")
                        Spacer(Modifier.weight(1f))
                        Text(calendarFormat.format(date))
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().testTag("entry_note"),
                        label = { Text(if (isIncome) "Note (optional)" else "Description (optional)") },
                        leadingIcon = { Icon(Icons.Outlined.EditNote, null) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        maxLines = 4,
                        isError = draft.note.codePointCount(0, draft.note.length) > 500
                    )
                    (invalid?.takeIf { submitted } ?: error)?.let {
                        Text(
                            it,
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = colors.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Button(
                        onClick = {
                            focus.clearFocus()
                            submitted = true
                            if (invalid == null) onSave(draft)
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("entry_save"),
                        enabled = !busy,
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isIncome) categoryWash(null) else Gold,
                            contentColor = Ink
                        )
                    ) {
                        if (busy) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        if (!busy) {
                            Icon(Icons.Outlined.Check, null, Modifier.size(21.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (original != null) "Save changes" else if (isIncome) "Save income" else "Save expense",
                            style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (showPicker) {
        PickDate(date, onDismiss = { showPicker = false }) {
            day = it.toEpochDay()
            showPicker = false
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("Your edits to this entry haven’t been saved.") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onBack() }) {
                    Text("Discard", color = colors.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } }
        )
    }
}

@Composable
private fun ExpenseChoices(
    category: Category?,
    payment: Payment,
    enabled: Boolean,
    onCategory: (Category) -> Unit,
    onPayment: (Payment) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth.value / LocalDensity.current.fontScale
        val columns = if (width < 308) 1 else 2
        Column(
            Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Category.entries.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { item ->
                        Choice(item.label, category == item, Modifier.weight(1f), category = item, enabled = enabled) {
                            onCategory(item)
                        }
                    }
                }
            }
        }
    }
    SectionRule("Paid by")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth.value / LocalDensity.current.fontScale < 220) 2 else 4
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Payment.entries.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { item ->
                        val symbol = when (item) {
                            Payment.CASH -> Icons.Outlined.Payments
                            Payment.UPI -> Icons.Outlined.QrCodeScanner
                            Payment.BANK -> Icons.Outlined.AccountBalance
                            Payment.CARD -> Icons.Outlined.CreditCard
                        }
                        Choice(item.label, payment == item, Modifier.weight(1f), paymentIcon = symbol, enabled = enabled) {
                            onPayment(item)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionRule(title: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Kicker(title)
        Spacer(Modifier.width(9.dp))
        Perforation(Modifier.weight(1f))
    }
}

/** A hand-engraved currency panel. Amounts remain plain decimal strings during editing. */
@Composable
private fun AmountPanel(
    amount: String, enabled: Boolean, invalid: Boolean, income: Boolean, onChange: (String) -> Unit
) {
    val tint = if (income) categoryWash(null) else Gold
    val type = MaterialTheme.typography
    Box(Modifier.fillMaxWidth().background(Color(0xFF14362C)).clipToBounds()) {
        Canvas(Modifier.matchParentSize()) {
            val radius = size.height * .54f
            val centre = Offset(size.width - radius * .52f, size.height * .73f)
            repeat(18) { turn ->
                rotate(turn * 10f, centre) {
                    drawOval(tint.copy(.18f), centre - Offset(radius, radius * .48f),
                        androidx.compose.ui.geometry.Size(radius * 2f, radius * .96f), style = Stroke(.65.dp.toPx()))
                }
            }
        }
        Column(Modifier.padding(8.dp).border(1.dp, tint.copy(.5f)).padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Kicker("Amount in INR", Modifier.weight(1f), Cream)
                FileStamp(if (income) "Credit" else "Debit", color = tint)
            }
            BasicTextField(
                value = amount, onValueChange = { if (it.length <= 24) onChange(it) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("entry_amount")
                    .semantics { contentDescription = "Amount in INR" },
                textStyle = type.displaySmall.copy(color = Cream, fontFeatureSettings = "tnum"),
                cursorBrush = SolidColor(Gold), enabled = enabled, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                decorationBox = { field ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("₹", style = type.displaySmall, color = tint)
                        Spacer(Modifier.width(7.dp))
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (amount.isEmpty()) Text("0.00", style = type.displaySmall, color = Cream.copy(.65f))
                            field()
                        }
                    }
                }
            )
            HorizontalDivider(color = if (invalid) Color(0xFFFF9F8A) else tint.copy(.72f), thickness = if (invalid) 2.dp else 1.dp)
        }
    }
}
