package com.paisacid.app.domain

import com.paisacid.app.core.model.Category
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import com.paisacid.app.core.model.Ledger
import com.paisacid.app.core.model.Payment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

class FinanceTest {
    private val today = LocalDate.of(2024, 1, 5)
    private val month = YearMonth.from(today)
    private fun expense(amount: Long, day: LocalDate = today, category: Category = Category.FOOD) =
        Entry(UUID.randomUUID().toString(), Kind.EXPENSE, amount, day, category, Payment.UPI)

    private fun income(amount: Long, day: LocalDate = today) =
        Entry(UUID.randomUUID().toString(), Kind.INCOME, amount, day, source = "Salary")

    private fun report(vararg entries: Entry) = summarize(Ledger(entries.toList()), month, today)

    @Test fun parsesExactPaiseAndFormatsIndianGroups() {
        assertEquals(1L, parsePaise(".01"))
        assertEquals(101L, parsePaise("1.01"))
        assertEquals(1_050L, parsePaise("10.5"))
        assertEquals(MAX_PAISE, parsePaise(" ₹99,99,99,999.99 "))
        assertEquals("-₹1,23,456.05", money(-12_345_605L))
        assertEquals("₹0", money(0))
        assertEquals("₹1.50", money(150))
        assertEquals("-92233720368547758.08", amountText(Long.MIN_VALUE))
        for (value in listOf(1L, 99L, 100L, 1_001L, 12_345_678L, MAX_PAISE)) {
            assertEquals(value, parsePaise(amountText(value)))
            assertEquals(value, parsePaise(money(value)))
        }
    }

    @Test fun doesNotRoundOrAcceptInvalidAmounts() {
        for (value in listOf("", ".", "0", "0.00", "-1", "NaN", "+5", "1e3", "1.999", "1,00",
            "1 000", "1..0", "1000000000", "999999999999999999999999999999999")) {
            assertNull(value, parsePaise(value))
        }
    }

    @Test fun rejectsMissingAndContradictoryFields() {
        val food = expense(1)
        assertNull(validationError(food, today))
        assertNull(validationError(income(MAX_PAISE), today))
        assertNull(validationError(food.copy(note = "🕵".repeat(500)), today))
        val invalid = listOf(
            food.copy(id = "bad"), food.copy(category = null), food.copy(payment = null),
            food.copy(source = "unexpected"), food.copy(date = today.plusDays(1)),
            food.copy(date = LocalDate.of(1899, 12, 31)), food.copy(note = "a".repeat(501)),
            income(1).copy(source = "   "), income(1).copy(source = "a".repeat(81)),
            income(1).copy(category = Category.FOOD), income(1).copy(payment = Payment.BANK),
            income(0), expense(-1), expense(MAX_PAISE + 1), income(1).copy(note = "\u0000"),
        )
        invalid.forEach { assertNotNull(validationError(it, today)) }
    }

    @Test fun emptyLedgerAndNoIncomeAreValid() {
        val empty = report()
        assertEquals(0L, empty.balance)
        assertEquals(0L, empty.expenses)
        assertNull(empty.topCategory)
        assertNull(empty.remaining)
        assertTrue(empty.insights.isEmpty())
        assertEquals(BudgetStatus.UNSET, empty.budgetStatus)
        val spent = report(expense(112))
        assertEquals(-112L, spent.balance)
        assertEquals(0L, spent.income)
        assertFalse(spent.insights.any { "%" in it })
    }

    @Test fun distinguishesAllTimeBalanceFromLocalMonthAndDayAcrossNewYear() {
        val lastDay = LocalDate.of(2023, 12, 31)
        val s = report(
            income(50_000, lastDay), expense(3_000, lastDay), income(200),
            expense(101, today.minusDays(4)), expense(99), expense(105, category = Category.BILLS),
        )
        assertEquals(46_895L, s.balance)
        assertEquals(200L, s.income)
        assertEquals(305L, s.expenses)
        assertEquals(204L, s.todayExpenses)
        assertEquals(3_000L, s.previousExpenses)
        assertEquals(listOf(0L, 0L, 0L, 0L, 3_000L, 305L), s.monthly.values.toList())
        assertEquals(101L, s.daily.first())
        assertEquals(204L, s.daily[4])
        assertEquals(s.expenses, s.daily.sum())
        assertEquals(Category.FOOD, s.topCategory)
        assertEquals(mapOf(Category.FOOD to 200L, Category.BILLS to 105L), s.categoryTotals)
    }

    @Test fun recalculatesAfterEditingMovingAndRemovingTransactions() {
        val original = expense(2_000)
        assertEquals(-2_000L, report(original).balance)
        val edited = original.copy(amountPaise = 100, category = Category.TRAVEL)
        assertEquals(mapOf(Category.TRAVEL to 100L), report(edited).categoryTotals)
        val moved = report(edited.copy(date = today.minusMonths(1)))
        assertEquals(-100L, moved.balance)
        assertEquals(0L, moved.expenses)
        assertEquals(0L, report().balance)
    }

    @Test fun leapDayAndThresholdsRespectEveryPaisa() {
        val leap = LocalDate.of(2024, 2, 29)
        val february = YearMonth.from(leap)
        val ledger = Ledger(listOf(expense(102, leap)), mapOf(february to 101L))
        val s = summarize(ledger, february, today = leap.plusDays(1))
        assertEquals(29, s.daily.size)
        assertEquals(102L, s.daily.last())
        assertEquals(-1L, s.remaining)
        assertEquals(BudgetStatus.REACHED, s.budgetStatus)
        assertEquals(BudgetStatus.SAFE, budgetStatus(79, 100))
        assertEquals(BudgetStatus.NEAR, budgetStatus(80, 100))
        assertEquals(BudgetStatus.SAFE, budgetStatus(80, 101))
        assertEquals(BudgetStatus.NEAR, budgetStatus(81, 101))
        assertEquals(BudgetStatus.REACHED, budgetStatus(101, 101))
        assertEquals(BudgetStatus.SAFE, budgetStatus(0, 1))
    }

    @Test fun insightsUseMatchingDaysAndAvoidFalseClaimsForTies() {
        val s = report(
            expense(10_000, today.minusMonths(1)), expense(50_000, today.minusMonths(1).plusDays(1)),
            expense(4_100), expense(4_100, category = Category.TRAVEL),
        )
        assertTrue(s.insights.any { "18% kam" in it && "₹100" in it && "₹82" in it })
        assertFalse(s.insights.any { "highest" in it })
        assertEquals(60_000L, s.previousExpenses)
    }

    @Test fun categoryComparisonIsBasedOnTheLargestRupeeChangeWithARealBaseline() {
        val prior = today.minusMonths(1)
        val s = report(
            expense(100_000, prior, Category.TRAVEL), expense(82_000, today, Category.TRAVEL),
            expense(100, prior), expense(2_000), expense(9_000, today, Category.HEALTH),
        )
        assertTrue(s.insights.any { "Travel spending 18% kam" in it && "₹1,000 → ₹820" in it })
        assertFalse(s.insights.any { "Health spending" in it })
    }
}
