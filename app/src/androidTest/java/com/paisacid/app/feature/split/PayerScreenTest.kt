package com.paisacid.app.feature.split

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.paisacid.app.core.design.CasebookTheme
import com.paisacid.app.domain.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Simulate organizer and payer independently. No accounts, network or external app launches. */
class PayerScreenTest {
    @get:Rule val compose = createComposeRule()
    private val destination = "organizer@bank"
    private val asha = Recipient("a", "Asha", "+919000000001", "", "asha@example.com")
    private val zoya = Recipient("z", "Zoya", "+919000000002", "", "zoya@example.com")

    @Test fun organizerAssignsTwoPayersInOrderToOneUpiIdAndCannotPayForThem() {
        val people = listOf(asha, zoya)
        var plan by mutableStateOf<SplitPlan?>(null)
        var received: Int? = null
        compose.setContent {
            CasebookTheme(dark = true) {
                SplitScreen(
                    plan = plan, busy = false, error = null, cloud = true, inboxCount = 0,
                    onCreate = { total, count, receiver ->
                        val parts = splitPaise(total, count).mapIndexed { i, paise ->
                            SplitPart(i + 1, paise, receiver)
                        }
                        plan = SplitPlan("sample", total, parts, receiver)
                    },
                    recipients = people, onSaveRecipient = {}, onDeleteRecipient = {},
                    onAssign = { current, indices, ids ->
                        val assignments = indices.zip(ids).toMap()
                        plan = current.copy(parts = current.parts.map { part ->
                            part.copy(recipient = people.find { it.id == assignments[part.index] })
                        })
                    },
                    onPay = { _, _, _ -> fail("The organizer cannot authorize a payer’s share") },
                    onResolve = { _, _, _ -> fail("Only the payer reviews a UPI handoff") },
                    onNotify = { fail("Collect uses account delivery") },
                    onReceived = { _, index -> received = index },
                    onPublish = {}, onInbox = {}, delivery = null, onClear = {}, onDismissError = {}
                )
            }
        }

        node("splitCollect").assertIsSelected()
        node("splitTotal").performScrollTo().performTextReplacement("100")
        node("splitCount").performScrollTo().performTextReplacement("3")
        node("splitCreate").assertIsNotEnabled()
        node("splitReceiverUpi").performScrollTo().performTextReplacement(destination)
        node("splitCreate").performScrollTo().performClick()
        node("splitList").performScrollToNode(hasTestTag("splitAssign"))
        node("splitAssign").performClick()
        // The first person chosen gets the extra paisa, regardless of the directory sort order.
        node("recipientSelect${zoya.mobile}").performScrollTo().performClick()
        node("recipientSelect${asha.mobile}").performScrollTo().performClick()
        node("recipientAssign").assertTextContains("Assign & send").performClick()
        compose.runOnIdle {
            val saved = requireNotNull(plan)
            assertEquals(destination, saved.collectTo)
            assertTrue(saved.parts.all { it.receiver == destination })
            assertEquals(listOf(zoya, asha, null), saved.parts.map { it.recipient })
            assertEquals(listOf(3334L, 3333L, 3333L), saved.parts.map { it.paise })
            assertNull(received)
        }
        node("splitList").performScrollToNode(hasTestTag("splitReceived1"))
        compose.onNodeWithText(zoya.email).assertExists()
        node("splitPart1").assertHasNoClickAction()
        node("splitPay").assertDoesNotExist()
        node("splitNotify1").assertDoesNotExist()
        node("splitReceived1").performScrollTo().performClick()
        node("splitReceivedConfirm").assertExists()
        compose.runOnIdle { assertNull(received) }
        node("splitReceivedConfirm").performClick()
        compose.runOnIdle { assertEquals(1, received) }
    }

    @Test fun payerSeesOnlyTheirShareAndMustConfirmBeforeLaunchingUpi() {
        val request = PaymentRequest("sample-share", 2, 3333L, destination)
        val launches = mutableListOf<PaymentRequest>()
        var current by mutableStateOf(request)
        compose.setContent {
            CasebookTheme(dark = true) {
                Inbox(
                    requests = listOf(current), busy = false, error = null,
                    onRefresh = {}, onClose = {},
                    onPay = { launches.add(it); current = it.copy(status = PartStatus.REVIEW) },
                    onResolve = { part, paid ->
                        current = part.copy(status = if (paid) PartStatus.PAID else PartStatus.OPEN)
                    }
                )
            }
        }
        compose.onNodeWithText("Your share").assertExists()
        compose.onNodeWithContentDescription(money(3333L)).assertExists()
        compose.onNodeWithText(destination).assertExists()
        compose.onNodeWithContentDescription(money(10_000L)).assertDoesNotExist()
        compose.onNodeWithContentDescription(money(3334L)).assertDoesNotExist()
        node("inboxPay1").assertDoesNotExist()
        node("inboxPay2").performScrollTo().performClick()
        compose.onNodeWithText("Unverified request").assertExists()
        compose.runOnIdle { assertTrue(launches.isEmpty()) }
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        node("inboxConfirm").assertDoesNotExist()
        node("inboxPay2").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(launches.isEmpty()) }
        node("inboxConfirm").performScrollTo().performClick()
        node("inboxPay2").assertDoesNotExist()
        node("inboxPaid").performScrollTo().performClick()
        compose.onNodeWithText("Marked paid").assertExists()
        node("inboxPay2").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(request), launches) }
    }

    @Test fun qrIsHiddenIfTheOrganizerWithdrawsTheShareWhileItIsUnderReview() {
        val share = PaymentRequest("sample-qr", 1, 17500, destination)
        var current by mutableStateOf(share)
        var active by mutableStateOf(mapOf(share.id to share))
        compose.setContent {
            CasebookTheme(dark = true) {
                Inbox(listOf(current), false, null, onRefresh = {}, onClose = {},
                    onPay = { fail("A QR must not launch another app") },
                    onResolve = { _, _ -> fail("A withdrawal must not mark a payment") },
                    activeRequests = active,
                    onQr = { current = it.copy(status = PartStatus.REVIEW) })
            }
        }
        node("inboxPay1").performScrollTo().performClick()
        node("inboxQr").performScrollTo().performClick()
        compose.waitUntil(30_000) {
            compose.onAllNodesWithTag("paymentQr").fetchSemanticsNodes().isNotEmpty()
        }
        node("savePaymentQr").assertExists()
        compose.runOnIdle { active = emptyMap() }
        node("paymentQr").assertDoesNotExist()
        node("savePaymentQr").assertDoesNotExist()
        node("inboxPaid").assertExists()
        node("inboxFailed").assertExists()
    }

    private fun node(tag: String) = compose.onNodeWithTag(tag)
}
