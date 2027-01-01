package com.paisacid.app.feature.split

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.paisacid.app.domain.MAX_PAISE
import com.paisacid.app.domain.PartStatus
import com.paisacid.app.domain.SplitPart
import com.paisacid.app.domain.validUpiId

/** A personal payment request. No casebook, account or merchant identifiers leave this app. */
internal fun upiRequest(part: SplitPart): Intent {
    require(part.status == PartStatus.REVIEW && validUpiId(part.receiver))
    require(part.paise in 1..MAX_PAISE)
    val amount = "${part.paise / 100}.${(part.paise % 100).toString().padStart(2, '0')}"
    val uri = Uri.Builder().scheme("upi").authority("pay")
        .appendQueryParameter("pa", part.receiver)
        // Only a display hint. The user checks the bank-resolved name in their UPI app.
        .appendQueryParameter("pn", part.receiver)
        .appendQueryParameter("am", amount)
        .appendQueryParameter("cu", "INR")
        .build()
    return Intent(Intent.ACTION_VIEW, uri)
}

internal enum class Handoff { OPENED, UNAVAILABLE, INTERRUPTED }

internal fun openUpi(context: Context, part: SplitPart): Handoff {
    val request = upiRequest(part)
    return try {
        // Android can launch an empty chooser, so check the underlying request first.
        if (request.resolveActivity(context.packageManager) == null) return Handoff.UNAVAILABLE
        context.startActivity(Intent.createChooser(request, "Choose your trusted UPI app"))
        // Closing the chooser, returning or receiving a client result cannot prove payment.
        Handoff.OPENED
    } catch (_: ActivityNotFoundException) {
        Handoff.UNAVAILABLE
    } catch (_: SecurityException) {
        Handoff.UNAVAILABLE
    }
}
