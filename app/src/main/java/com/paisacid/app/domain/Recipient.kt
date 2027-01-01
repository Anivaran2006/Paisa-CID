package com.paisacid.app.domain

data class Recipient(val id: String, val name: String, val mobile: String, val upiId: String, val email: String = "")

private val indianMobile = Regex("""(?:\+?91|0)?([6-9][0-9]{9})""")
private val mobileSeparators = Regex("""[\p{Zs}()-]""")
private val unsafeName = Regex("""[\p{Cc}\p{Zl}\p{Zp}\u202a-\u202e\u2066-\u2069]""")

fun normalizeIndianMobile(value: String): String? {
    if (value.length > 40) return null
    val compact = value.trim().replace(mobileSeparators, "")
    val number = indianMobile.matchEntire(compact)?.groupValues?.get(1) ?: return null
    return "+91$number"
}

private val emailUser = Regex("""[A-Za-z0-9_+%-]+(?:\.[A-Za-z0-9_+%-]+)*""")
private val emailLabel = Regex("""[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?""")

fun validRecipientEmail(value: String): Boolean {
    if (value.length !in 3..254) return false
    val user = value.substringBefore('@')
    val labels = value.substringAfter('@', "").split('.')
    return user.length <= 64 && emailUser.matches(user) && labels.size >= 2 && labels.all(emailLabel::matches)
}

fun recipientError(name: String, mobile: String, upiId: String, email: String = ""): String? {
    val label = name.trim()
    return when {
        label.none { it.isLetterOrDigit() } || unsafeName.containsMatchIn(label) -> "Enter a recipient name."
        label.codePointCount(0, label.length) > 80 -> "Keep the name to 80 characters."
        normalizeIndianMobile(mobile) == null -> "Enter a valid 10-digit Indian mobile number."
        upiId.isNotBlank() && !validUpiId(upiId.trim()) -> "Enter a UPI ID like name@bank."
        email.isNotBlank() && !validRecipientEmail(email.trim()) -> "Enter a valid account email."
        else -> null
    }
}
