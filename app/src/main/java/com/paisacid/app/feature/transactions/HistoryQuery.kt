package com.paisacid.app.feature.transactions

import com.paisacid.app.core.model.Entry
import com.paisacid.app.domain.amountText
import com.paisacid.app.domain.money
import java.time.LocalDate
import java.time.YearMonth

internal enum class Period(val label: String) {
    ALL("All dates"), TODAY("Today"), THIS_MONTH("This month"), LAST_MONTH("Last month"), CUSTOM("Date range")
}

internal data class HistoryQuery(
    val text: String = "",
    val selected: String? = null,
    val period: Period = Period.ALL,
    val start: Long? = null,
    val end: Long? = null
) {
    fun groups(entries: List<Entry>, today: LocalDate): Map<LocalDate, List<Entry>> {
        val month = YearMonth.from(today)
        val range = when (period) {
            Period.ALL -> null
            Period.TODAY -> today..today
            Period.THIS_MONTH -> month.atDay(1)..month.atEndOfMonth()
            Period.LAST_MONTH -> month.minusMonths(1).atDay(1)..month.atDay(1).minusDays(1)
            Period.CUSTOM -> LocalDate.ofEpochDay(requireNotNull(start))..LocalDate.ofEpochDay(requireNotNull(end))
        }
        val term = text.trim()
        val canMatchAmount = term.isNotEmpty() && term.all { it.isDigit() || it in "₹.," }
        return entries.asSequence()
            .filter { selected == null || it.kind.label == selected || it.category?.label == selected }
            .filter { range == null || it.date in range }
            .filter {
                term.isEmpty() || it.note.contains(term, true) || it.source.contains(term, true) ||
                    it.category?.label?.contains(term, true) == true || it.payment?.label?.contains(term, true) == true ||
                    it.kind.label.contains(term, true) ||
                    canMatchAmount && (amountText(it.amountPaise).contains(term) || money(it.amountPaise).contains(term))
            }
            .groupBy { it.date }.toSortedMap(reverseOrder())
    }
}
