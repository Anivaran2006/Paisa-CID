package com.paisacid.app.core.model

import java.time.LocalDate
import java.time.YearMonth

enum class Kind(val label: String) {
    EXPENSE("Expense"), INCOME("Income")
}

enum class Category(val label: String) {
    FOOD("Food"), TRAVEL("Travel"), SHOPPING("Shopping"), EDUCATION("Education"),
    ENTERTAINMENT("Entertainment"), BILLS("Bills"), HEALTH("Health"), OTHER("Other")
}

enum class Payment(val label: String) {
    CASH("Cash"), UPI("UPI"), BANK("Bank"), CARD("Card")
}

/** Amounts are positive. Only [kind] determines the sign. A date is a local calendar day. */
data class Entry(
    val id: String,
    val kind: Kind,
    val amountPaise: Long,
    val date: LocalDate,
    val category: Category? = null,
    val payment: Payment? = null,
    val source: String = "",
    val note: String = "",
)

/** Empty values represent a deletion. The key binds a decision to this exact pair of versions. */
data class ConflictVersion(val entry: Entry?, val limitPaise: Long?)

data class Conflict(
    val key: String,
    val budgetMonth: YearMonth?,
    val local: ConflictVersion,
    val remote: ConflictVersion,
)

/** An immutable snapshot for one owner. Pending includes changes awaiting a conflict decision. */
data class Ledger(
    val entries: List<Entry> = emptyList(),
    val budgets: Map<YearMonth, Long> = emptyMap(),
    val pending: Int = 0,
    val unresolved: List<Conflict> = emptyList(),
) {
    val conflicts: Int get() = unresolved.size
}
