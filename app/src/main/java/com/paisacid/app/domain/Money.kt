package com.paisacid.app.domain

import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import java.time.LocalDate

const val MAX_PAISE = 99_999_999_999L

private val rupees = Regex("""(?:[0-9]+|[0-9]{1,2}(?:,[0-9]{2})*,[0-9]{3})(?:\.[0-9]{1,2})?|\.[0-9]{1,2}""")
private val uuid = Regex("[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}")

internal fun isUuid(value: String) = uuid.matches(value)

/** Accept Indian grouping and exact decimal rupees. Never round user input. */
fun parsePaise(text: String): Long? {
    val raw = text.trim().removePrefix("₹").trimStart()
    if (raw.length > 24 || !rupees.matches(raw)) return null
    val whole = raw.substringBefore('.').replace(",", "").ifEmpty { "0" }.toLongOrNull() ?: return null
    if (whole > MAX_PAISE / 100) return null
    val paise = raw.substringAfter('.', "").padEnd(2, '0').toLong()
    return (whole * 100 + paise).takeIf { it in 1..MAX_PAISE }
}

/** Locale-independent decimal text, suitable for a pre-filled edit field. */
fun amountText(paise: Long): String {
    val digits = paise.toString().removePrefix("-").padStart(3, '0')
    val fraction = digits.takeLast(2)
    return (if (paise < 0) "-" else "") + digits.dropLast(2) +
        (if (fraction == "00") "" else ".$fraction")
}

/** Deterministic lakh/crore grouping, including on devices with a non-Indian system locale. */
fun money(paise: Long): String {
    val decimal = amountText(paise).removePrefix("-")
    val whole = decimal.substringBefore('.')
    val grouped = if (whole.length <= 3) whole else {
        whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + whole.takeLast(3)
    }
    return (if (paise < 0) "-₹" else "₹") + grouped + decimal.removePrefix(whole)
}

fun validationError(entry: Entry, today: LocalDate = LocalDate.now()): String? = with(entry) {
    when {
        !isUuid(id) -> "Invalid entry ID."
        amountPaise !in 1..MAX_PAISE -> "Enter an amount from ₹0.01 to ${money(MAX_PAISE)}."
        date.year !in 1900..9999 || date > today -> "Choose a date between 1 Jan 1900 and today."
        kind == Kind.EXPENSE && category == null -> "Choose a category."
        kind == Kind.EXPENSE && payment == null -> "Choose a payment method."
        kind == Kind.EXPENSE && source.isNotEmpty() -> "Only income can have a source."
        kind == Kind.INCOME && source.isBlank() -> "Enter the income source."
        kind == Kind.INCOME && (category != null || payment != null) ->
            "Only expenses can have a category or payment method."
        source.codePointCount(0, source.length) > 80 -> "Keep the source to 80 characters."
        note.codePointCount(0, note.length) > 500 -> "Keep the note to 500 characters."
        '\u0000' in note || '\u0000' in source -> "Remove invalid characters."
        else -> null
    }
}
