package com.paisacid.app.domain

const val MAX_PARTS = 100

/** REVIEW survives a switch to the UPI app. Only the user can confirm PAID. */
enum class PartStatus { OPEN, REVIEW, PAID }

data class SplitPart(
    val index: Int,
    val paise: Long,
    val receiver: String = "",
    val status: PartStatus = PartStatus.OPEN,
    val recipient: Recipient? = null,
)

data class SplitPlan(
    val id: String,
    val totalPaise: Long,
    val parts: List<SplitPart>,
    val collectTo: String = "",
)

data class PaymentRequest(
    val id: String,
    val index: Int,
    val paise: Long,
    val receiver: String,
    val status: PartStatus = PartStatus.OPEN,
)

/** Give one extra paisa to each of the first few shares when the division is uneven. */
fun splitPaise(totalPaise: Long, count: Int): List<Long> {
    require(count in 2..MAX_PARTS)
    require(totalPaise in count.toLong()..MAX_PAISE)
    val base = totalPaise / count
    val remainder = totalPaise % count
    return List(count) { if (it < remainder) base + 1 else base }
}

private val upiId = Regex("""[A-Za-z0-9]+(?:[._-][A-Za-z0-9]+)*@[A-Za-z0-9]+(?:[.-][A-Za-z0-9]+)*""")

/** Syntax check only. The payment app must resolve the recipient. */
fun validUpiId(value: String): Boolean = value.length <= 128 && upiId.matches(value)
