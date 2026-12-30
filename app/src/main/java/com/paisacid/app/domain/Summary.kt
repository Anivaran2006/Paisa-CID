package com.paisacid.app.domain

import com.paisacid.app.core.model.Category
import com.paisacid.app.core.model.Kind
import com.paisacid.app.core.model.Ledger
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

enum class BudgetStatus { UNSET, SAFE, NEAR, REACHED }

/** All values are paise. [daily] starts at the 1st, [monthly] is oldest month first. */
data class Summary(
    val month: YearMonth,
    val balance: Long,
    val income: Long,
    val expenses: Long,
    val todayExpenses: Long,
    val categoryTotals: Map<Category, Long>,
    val daily: List<Long>,
    val monthly: Map<YearMonth, Long>,
    val previousExpenses: Long,
    val budget: Long?,
    val insights: List<String>,
) {
    val topCategory: Category? = categoryTotals.keys.firstOrNull()
    val remaining: Long? = budget?.minus(expenses)
    val budgetStatus = budgetStatus(expenses, budget)
}

fun budgetStatus(expenses: Long, budget: Long?): BudgetStatus = when {
    budget == null -> BudgetStatus.UNSET
    expenses >= budget -> BudgetStatus.REACHED
    expenses >= budget - budget / 5 -> BudgetStatus.NEAR // ceil(80%), no floating-point boundary
    else -> BudgetStatus.SAFE
}

/** One pass over the ledger. Balance covers all entries and today is independent of report month. */
fun summarize(ledger: Ledger, month: YearMonth, today: LocalDate = LocalDate.now()): Summary {
    var balance = 0L
    var income = 0L
    var todayExpenses = 0L
    val daily = LongArray(month.lengthOfMonth())
    val byCategory = mutableMapOf<Category, Long>()
    val months = (5L downTo 0L).associate { month.minusMonths(it) to 0L }.toMutableMap()
    val previous = month.minusMonths(1)
    val current = YearMonth.from(today) == month
    val through = if (current) minOf(today.dayOfMonth, previous.lengthOfMonth()) else null
    val comparablePrior = LongArray(Category.entries.size)
    val comparableNow = LongArray(Category.entries.size)

    for (entry in ledger.entries) {
        val amount = entry.amountPaise
        val period = YearMonth.from(entry.date)
        if (entry.kind == Kind.INCOME) {
            balance = Math.addExact(balance, amount)
            if (period == month) income = Math.addExact(income, amount)
            continue
        }
        balance = Math.subtractExact(balance, amount)
        if (entry.date == today) todayExpenses = Math.addExact(todayExpenses, amount)
        if (period !in months) continue
        months[period] = Math.addExact(months.getValue(period), amount)
        val day = entry.date.dayOfMonth
        val comparable = through == null || day <= through
        val category = requireNotNull(entry.category)
        if (period == previous && comparable) comparablePrior[category.ordinal] += amount
        if (period != month) continue
        daily[day - 1] += amount
        byCategory[category] = byCategory.getOrDefault(category, 0L) + amount
        if (comparable) comparableNow[category.ordinal] += amount
    }

    val expenses = months.getValue(month)
    val ranked = byCategory.entries.sortedWith(
        compareByDescending<Map.Entry<Category, Long>> { it.value }.thenBy { it.key.ordinal },
    ).associate { it.key to it.value }
    return Summary(
        month = month,
        balance = balance,
        income = income,
        expenses = expenses,
        todayExpenses = todayExpenses,
        categoryTotals = ranked,
        daily = daily.toList(),
        monthly = months,
        previousExpenses = months.getValue(previous),
        budget = ledger.budgets[month],
        insights = explainSpending(month, ranked, comparableNow, comparablePrior, through),
    )
}

private val periodLabel = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

/** A current month compares matching calendar days only. No percentage without a baseline. */
private fun explainSpending(
    month: YearMonth,
    ranked: Map<Category, Long>,
    current: LongArray,
    previous: LongArray,
    through: Int?,
): List<String> = buildList {
    val top = ranked.entries.firstOrNull() ?: return@buildList
    val period = if (through == null) month.format(periodLabel) + " mein" else "is mahine"
    add("${top.key.label} pe $period ${money(top.value)} kharch hue.")
    if (ranked.size > 1 && ranked.values.count { it == top.value } == 1) {
        add("${top.key.label} tumhari highest spending category hai.")
    }
    val prior = previous.sum()
    if (prior == 0L) return@buildList
    val comparison = when (through) {
        null -> "Pichhle mahine se"
        1 -> "Pichhle mahine ke pehle din se"
        else -> "Din 1–$through, pichhle mahine se"
    }
    add("$comparison total spending ${difference(current.sum(), prior)}")

    // Choose the largest absolute movement among categories observed in both periods.
    val index = current.indices.filter { current[it] > 0 && previous[it] > 0 && current[it] != previous[it] }
        .maxByOrNull { abs(current[it] - previous[it]) } ?: return@buildList
    if (ranked.size > 1 || previous[index] != prior) {
        val category = Category.entries[index].label
        add("$comparison $category spending ${difference(current[index], previous[index])}")
    }
}

private fun difference(now: Long, prior: Long): String {
    val delta = now - prior
    val direction = if (delta < 0) "kam" else "zyada"
    val percentage = BigDecimal.valueOf(delta).abs().movePointRight(2)
        .divide(BigDecimal.valueOf(prior), 1, RoundingMode.HALF_UP)
    val change = when {
        delta == 0L -> "same hai"
        percentage.signum() == 0 -> "${money(abs(delta))} $direction hai"
        else -> "${percentage.stripTrailingZeros().toPlainString()}% $direction hai"
    }
    return "$change (${money(prior)} → ${money(now)})."
}
