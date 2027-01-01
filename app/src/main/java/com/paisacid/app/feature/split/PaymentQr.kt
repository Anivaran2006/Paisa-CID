package com.paisacid.app.feature.split

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.Color
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.paisacid.app.core.design.*
import com.paisacid.app.domain.PartStatus
import com.paisacid.app.domain.SplitPart
import com.paisacid.app.domain.money
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The file and the displayed code contain exactly the same locally encoded UPI URI. */
internal fun paymentQrBitmap(part: SplitPart): Bitmap {
    val uri = requireNotNull(upiRequest(part.copy(status = PartStatus.REVIEW)).dataString)
    val matrix = QRCodeWriter().encode(
        uri, BarcodeFormat.QR_CODE, 768, 768,
        mapOf(EncodeHintType.MARGIN to 4, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)
    )
    val pixels = IntArray(matrix.width * matrix.height) { i ->
        if (matrix[i % matrix.width, i / matrix.width]) Color.BLACK else Color.WHITE
    }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.RGB_565)
}

/** The caller keeps this share under review throughout the scan and return to the app. */
@Composable
internal fun PaymentQr(part: SplitPart) = key(part.index, part.receiver, part.paise) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val type = MaterialTheme.typography
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            bitmap = withContext(Dispatchers.Default) { paymentQrBitmap(part) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        saving = true
        scope.launch {
            try {
                val image = bitmap
                withContext(Dispatchers.IO) {
                    val code = image ?: paymentQrBitmap(part)
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                        check(code.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                }
                note = "QR saved. Open your UPI scanner and choose the image."
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                note = "Couldn’t save the QR. Try another folder."
            } finally {
                saving = false
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().background(Midnight, RoundedCornerShape(18.dp)).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Kicker("Pay by QR", color = Periwinkle)
        Text(money(part.paise), color = Frost, style = type.headlineMedium, textAlign = TextAlign.Center)
        Text(part.receiver, color = Frost, style = type.titleMedium, textAlign = TextAlign.Center)
        Text("Check your UPI history first. If this payment is pending or successful, don’t pay again.",
            color = Coral, style = type.bodyMedium)
        val qr = bitmap
        when {
            failed -> Text("Couldn’t create the QR. Check the UPI ID.", color = Coral)
            qr == null -> CircularProgressIndicator(color = Periwinkle)
            else -> {
                Image(
                    bitmap = qr.asImageBitmap(),
                    contentDescription = "UPI payment QR for ${money(part.paise)} to ${part.receiver}",
                    modifier = Modifier.widthIn(max = 224.dp).fillMaxWidth().aspectRatio(1f).testTag("paymentQr"),
                    filterQuality = FilterQuality.None
                )
                Text("Scan with another phone or save the QR and select it from your UPI scanner’s gallery. Check the receiver’s name and amount before approving.",
                    color = Frost, style = type.bodyMedium)
                Button(
                    onClick = {
                        note = null
                        try {
                            save.launch("upi-payment.png")
                        } catch (_: ActivityNotFoundException) {
                            note = "No file picker is available on this phone."
                        }
                    },
                    enabled = !saving,
                    colors = ButtonDefaults.buttonColors(containerColor = Periwinkle, contentColor = Ink),
                    shape = RoundedCornerShape(13.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("savePaymentQr")
                ) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (saving) "Saving…" else "Save QR", style = type.titleMedium)
                }
            }
        }
        TextButton(
            onClick = {
                val clip = ClipData.newPlainText("UPI ID", part.receiver)
                clip.description.extras = PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
                note = "UPI ID copied."
            },
            colors = ButtonDefaults.textButtonColors(contentColor = Periwinkle),
            modifier = Modifier.heightIn(min = 48.dp).testTag("copyPaymentUpi")
        ) {
            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Copy UPI ID")
        }
        note?.let {
            Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = type.bodyMedium, color = Mint)
        }
    }
}
