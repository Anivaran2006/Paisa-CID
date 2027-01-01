package com.paisacid.app.feature.split

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.paisacid.app.core.design.*
import com.paisacid.app.domain.*

private val inset = PaddingValues(18.dp, 10.dp, 18.dp, 30.dp)
private val rounded = RoundedCornerShape(14.dp)

@Composable
fun SplitScreen(
    plan: SplitPlan?, busy: Boolean, error: String?,
    onCreate: (Long, Int, String) -> Unit, onPay: (SplitPlan, Int, String) -> Unit,
    onResolve: (SplitPlan, Int, Boolean) -> Unit, onClear: (SplitPlan) -> Unit,
    recipients: List<Recipient>, onSaveRecipient: (Recipient) -> Unit,
    onDeleteRecipient: (Recipient) -> Unit, onAssign: (SplitPlan, List<Int>, List<String>) -> Unit,
    onDismissError: () -> Unit, onNotify: (SplitPart) -> Unit,
    cloud: Boolean, inboxCount: Int, onInbox: () -> Unit, onPublish: (SplitPlan) -> Unit,
    onReceived: (SplitPlan, Int) -> Unit, delivery: String?,
    onQr: ((SplitPlan, Int, String) -> Unit)? = null
) {
    var collecting by rememberSaveable(cloud) { mutableStateOf(cloud) }
    val collect = plan?.let { it.collectTo.isNotEmpty() } ?: collecting
    // Zero opens the directory or allocates all unassigned parts. Positive numbers target one part.
    var target by rememberSaveable(plan?.id) { mutableStateOf<Int?>(null) }
    fun pick(index: Int) {
        onDismissError()
        target = index
    }
    if (plan == null) NewSplit(busy, error, onCreate, cloud, inboxCount, onInbox, collect,
        changeMode = { collecting = it; onDismissError() }, people = { pick(0) })
    else key(plan.id) {
        ActiveSplit(plan, busy, error, onPay, onResolve, onClear, ::pick, onNotify,
            cloud, inboxCount, onInbox, onPublish, onReceived, delivery, onQr)
    }
    target?.let { index ->
        val open = plan?.parts.orEmpty().filter { part ->
            part.status == PartStatus.OPEN && (!collect || part.recipient == null) &&
                (if (index == 0) part.recipient == null else part.index == index)
        }
        RecipientPicker(recipients, open, busy, error, onSaveRecipient, onDeleteRecipient,
            onAssign = { indices, ids -> if (plan != null) onAssign(plan, indices, ids) },
            onDismiss = { target = null; onDismissError() },
            collect = collect, usedEmails = plan?.parts.orEmpty().mapNotNull { it.recipient?.email }.toSet())
    }
}

@Composable
private fun InboxButton(count: Int, open: () -> Unit) {
    OutlinedButton(onClick = open, shape = rounded,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("openInbox")) {
        Icon(Icons.Outlined.Inbox, null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Received requests ($count)")
    }
}

@Composable
private fun NewSplit(
    busy: Boolean, error: String?, onCreate: (Long, Int, String) -> Unit,
    cloud: Boolean, inboxCount: Int, onInbox: () -> Unit, collect: Boolean,
    changeMode: (Boolean) -> Unit, people: () -> Unit
) {
    var amount by rememberSaveable { mutableStateOf("") }
    var countText by rememberSaveable { mutableStateOf("3") }
    var address by rememberSaveable { mutableStateOf("") }
    val receiver = if (collect) address.trim() else ""
    val total = parsePaise(amount)
    val count = countText.toIntOrNull()?.takeIf { it in 2..MAX_PARTS }
    val shares = if (total != null && count != null && total >= count) splitPaise(total, count) else null
    val invalidAmount = amount.isNotEmpty() && total == null
    val focus = LocalFocusManager.current
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(inset),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { CaseTitle("UPI transfers", "Split & pay") }
            TextButton(onClick = people, enabled = !busy, modifier = Modifier.testTag("splitPeople")) {
                Icon(Icons.Outlined.People, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("People")
            }
        }
        if (cloud) InboxButton(inboxCount, onInbox)
        val colors = MaterialTheme.colorScheme
        Row(Modifier.fillMaxWidth().selectableGroup().background(colors.surface, rounded).padding(4.dp)) {
            listOf(true, false).forEach { incoming ->
                val selected = collect == incoming
                Row(Modifier.weight(1f).clip(rounded)
                    .background(if (selected) colors.primaryContainer else Color.Transparent)
                    .selectable(selected, enabled = !busy, role = Role.RadioButton) { changeMode(incoming) }
                    .testTag(if (incoming) "splitCollect" else "splitPayout")
                    .heightIn(min = 48.dp), horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    val tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
                    Icon(if (incoming) Icons.Outlined.SouthWest else Icons.Outlined.NorthEast, null,
                        Modifier.size(18.dp), tint)
                    Spacer(Modifier.width(8.dp))
                    Text(if (incoming) "Collect" else "Pay out", color = tint, style = type.titleMedium)
                }
            }
        }
        if (collect) Hint(if (cloud)
            "Each payer sees their own share when they log in. All payments go to the UPI ID below."
            else "Preview only. Collect needs cloud accounts to deliver requests. You can still pay out on this device.")
        SplitSummary(count ?: 0) {
            if (shares == null || shares.first() == shares.last()) {
                Kicker("Each part", color = Periwinkle)
                MoneyLine(shares?.first() ?: 0L, Modifier.fillMaxWidth(), type.displaySmall,
                    if (shares == null) Steel else Frost)
                Text(if (shares == null) "Enter a total below" else "${money(shares.sum())} ÷ $count",
                    style = type.bodyMedium, color = Frost)
            } else {
                Kicker("Exact split", color = Periwinkle)
                // The first parts take one extra paisa each, in the same order as the payment list.
                shares.groupingBy { it }.eachCount().forEach { (value, number) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$number × ", style = type.titleMedium, color = Periwinkle)
                        MoneyLine(value, Modifier.weight(1f), type.headlineSmall, Frost)
                    }
                }
            }
        }
        OutlinedTextField(
            value = amount, onValueChange = { amount = it.takeIf { raw -> raw.length <= 32 }.orEmpty() }, enabled = !busy,
            modifier = Modifier.fillMaxWidth().testTag("splitTotal"),
            label = { Text("Total amount") }, prefix = { Text("₹ ") }, placeholder = { Text("0.00") },
            textStyle = type.headlineSmall, shape = rounded, singleLine = true, isError = invalidAmount,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next)
        )
        OutlinedTextField(
            value = countText, onValueChange = { countText = it.takeIf { raw -> raw.length <= 6 }.orEmpty() }, enabled = !busy,
            modifier = Modifier.fillMaxWidth().testTag("splitCount"),
            label = { Text("Number of parts") },
            leadingIcon = {
                IconButton(onClick = { countText = ((count ?: 3) - 1).toString() }, enabled = !busy && count != 2) {
                    Icon(Icons.Outlined.Remove, "Fewer parts")
                }
            },
            trailingIcon = {
                IconButton(onClick = { countText = ((count ?: 2) + 1).toString() }, enabled = !busy && count != MAX_PARTS) {
                    Icon(Icons.Outlined.Add, "More parts")
                }
            },
            textStyle = type.headlineSmall.copy(textAlign = TextAlign.Center),
            shape = rounded, singleLine = true, isError = count == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number,
                imeAction = if (collect) ImeAction.Next else ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() })
        )
        if (collect) {
            OutlinedTextField(
                value = address, onValueChange = { address = it }, enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("splitReceiverUpi"), shape = rounded,
                label = { Text("Receiving UPI ID") }, placeholder = { Text("name@bank") },
                singleLine = true, isError = address.isNotEmpty() && !validUpiId(receiver),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() })
            )
            if (validUpiId(receiver)) Text("Everyone pays $receiver", style = type.titleSmall, color = colors.primary)
        }
        SplitError(when {
            invalidAmount -> "Enter a positive total up to ${money(MAX_PAISE)} with up to two decimal places."
            count == null -> "Choose between 2 and $MAX_PARTS parts."
            total != null && total < count -> "Each part needs at least ₹0.01."
            collect && address.isNotEmpty() && !validUpiId(receiver) -> "Enter a UPI ID like name@bank."
            else -> error
        })
        Button(
            onClick = { focus.clearFocus(); if (total != null && count != null) onCreate(total, count, receiver) },
            enabled = shares != null && !busy && (!collect || cloud && validUpiId(receiver)), shape = rounded,
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("splitCreate")
        ) {
            Icon(Icons.AutoMirrored.Outlined.CallSplit, null)
            Spacer(Modifier.width(8.dp))
            Text("Create split", style = type.titleMedium)
        }
        if (!collect) Hint("Assign parts to saved people or enter a UPI ID for one part. Approve each payment in your UPI app.")
    }
}

@Composable
private fun SplitSummary(
    count: Int, parts: List<SplitPart>? = null, content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Midnight, Color(0xFF172553))), shape)
        .border(1.dp, Periwinkle.copy(.18f), shape).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp), content = content)
        Box(Modifier.fillMaxWidth(.36f).aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val d = size.minDimension
                val slice = 360f / count.coerceAtLeast(1)
                val gap = minOf(5f, slice * .2f)
                val colors = listOf(Periwinkle, Color(0xFFAD96FF), Color(0xFF71CEFF), Color(0xFF6388F0))
                drawCircle(Ink.copy(.5f))
                drawCircle(Steel.copy(.4f), d * .31f, style = Stroke(1.dp.toPx()))
                repeat(count) { i ->
                    val tint = when (parts?.get(i)?.status) {
                        PartStatus.PAID -> Mint
                        PartStatus.REVIEW -> Coral
                        else -> colors[i % colors.size]
                    }
                    val start = -90f + slice * i + gap / 2f
                    drawArc(tint, start, slice - gap, false, Offset(d * .075f, d * .075f),
                        Size(d * .85f, d * .85f), style = Stroke(d * .13f))
                }
            }
            Icon(Icons.Outlined.CurrencyRupee, null, Modifier.fillMaxSize(.34f), tint = Frost)
        }
    }
}

@Composable
private fun ActiveSplit(
    plan: SplitPlan, busy: Boolean, error: String?, onPay: (SplitPlan, Int, String) -> Unit,
    onResolve: (SplitPlan, Int, Boolean) -> Unit, onClear: (SplitPlan) -> Unit,
    pick: (Int) -> Unit, onNotify: (SplitPart) -> Unit,
    cloud: Boolean, inboxCount: Int, onInbox: () -> Unit, onPublish: (SplitPlan) -> Unit,
    onReceived: (SplitPlan, Int) -> Unit, delivery: String?,
    onQr: ((SplitPlan, Int, String) -> Unit)?
) {
    val parts = plan.parts
    val collect = plan.collectTo.isNotEmpty()
    var qrPart by rememberSaveable { mutableStateOf<Int?>(null) }
    val outstanding = collect && parts.any { it.recipient != null && it.status != PartStatus.PAID }
    val paid = parts.count { it.status == PartStatus.PAID }
    val review = parts.firstOrNull { it.status == PartStatus.REVIEW }
    val enabled = !busy && review == null
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var clear by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberLazyListState()
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    LaunchedEffect(review?.index, error, delivery) {
        if (review != null || error != null || delivery != null) scroll.scrollToItem(0)
    }
    LazyColumn(Modifier.fillMaxSize().testTag("splitList"), state = scroll, contentPadding = inset,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { CaseTitle("UPI transfers", if (collect) "Collect" else "Split & pay") }
                TextButton(onClick = { clear = true }, enabled = enabled, modifier = Modifier.testTag("splitClear")) {
                    Text("Clear")
                }
            }
        }
        if (cloud) item { InboxButton(inboxCount, onInbox) }
        if (error != null) item { SplitError(error) }
        if (collect && delivery != null) item {
            Text(delivery, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.primary, style = type.bodyMedium)
        }
        if (review != null) item {
            ReviewPart(review, busy, qrPart == review.index) { onResolve(plan, review.index, it) }
        }
        item {
            SplitSummary(parts.size, parts) {
                Kicker("Total amount", color = Periwinkle)
                MoneyLine(plan.totalPaise, Modifier.fillMaxWidth(), type.displaySmall, Frost)
                Text(if (collect) "$paid of ${parts.size} received" else "$paid of ${parts.size} marked paid", style = type.titleSmall,
                    color = if (paid == 0) Frost else Mint)
            }
        }
        if (collect) item {
            Column(Modifier.fillMaxWidth().background(colors.surface, rounded).padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Kicker("Everyone pays")
                Text(plan.collectTo, style = type.titleMedium)
                if (outstanding && cloud) {
                    TextButton(onClick = { onPublish(plan) }, enabled = !busy,
                        modifier = Modifier.testTag("splitPublish")) {
                        Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry delivery")
                    }
                }
            }
        }
        item {
            if (review == null && paid < parts.size && parts.any { it.status == PartStatus.OPEN && it.recipient == null }) {
                FilledTonalButton(onClick = { pick(0) }, enabled = enabled && (!collect || cloud), shape = rounded,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("splitAssign")) {
                    Icon(Icons.Outlined.GroupAdd, null)
                    Spacer(Modifier.width(9.dp))
                    Text(if (collect) "Assign payers" else "Assign people", style = type.titleMedium)
                }
                Spacer(Modifier.height(15.dp))
            }
            Text(when {
                collect && paid == parts.size -> "All parts received"
                collect -> "Payers and shares"
                review != null -> "Resolve part ${review.index} before paying another."
                paid == parts.size -> "All parts marked paid"
                else -> "Choose a part to pay"
            }, style = type.titleMedium)
        }
        items(parts, key = { it.index }) { part ->
            if (collect) {
                PayerShare(part, enabled && cloud, assign = { pick(part.index) },
                    receive = { onReceived(plan, part.index) })
                return@items
            }
            val settled = part.status == PartStatus.PAID
            val tint = when (part.status) {
                PartStatus.PAID -> if (colors.background == Cover) Mint else Color(0xFF006856)
                PartStatus.REVIEW -> colors.secondary
                PartStatus.OPEN -> colors.primary
            }
            Row(Modifier.fillMaxWidth().clip(rounded).background(colors.surface)
                .clickable(enabled = enabled && !settled, role = Role.Button) { selected = part.index }
                .testTag("splitPart${part.index}").padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(38.dp).background(tint.copy(.14f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(when (part.status) {
                        PartStatus.PAID -> Icons.Outlined.Check
                        PartStatus.REVIEW -> Icons.Outlined.Schedule
                        PartStatus.OPEN -> Icons.Outlined.CurrencyRupee
                    }, null, Modifier.size(20.dp), tint)
                }
                Column(Modifier.weight(1f)) {
                    val name = part.recipient?.name
                    Text(if (name != null) "Part ${part.index} · $name" else "Part ${part.index}",
                        style = if (name != null) type.titleSmall else type.bodySmall,
                        color = if (name != null) colors.onSurface else colors.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    MoneyLine(part.paise, Modifier.fillMaxWidth(), type.titleLarge)
                    if (part.receiver.isNotEmpty()) Text(part.receiver, color = colors.onSurfaceVariant,
                        style = type.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(when (part.status) {
                    PartStatus.PAID -> "Paid"
                    PartStatus.REVIEW -> "Check"
                    PartStatus.OPEN -> if (enabled) "Pay ↗" else "Open"
                }, Modifier.background(tint.copy(.1f), CircleShape).padding(12.dp, 7.dp),
                    style = type.titleSmall, color = tint)
            }
            if (settled && part.recipient != null) {
                Row(Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(part.recipient.mobile, Modifier.weight(1f), style = type.bodySmall,
                        color = colors.onSurfaceVariant)
                    TextButton(onClick = { onNotify(part) }, enabled = !busy,
                        modifier = Modifier.testTag("splitNotify${part.index}")) {
                        Icon(Icons.Outlined.Sms, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Notify by SMS")
                    }
                }
            }
        }
        item { Hint(if (collect)
            "Check the receiving bank account before marking a share received. Requests can’t be reassigned once sent."
            else "You track payment status here. This split stays on this device and won’t add expenses to your casebook.") }
    }
    if (clear && review == null) AlertDialog(
        onDismissRequest = { clear = false }, title = { Text("Clear this split?") },
        text = { Text(if (collect)
            "Clearing cancels outstanding requests and removes this split. Completed transfers are unaffected."
            else "This removes the parts and their payment status. Saved people and completed transfers are unaffected.") },
        confirmButton = {
            TextButton(onClick = { clear = false; onClear(plan) }, enabled = !busy,
                modifier = Modifier.testTag("splitClearConfirm")) { Text("Clear split", color = colors.secondary) }
        },
        dismissButton = { TextButton(onClick = { clear = false }) { Text("Cancel") } }
    )
    val part = parts.firstOrNull { it.index == selected && it.status == PartStatus.OPEN }
    if (!collect && part != null && review == null) {
        val previous = parts.lastOrNull { it.status == PartStatus.PAID }?.receiver
        PayPart(part, previous, busy, onPick = { selected = null; pick(part.index) },
            onQr = onQr?.let { show -> { address ->
                selected = null
                qrPart = part.index
                show(plan, part.index, address)
            } }, onDismiss = { selected = null }) { receiver ->
            selected = null
            qrPart = null
            onPay(plan, part.index, receiver)
        }
    }
}

@Composable
private fun PayerShare(part: SplitPart, enabled: Boolean, assign: () -> Unit, receive: () -> Unit) {
    val person = part.recipient
    val received = part.status == PartStatus.PAID
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var confirm by remember(part) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(colors.surface, rounded)
        .testTag("splitPart${part.index}").padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Kicker("Part ${part.index}")
        MoneyLine(part.paise, Modifier.fillMaxWidth(), type.headlineMedium)
        if (person == null) {
            TextButton(onClick = assign, enabled = enabled, modifier = Modifier.testTag("splitAssign${part.index}")) {
                Icon(Icons.Outlined.PersonAdd, null, Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text("Choose payer")
            }
        } else {
            Text(person.name, style = type.titleMedium)
            Text(person.email, color = colors.onSurfaceVariant, style = type.bodyMedium)
            if (received) {
                Text("Received", style = type.titleMedium,
                    color = if (colors.background == Cover) Mint else Color(0xFF006856))
            } else {
                OutlinedButton(onClick = { confirm = true }, enabled = enabled,
                    modifier = Modifier.testTag("splitReceived${part.index}")) {
                    Text("Mark received")
                }
            }
        }
    }
    if (confirm && person != null && !received) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Confirm receipt") },
        text = { Text("Have you checked the bank account and confirmed ${money(part.paise)} from ${person.name} for part ${part.index}?") },
        confirmButton = {
            TextButton(onClick = { confirm = false; receive() }, enabled = enabled,
                modifier = Modifier.testTag("splitReceivedConfirm")) { Text("Yes, received") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
}

@Composable
private fun PayPart(
    part: SplitPart, previous: String?, busy: Boolean, onPick: () -> Unit,
    onQr: ((String) -> Unit)?, onDismiss: () -> Unit, onPay: (String) -> Unit
) {
    var input by rememberSaveable(part.index) { mutableStateOf(part.receiver) }
    val receiver = input.trim()
    val valid = validUpiId(receiver)
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Kicker("Pay part ${part.index}")
                MoneyLine(part.paise, Modifier.fillMaxWidth(), type.displaySmall)
                val person = part.recipient
                if (person != null) {
                    Text(person.name, style = type.titleLarge)
                    Text(person.mobile, style = type.bodyMedium, color = colors.onSurfaceVariant)
                }
                OutlinedButton(onClick = onPick, enabled = !busy, modifier = Modifier.testTag("splitChoosePerson")) {
                    Icon(Icons.Outlined.People, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (person == null) "Choose saved person" else "Change person")
                }
                if (person == null) OutlinedTextField(
                    value = input, onValueChange = { input = it.takeIf { raw -> raw.length <= 256 }.orEmpty() }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("splitReceiver"),
                    label = { Text("Receiver’s UPI ID") }, placeholder = { Text("name@bank") },
                    shape = rounded, singleLine = true, isError = input.isNotEmpty() && !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done)
                )
                if (input.isNotEmpty() && !valid) SplitError("Enter a UPI ID like name@bank.")
                // Keep the complete address visible even when the single-line field scrolls.
                if (valid) Text("Send to $receiver", style = type.titleSmall, color = colors.primary)
                if (person == null && !previous.isNullOrBlank() && input.isEmpty()) {
                    OutlinedButton(onClick = { input = previous }, enabled = !busy) {
                        Text("Use $previous", maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text("Check the receiver’s name and amount in your UPI app before approving. Never enter your PIN here.",
                    style = type.bodyMedium, color = colors.onSurfaceVariant)
                if (onQr != null) Button(onClick = { onQr(receiver) }, enabled = valid && !busy, shape = rounded,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("splitQr")) {
                    Icon(Icons.Outlined.QrCode, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Pay by QR", style = type.titleMedium)
                }
                OutlinedButton(onClick = { onPay(receiver) }, enabled = valid && !busy, shape = rounded,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("splitPay")) {
                    Text("Open UPI app", style = type.titleMedium)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp))
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun ReviewPart(part: SplitPart, busy: Boolean, qr: Boolean, onResolve: (Boolean) -> Unit) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.surface, rounded)
        .border(1.dp, colors.secondary.copy(.6f), rounded).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Kicker("Check part ${part.index}", color = colors.secondary)
        part.recipient?.let { Text(it.name, style = type.titleLarge) }
        if (qr) PaymentQr(part)
        else Text("${money(part.paise)} to ${part.receiver}", style = type.titleMedium)
        Text("Check your UPI app’s transaction history. If the payment is pending or unclear, leave this open and check again later.",
            style = type.bodyMedium, color = colors.onSurfaceVariant)
        if (!qr) Text("Direct payment blocked? After confirming it failed, tap Failed or cancelled and choose Pay by QR.",
            style = type.bodySmall, color = colors.primary)
        Button(onClick = { onResolve(true) }, enabled = !busy, shape = rounded,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("splitPaid")) {
            Text("Mark as paid")
        }
        TextButton(onClick = { onResolve(false) }, enabled = !busy,
            modifier = Modifier.fillMaxWidth().testTag("splitUnpaid")) {
            Text("Failed or cancelled")
        }
    }
}

@Composable
private fun SplitError(error: String?) {
    if (error != null) Text(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Hint(message: String) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Icon(Icons.Outlined.Info, null, Modifier.size(19.dp), colors.primary)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    }
}
