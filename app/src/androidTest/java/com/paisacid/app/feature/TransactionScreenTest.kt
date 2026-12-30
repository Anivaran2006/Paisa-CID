package com.paisacid.app.feature

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.paisacid.app.core.design.CasebookTheme
import com.paisacid.app.core.model.Category
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import com.paisacid.app.core.model.Payment
import com.paisacid.app.feature.transactions.EntryScreen
import com.paisacid.app.feature.transactions.HistoryScreen
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

class TransactionScreenTest {
    @get:Rule val rule = createComposeRule()
    private val today = LocalDate.now()
    private val food = Entry(
        id = UUID.randomUUID().toString(), kind = Kind.EXPENSE, amountPaise = 7250, date = today,
        category = Category.FOOD, payment = Payment.CASH, note = "Kachori"
    )
    private val salary = Entry(
        id = UUID.randomUUID().toString(), kind = Kind.INCOME, amountPaise = 12_00_000L,
        date = today.minusDays(1), source = "Salary"
    )

    @Test fun addingAnExpenseRejectsFractionsOfAPaisaAndPreservesInputs() {
        var saved: Entry? = null
        rule.setContent {
            CasebookTheme { EntryScreen(false, null, false, null, {}, { saved = it }) }
        }
        rule.onNodeWithTag("entry_amount").performScrollTo().performTextInput("70.505")
        rule.onNodeWithText("Travel").performScrollTo().performClick().assertIsSelected()
        rule.onNodeWithText("Card").performScrollTo().performClick().assertIsSelected()
        rule.onNodeWithTag("entry_note").performScrollTo().performTextInput("Metro")
        rule.onNodeWithTag("entry_save").performScrollTo().performClick()
        rule.runOnIdle { assertNull(saved) }
        rule.onNodeWithTag("entry_amount").performScrollTo().performTextReplacement("70.50")
        rule.onNodeWithTag("entry_save").performScrollTo().performClick()
        rule.runOnIdle {
            val entry = requireNotNull(saved)
            assertEquals(
                Entry(entry.id, Kind.EXPENSE, 7050L, today, Category.TRAVEL, Payment.CARD, note = "Metro"),
                entry
            )
        }
    }

    @Test fun addingIncomeRequiresASource() {
        var saved: Entry? = null
        rule.setContent {
            CasebookTheme { EntryScreen(true, null, false, null, {}, { saved = it }) }
        }
        rule.onNodeWithTag("entry_amount").performScrollTo().performTextInput("12000")
        rule.onNodeWithTag("entry_save").performScrollTo().performClick()
        rule.runOnIdle { assertNull(saved) }
        rule.onNodeWithTag("entry_source").performScrollTo().performTextInput("Salary")
        rule.onNodeWithTag("entry_save").performScrollTo().performClick()
        rule.runOnIdle {
            val entry = requireNotNull(saved)
            assertEquals(salary.copy(id = entry.id, date = today), entry)
        }
    }

    @Test fun editingFromHistoryPreservesOriginalIdAndUnchangedFields() {
        var saved: Entry? = null
        rule.setContent {
            var edit by remember { mutableStateOf<Entry?>(null) }
            CasebookTheme {
                if (edit == null) {
                    HistoryScreen(listOf(food, salary), onEdit = { edit = it }, onDelete = {}, onAdd = {})
                } else {
                    EntryScreen(false, edit, false, null, {}, { saved = it })
                }
            }
        }
        rule.onNodeWithTag("history_list").performScrollToNode(hasText("Kachori"))
        rule.onNodeWithText("Kachori").performClick()
        rule.onNodeWithTag("entry_amount").performScrollTo().performTextReplacement("86.75")
        rule.onNodeWithText("UPI").performScrollTo().performClick()
        rule.onNodeWithTag("entry_save").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(food.copy(amountPaise = 8675, payment = Payment.UPI), saved) }
    }

    @Test fun searchAndConfirmDelete() {
        var deleted: Entry? = null
        rule.setContent {
            CasebookTheme { HistoryScreen(listOf(food, salary), {}, { deleted = it }, {}) }
        }
        rule.onNodeWithTag("history_search").performTextInput("kachori")
        rule.onNodeWithText("Salary").assertDoesNotExist()
        rule.onNodeWithTag("history_list").performScrollToNode(hasText("Kachori"))
        rule.onNodeWithContentDescription("Delete Food", substring = true).performClick()
        rule.runOnIdle { assertNull(deleted) }
        rule.onNodeWithText("Delete").performClick()
        rule.runOnIdle { assertEquals(food, deleted) }
    }
}
