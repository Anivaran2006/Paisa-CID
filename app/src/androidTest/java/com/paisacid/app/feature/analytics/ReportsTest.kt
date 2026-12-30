package com.paisacid.app.feature.analytics

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.paisacid.app.core.design.CasebookTheme
import com.paisacid.app.core.model.*
import com.paisacid.app.domain.summarize
import org.junit.Rule
import org.junit.Test
import java.time.YearMonth
import java.util.UUID

class ReportsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun inspectAdjacentDaysAndSwitchMonthsInDarkMode() {
        val feb = YearMonth.of(2024, 2)
        val data = Ledger(entries = listOf(
            Entry(UUID.randomUUID().toString(), Kind.EXPENSE, 1234L, feb.atDay(28), Category.FOOD, Payment.UPI),
            Entry(UUID.randomUUID().toString(), Kind.EXPENSE, 4000L, feb.atDay(29), Category.TRAVEL, Payment.CARD)
        ))
        rule.setContent {
            var selected by remember { mutableStateOf(feb) }
            CasebookTheme(dark = true) {
                Reports(summarize(data, selected, feb.atEndOfMonth()), feb) { selected = it }
            }
        }
        rule.onNodeWithContentDescription("Next month").assertIsNotEnabled()
        rule.onNodeWithText("29 Feb  ·  ₹40").performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescription("Earlier day").performScrollTo().performClick()
        rule.onNodeWithText("28 Feb  ·  ₹12.34").assertExists()
        rule.onNodeWithContentDescription("Previous month").performScrollTo().performClick()
        rule.onNodeWithText("No expenses recorded for January 2024.").assertExists()
        rule.onNodeWithText("Back to this month").performScrollTo().performClick()
        rule.onNodeWithText("February 2024").assertExists()
    }
}
