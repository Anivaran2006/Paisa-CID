package com.paisacid.app.feature.split

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.paisacid.app.core.database.CaseDatabase
import com.paisacid.app.core.design.CasebookTheme
import com.paisacid.app.core.network.PaymentCloud
import com.paisacid.app.data.SplitRepository
import com.paisacid.app.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

/** Real Room, view models, assignment and payer UI. Only the remote service is simulated. */
class RequestDeliveryTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, CaseDatabase::class.java).build()
    private val repo = SplitRepository(db)
    private val organizer = UUID.randomUUID().toString()
    private val payer = UUID.randomUUID().toString()
    private val address = "receiver@example"
    private val assigned = mutableMapOf<String, PaymentRequest>()
    private val cloud = object : PaymentCloud {
        override val email = "organizer@example.com"
        override suspend fun publish(owner: String, plan: SplitPlan) {
            assertEquals(organizer, owner)
            for (part in plan.parts) {
                val recipient = part.recipient ?: continue
                assigned[recipient.email] = PaymentRequest(UUID.randomUUID().toString(), part.index,
                    part.paise, plan.collectTo)
            }
        }
        override suspend fun incoming(owner: String) =
            if (owner == payer) listOfNotNull(assigned["riya@example.com"]) else emptyList()
        override suspend fun reported(owner: String, id: String) = fail("No payment authorized")
        override suspend fun received(owner: String, plan: SplitPlan, index: Int) = fail("No money received")
        override suspend fun cancel(owner: String, planId: String) = fail("Unexpected cancellation")
    }

    @After fun close() = db.close()

    @Test fun assignmentPublishesAndTheSelectedPayerCanReviewTheirOwnQr() {
        val (plan, ids) = runBlocking {
            repo.saveRecipient(organizer, Recipient("", "Aarav", "9000000001", "", "aarav@example.com"))
            repo.saveRecipient(organizer, Recipient("", "Riya", "9000000002", "", "riya@example.com"))
            repo.create(organizer, 100_000L, 3, address)
            requireNotNull(repo.observe(organizer).first()) to repo.recipients(organizer).first().map { it.id }
        }
        lateinit var sender: SplitModel
        lateinit var receiver: SplitModel
        compose.setContent {
            sender = viewModel(key = "sender") { SplitModel(repo, organizer, cloud) }
            receiver = viewModel(key = "payer") { SplitModel(repo, payer, cloud) }
            CasebookTheme(dark = true) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SplitRoute(receiver, active = true) { _, _ -> error("No UPI launch expected") }
                }
            }
        }
        compose.runOnIdle { sender.assign(plan, listOf(1, 2), ids) }
        compose.waitUntil(30_000) { !sender.busy }
        compose.runOnIdle {
            assertNull(sender.error)
            assertEquals(2, assigned.size)
            receiver.openInbox()
        }
        waitFor("inboxPay2")
        compose.onNodeWithContentDescription(money(33333L)).assertExists()
        compose.onNodeWithContentDescription(money(33334L)).assertDoesNotExist()
        compose.onNodeWithText(address).assertExists()
        assertTrue(runBlocking { repo.inbox(organizer).first().isEmpty() })
        assertEquals(listOf(assigned["riya@example.com"]), runBlocking { repo.inbox(payer).first() })
        if (InstrumentationRegistry.getArguments().getString("captureGallery") == "true") {
            val image = compose.onNodeWithTag("inboxList").captureToImage().asAndroidBitmap()
            val folder = File(context.cacheDir, "gallery").apply { mkdirs() }
            File(folder, "payer.png").outputStream().use {
                check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        compose.onNodeWithTag("inboxPay2").performScrollTo().performClick()
        compose.onNodeWithTag("inboxQr").performScrollTo().performClick()
        waitFor("savePaymentQr")
        assertEquals(PartStatus.REVIEW, runBlocking { repo.inbox(payer).first().single().status })
        compose.onNodeWithTag("inboxFailed").performScrollTo().performClick()
        waitFor("inboxPay2")
        assertEquals(PartStatus.OPEN, runBlocking { repo.inbox(payer).first().single().status })
    }

    private fun waitFor(tag: String) {
        compose.waitUntil(30_000) {
            compose.onAllNodes(hasTestTag(tag) and isEnabled()).fetchSemanticsNodes().size == 1
        }
    }
}
