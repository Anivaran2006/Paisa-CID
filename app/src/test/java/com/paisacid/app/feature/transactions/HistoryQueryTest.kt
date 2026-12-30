package com.paisacid.app.feature.transactions

import com.paisacid.app.core.model.Category
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import com.paisacid.app.core.model.Payment
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class HistoryQueryTest {
    private val jan = LocalDate.of(2025, 1, 1)
    private val dec = jan.minusDays(1)
    private val food = Entry("1", Kind.EXPENSE, 12050, jan, Category.FOOD, Payment.CASH, note = "Lassi")
    private val fare = Entry("2", Kind.EXPENSE, 500, dec, Category.TRAVEL, Payment.UPI)
    private val income = Entry("3", Kind.INCOME, 10000000, jan, source = "Salary")
    private val rows = listOf(fare, food, income)

    @Test fun localCalendarPreservesEntryOrderWithinEachDay() {
        val groups = HistoryQuery().groups(rows, jan)
        assertEquals(listOf(jan, dec), groups.keys.toList())
        assertEquals(listOf(food, income), groups[jan])
    }

    @Test fun filtersIntersectAndPreviousMonthCrossesYearBoundary() {
        val query = HistoryQuery(text = "  uPi  ", selected = "Travel", period = Period.LAST_MONTH)
        assertEquals(mapOf(dec to listOf(fare)), query.groups(rows, jan))
        assertEquals(emptyMap<LocalDate, List<Entry>>(), query.copy(period = Period.THIS_MONTH).groups(rows, jan))
    }

    @Test fun customRangeIncludesBothEndpointsAndSearchFindsGroupedAmounts() {
        val range = HistoryQuery(period = Period.CUSTOM, start = dec.toEpochDay(), end = jan.toEpochDay())
        assertEquals(listOf(jan, dec), range.groups(rows, jan).keys.toList())
        assertEquals(mapOf(jan to listOf(income)), range.copy(text = "₹1,00,000").groups(rows, jan))
        assertEquals(mapOf(jan to listOf(food)), range.copy(text = "lassi").groups(rows, jan))
    }
}
