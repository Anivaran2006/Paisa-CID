package com.paisacid.app.feature.split

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.paisacid.app.domain.PartStatus
import com.paisacid.app.domain.SplitPart
import com.paisacid.app.domain.money
import com.paisacid.app.domain.normalizeIndianMobile

/** Prepare a private draft for one user-confirmed share. The user sends it from Messages. */
internal fun notificationRequest(part: SplitPart): Intent {
    require(part.status == PartStatus.PAID)
    val person = requireNotNull(part.recipient)
    val number = requireNotNull(normalizeIndianMobile(person.mobile))
    val message = "Hi ${person.name}, I sent you ${money(part.paise)} by UPI for part ${part.index} of our split. " +
        "Please check your account and confirm you received it."
    return Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
        .putExtra("sms_body", message)
}

internal fun openMessage(context: Context, part: SplitPart): Boolean = try {
    context.startActivity(notificationRequest(part))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
