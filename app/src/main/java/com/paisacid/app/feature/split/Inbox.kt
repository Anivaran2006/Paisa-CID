package com.paisacid.app.feature.split

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.paisacid.app.core.design.*
import com.paisacid.app.domain.PartStatus
import com.paisacid.app.domain.PaymentRequest
import com.paisacid.app.domain.SplitPart

private val requestShape = RoundedCornerShape(20.dp)
private val actionShape = RoundedCornerShape(13.dp)

@Composable
internal fun Inbox(
    requests: List<PaymentRequest>, busy: Boolean, error: String?,
    onRefresh: () -> Unit, onPay: (PaymentRequest) -> Unit,
    onResolve: (PaymentRequest, Boolean) -> Unit, onClose: () -> Unit,
    onQr: ((PaymentRequest) -> Unit)? = null,
    activeRequests: Map<String, PaymentRequest> = emptyMap()
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val scroll = rememberLazyListState()
    val pending = requests.firstOrNull { it.status == PartStatus.REVIEW }
    // Treat the review dialog as a snapshot. A refresh must never silently change the payment.
    var selected by remember { mutableStateOf<PaymentRequest?>(null) }
    var qrId by rememberSaveable { mutableStateOf<String?>(null) }
    val ordered = requests.sortedBy {
        when (it.status) {
            PartStatus.REVIEW -> 0
            PartStatus.OPEN -> 1
            PartStatus.PAID -> 2
        }
    }
    LaunchedEffect(pending?.id, error) {
        if (pending != null || error != null) scroll.scrollToItem(0)
    }
    BackHandler(onBack = onClose)
    LazyColumn(
        state = scroll, modifier = Modifier.fillMaxSize().testTag("inboxList"),
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("inboxClose")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to split")
                }
                Text("Received requests", Modifier.weight(1f).semantics { heading() },
                    style = type.titleLarge)
                IconButton(onClick = onRefresh, enabled = !busy, modifier = Modifier.testTag("inboxRefresh")) {
                    Icon(Icons.Outlined.Refresh, "Refresh requests", tint = colors.primary)
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (error != null) {
                Text(error, Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = type.bodyMedium, color = colors.error)
            }
        }
        if (requests.isEmpty() && !busy && error == null) item {
            Column(
                Modifier.fillMaxWidth().background(colors.surface, requestShape).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Outlined.Inbox, null, Modifier.size(40.dp), tint = colors.primary)
                Text("No requests yet", style = type.headlineSmall)
                Text("Shares sent to your verified email appear here when you log in. Tap refresh to check again.",
                    style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        items(ordered, key = { it.id }) { request ->
            RequestCard(request, busy, pending, qrId == request.id,
                active = activeRequests[request.id] == request.copy(status = PartStatus.OPEN),
                review = { selected = request },
                resolve = { paid ->
                    qrId = null
                    onResolve(request, paid)
                })
        }
    }
    selected?.let { snapshot ->
        if (pending == null && snapshot.status == PartStatus.OPEN && snapshot in requests) {
            ConfirmRequest(snapshot, busy, dismiss = { selected = null }, qr = onQr?.let { show -> {
                selected = null
                qrId = snapshot.id
                show(snapshot)
            } }) {
                selected = null
                qrId = null
                onPay(snapshot)
            }
        } else LaunchedEffect(snapshot) { selected = null }
    }
}

@Composable
private fun RequestCard(
    request: PaymentRequest, busy: Boolean, pending: PaymentRequest?, qr: Boolean, active: Boolean,
    review: () -> Unit, resolve: (Boolean) -> Unit
) {
    val type = MaterialTheme.typography
    val paid = request.status == PartStatus.PAID
    val tint = when (request.status) {
        PartStatus.REVIEW -> Coral
        PartStatus.OPEN -> Periwinkle
        PartStatus.PAID -> Mint
    }
    Column(
        Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Midnight, Color(0xFF18254A))), requestShape)
            .border(1.dp, tint.copy(alpha = .27f), requestShape).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Your share", Modifier.weight(1f), color = Frost, style = type.titleMedium)
            Text("Part ${request.index}", Modifier.background(tint.copy(alpha = .12f), CircleShape)
                .padding(12.dp, 6.dp), color = tint, style = type.titleSmall)
        }
        MoneyLine(request.paise, Modifier.fillMaxWidth(), if (paid) type.headlineMedium else type.displayMedium, Frost)
        Kicker("Pay to", color = Periwinkle)
        Text(request.receiver, style = type.titleMedium, color = Frost)
        when (request.status) {
            PartStatus.OPEN -> {
                Button(
                    onClick = review, enabled = !busy && pending == null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("inboxPay${request.index}"),
                    shape = actionShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Periwinkle, contentColor = Ink,
                        disabledContainerColor = Steel.copy(alpha = .18f), disabledContentColor = Frost.copy(alpha = .65f))
                ) {
                    Text("Review and pay", style = type.titleMedium)
                }
            }
            PartStatus.REVIEW -> {
                if (!active) {
                    Text("This request is no longer confirmed as open. Don’t use a saved QR to pay it.",
                        color = Coral, style = type.bodyMedium)
                } else if (qr) PaymentQr(SplitPart(request.index, request.paise, request.receiver, request.status))
                Text("Check your payment", color = Coral, style = type.titleMedium)
                Text("Check the transaction in your UPI app. If the payment is pending or unclear, wait for a final result before trying again.",
                    style = type.bodyMedium, color = Frost)
                if (active && !qr) Text("If a direct transfer failed, check your history before choosing Failed or cancelled. You can then retry with Pay by QR.",
                    style = type.bodySmall, color = Periwinkle)
                Button(
                    onClick = { resolve(true) }, enabled = !busy && pending == request,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("inboxPaid"),
                    shape = actionShape, colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)
                ) { Text("Mark as paid") }
                TextButton(
                    onClick = { resolve(false) }, enabled = !busy && pending == request,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("inboxFailed"),
                    colors = ButtonDefaults.textButtonColors(contentColor = Frost)
                ) { Text("Failed or cancelled") }
            }
            PartStatus.PAID -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(20.dp), tint = Mint)
                Spacer(Modifier.width(7.dp))
                Text("Marked paid", color = Mint, style = type.titleSmall)
            }
        }
    }
}

@Composable
private fun ConfirmRequest(
    request: PaymentRequest, busy: Boolean, dismiss: () -> Unit, qr: (() -> Unit)?, confirm: () -> Unit
) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = requestShape, color = colors.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Kicker("Review part ${request.index}")
                MoneyLine(request.paise, Modifier.fillMaxWidth(), type.displaySmall)
                Text("Pay to", color = colors.onSurfaceVariant, style = type.bodySmall)
                Text(request.receiver, style = type.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Warning, null, Modifier.size(19.dp), tint = colors.secondary)
                    Spacer(Modifier.width(8.dp))
                    Text("Unverified request", color = colors.secondary, style = type.titleSmall)
                }
                Text("Confirm the amount and UPI ID with the sender. Check the payee’s name in your UPI app before approving.",
                    style = type.bodyMedium, color = colors.onSurfaceVariant)
                if (qr != null) Button(onClick = qr, enabled = !busy, shape = actionShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("inboxQr")) {
                    Icon(Icons.Outlined.QrCode, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Pay by QR", style = type.titleMedium)
                }
                OutlinedButton(onClick = confirm, enabled = !busy, shape = actionShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("inboxConfirm")) {
                    Text("Open UPI app", style = type.titleMedium)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp))
                }
                TextButton(onClick = dismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Cancel")
                }
            }
        }
    }
}
