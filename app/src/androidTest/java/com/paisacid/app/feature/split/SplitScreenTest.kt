package com.paisacid.app.feature.split

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.paisacid.app.core.database.CaseDatabase
import com.paisacid.app.core.design.CasebookTheme
import com.paisacid.app.data.LedgerRepository
import com.paisacid.app.data.SplitRepository
import com.paisacid.app.domain.PartStatus
import com.paisacid.app.domain.SplitPart
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SplitScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, CaseDatabase::class.java).build()
    private val requests = mutableListOf<Intent>()

    @After fun close() = db.close()

    @Test fun intentHasOnlyAnExactInrAmountAndReceiver() {
        val part = SplitPart(1, 9L, "demo.test-1@bank", PartStatus.REVIEW)
        val intent = upiRequest(part)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        val uri = requireNotNull(intent.data)
        assertEquals("upi", uri.scheme)
        assertEquals("pay", uri.authority)
        assertEquals(setOf("pa", "pn", "am", "cu"), uri.queryParameterNames)
        assertEquals(part.receiver, uri.getQueryParameter("pa"))
        assertEquals("INR", uri.getQueryParameter("cu"))
        assertEquals("0.09", uri.getQueryParameter("am"))
        assertEquals("50.00", upiRequest(part.copy(paise = 5000)).data?.getQueryParameter("am"))
        assertTrue(runCatching { upiRequest(part.copy(receiver = "a@bank&am=55")) }.isFailure)
        assertTrue(runCatching { upiRequest(part.copy(status = PartStatus.PAID)) }.isFailure)
    }

    @Test fun chooseSecondPartCheckExactRequestAndConfirmManually() {
        createPlan(Handoff.OPENED)
        node("splitPart2").performScrollTo().performClick()
        node("splitReceiver").performTextInput("fake@bank&am=20")
        node("splitPay").assertIsNotEnabled()
        node("splitReceiver").performTextReplacement("demo@bank")
        node("splitPay").performScrollTo().performClick()
        node("splitPaid")
        compose.runOnIdle {
            val uri = requireNotNull(requests.single().data)
            assertEquals("demo@bank", uri.getQueryParameter("pa"))
            assertEquals("33.33", uri.getQueryParameter("am"))
        }
        node("splitClear").assertIsNotEnabled()
        node("splitUnpaid").performScrollTo().performClick()
        enabled("splitPart2").performScrollTo().performClick()
        node("splitReceiver").assertTextContains("demo@bank")
        node("splitPay").performScrollTo().performClick()
        enabled("splitPaid").performScrollTo().performClick()
        enabled("splitClear")
        node("splitPart2").assertIsNotEnabled()
        node("splitPart1").assertIsEnabled()
        node("splitClear").performScrollTo().performClick()
        node("splitClearConfirm").performClick()
        node("splitTotal")
        compose.runOnIdle { assertEquals(2, requests.size) }
    }

    @Test fun unavailableAppReleasesThePartAndExplainsWhatHappened() {
        createPlan(Handoff.UNAVAILABLE)
        node("splitPart1").performScrollTo().performClick()
        node("splitReceiver").performTextInput("demo@bank")
        node("splitPay").performScrollTo().performClick()
        waitFor(hasText("compatible UPI app", substring = true))
        enabled("splitPart1")
        compose.onNodeWithTag("splitPaid").assertDoesNotExist()
        compose.runOnIdle { assertEquals("33.34", requests.single().data?.getQueryParameter("am")) }
    }

    private fun createPlan(result: Handoff) {
        compose.setContent {
            val model = viewModel { SplitModel(SplitRepository(db), LedgerRepository.LOCAL) }
            CasebookTheme(dark = true) {
                SplitRoute(model, active = true) { _, part ->
                    // Inspect the real request without ever starting an external app.
                    requests.add(upiRequest(part))
                    result
                }
            }
        }
        node("splitTotal").performTextReplacement("0.02")
        node("splitCount").performTextReplacement("3")
        node("splitCreate").assertIsNotEnabled()
        node("splitTotal").performTextReplacement("100")
        node("splitCreate").performScrollTo().performClick()
        enabled("splitPart1")
    }

    private fun waitFor(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(15_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1 }
        return compose.onNode(matcher)
    }

    private fun node(tag: String) = waitFor(hasTestTag(tag))
    private fun enabled(tag: String) = waitFor(hasTestTag(tag) and isEnabled())
}
