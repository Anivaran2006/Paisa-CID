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
import com.paisacid.app.domain.money
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RecipientFlowTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, CaseDatabase::class.java).build()
    private val repo = SplitRepository(db)
    private val owner = LedgerRepository.LOCAL

    @After fun close() = db.close()

    @Test fun selectionOrderDeterminesThePayeeAndOnlyThePaidRecipientIsNotifiedOnRequest() {
        val payments = mutableListOf<Intent>()
        val notifications = mutableListOf<SplitPart>()
        compose.setContent {
            val model = viewModel { SplitModel(repo, owner) }
            CasebookTheme(dark = true) {
                // Capture both handoffs in memory. Never open an external payment or messaging app.
                SplitRoute(model, active = true, notify = { _, part ->
                    notifications.add(part)
                    true
                }) { _, part ->
                    payments.add(upiRequest(part))
                    Handoff.OPENED
                }
            }
        }

        enabled("splitTotal").performTextReplacement("100")
        enabled("splitCount").performTextReplacement("3")
        enabled("splitCreate").performScrollTo().performClick()
        enabled("splitAssign").performScrollTo().performClick()
        add("Asha", "9000000001", "asha@bank")
        add("Zoya", "9000000002", "zoya@bank")
        // Select in reverse alphabetical order to catch accidental sorting by the directory.
        enabled("recipientSelect+919000000002").performScrollTo().performClick()
        enabled("recipientSelect+919000000001").performScrollTo().performClick()
        enabled("recipientAssign").performClick()

        val plan = runBlocking {
            withTimeout(20_000) {
                requireNotNull(repo.observe(owner).first { it?.parts?.get(1)?.recipient != null })
            }
        }
        assertEquals(listOf("Zoya", "Asha", null), plan.parts.map { it.recipient?.name })
        assertEquals("asha@bank", plan.parts[1].recipient?.upiId)
        assertEquals("+919000000001", plan.parts[1].recipient?.mobile)
        assertThrows(IllegalArgumentException::class.java) { notificationRequest(plan.parts.first()) }
        compose.runOnIdle {
            assertTrue(payments.isEmpty())
            assertTrue(notifications.isEmpty())
        }

        enabled("splitPart1", "Zoya").performScrollTo().performClick()
        enabled("splitPay").performScrollTo().performClick()
        val confirm = enabled("splitPaid")
        compose.runOnIdle {
            val uri = requireNotNull(payments.single().data)
            assertEquals("zoya@bank", uri.getQueryParameter("pa"))
            assertEquals("33.34", uri.getQueryParameter("am"))
            assertTrue(notifications.isEmpty())
        }
        confirm.performScrollTo().performClick()
        val notify = enabled("splitNotify1")
        compose.onNodeWithTag("splitNotify2").assertDoesNotExist()
        compose.runOnIdle { assertTrue(notifications.isEmpty()) }
        notify.performScrollTo().performClick()
        compose.runOnIdle {
            val part = notifications.single()
            assertEquals(PartStatus.PAID, part.status)
            assertEquals(1, part.index)
            assertEquals(3334L, part.paise)
            assertEquals("+919000000002", part.recipient?.mobile)
            assertEquals("Zoya", part.recipient?.name)
            assertEquals(1, payments.size)

            val draft = notificationRequest(part)
            assertEquals(Intent.ACTION_SENDTO, draft.action)
            assertEquals("smsto", draft.data?.scheme)
            assertEquals("+919000000002", draft.data?.schemeSpecificPart)
            val message = requireNotNull(draft.getStringExtra("sms_body"))
            assertTrue(message.contains("Zoya"))
            assertTrue(message.contains(money(part.paise)))
            assertFalse(message.contains("@bank"))
            assertFalse(message.contains("Asha"))
            assertFalse(message.contains("9000000001"))
            assertFalse(message.contains(money(plan.parts[1].paise)))
        }
    }

    private fun add(name: String, mobile: String, upiId: String) {
        enabled("recipientAdd").performClick()
        enabled("recipientName").performScrollTo().performTextReplacement(name)
        enabled("recipientMobile").performScrollTo().performTextReplacement(mobile)
        enabled("recipientUpi").performScrollTo().performTextReplacement(upiId)
        enabled("recipientSave").performScrollTo().performClick()
        enabled("recipientSelect+91$mobile")
    }

    private fun enabled(tag: String, text: String? = null): SemanticsNodeInteraction {
        val node = hasTestTag(tag) and isEnabled()
        val matcher = if (text == null) node else node and hasText(text, substring = true)
        compose.waitUntil(20_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1 }
        return compose.onNode(matcher)
    }
}
