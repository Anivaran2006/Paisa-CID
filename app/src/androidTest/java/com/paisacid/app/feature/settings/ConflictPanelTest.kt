package com.paisacid.app.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paisacid.app.core.design.CasebookTheme
import com.paisacid.app.core.model.Conflict
import com.paisacid.app.core.model.ConflictVersion
import com.paisacid.app.core.model.Ledger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
class ConflictPanelTest {
    @get:Rule val ui = createComposeRule()

    @Test fun confirmationBelongsToTheExactPairOfVersions() {
        val decisions = mutableListOf<Pair<String, Boolean>>()
        val record = mutableStateOf(
            Conflict(
                "first", YearMonth.of(2024, 4),
                ConflictVersion(null, 150_000), ConflictVersion(null, null),
            ),
        )
        ui.setContent {
            CasebookTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ConflictPanel(Ledger(unresolved = listOf(record.value))) { key, mine ->
                        decisions.add(key to mine)
                    }
                }
            }
        }
        ui.onNodeWithText("Use cloud version").performScrollTo().performClick()
        ui.onNodeWithText("Keep the deletion?").assertExists()
        ui.runOnIdle {
            assertTrue(decisions.isEmpty())
            record.value = record.value.copy(key = "second", remote = ConflictVersion(null, 10_000))
        }
        ui.onNodeWithText("Confirm").assertDoesNotExist()
        ui.onNodeWithText("Use phone version").performScrollTo().performClick()
        ui.onNodeWithText("Confirm").performClick()
        ui.runOnIdle { assertEquals(listOf("second" to true), decisions) }
    }
}
