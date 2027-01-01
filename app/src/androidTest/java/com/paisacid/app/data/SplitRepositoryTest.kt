package com.paisacid.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paisacid.app.core.database.CaseDatabase
import com.paisacid.app.domain.PartStatus
import com.paisacid.app.domain.PaymentRequest
import com.paisacid.app.domain.Recipient
import com.paisacid.app.domain.SplitPart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SplitRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val owner = UUID.randomUUID().toString()
    private val guest = LedgerRepository.LOCAL
    private val name = "split-${UUID.randomUUID()}.db"
    private lateinit var db: CaseDatabase
    private lateinit var repo: SplitRepository

    @Before fun open() {
        db = Room.databaseBuilder(context, CaseDatabase::class.java, name).build()
        repo = SplitRepository(db)
    }

    @After fun close() {
        db.close()
        context.deleteDatabase(name)
    }

    private suspend fun plan() = checkNotNull(repo.observe(owner).first())

    private val first = Recipient("", "Asha", "9876543210", "test@bank")
    private val second = Recipient("", "Bala", "9876543211", "two@bank")

    @Test fun collectionUsesTheOrganizersAddressAndLocksEachAssignedPayer() = runBlocking {
        val receiving = "owner@bank"
        assertTrue(runCatching { repo.create(owner, 100, 3, "invalid") }.isFailure)
        repo.create(owner, 100, 3, receiving)
        val original = plan()
        assertEquals(receiving, original.collectTo)
        repo.saveRecipient(owner, first.copy(upiId = "", email = " PAYER@example.com "))
        repo.saveRecipient(owner, second.copy(email = "payer@example.com"))
        val (a, b) = repo.recipients(owner).first()
        assertEquals("payer@example.com", a.email)
        val id = original.id
        assertTrue(runCatching { repo.assign(owner, id, listOf(1, 2), listOf(a.id, b.id)) }.isFailure)
        assertEquals(original, plan())
        repo.assign(owner, id, listOf(2), listOf(a.id))
        assertTrue(runCatching { repo.assign(owner, id, listOf(3), listOf(b.id)) }.isFailure)
        repo.saveRecipient(owner, b.copy(email = "bala@example.com"))
        repo.assign(owner, id, listOf(3), listOf(b.id))
        assertTrue(runCatching { repo.prepare(owner, id, 3, b.upiId) }.isFailure)
        assertTrue(runCatching { repo.prepare(owner, id, 1, receiving) }.isFailure)
        assertTrue(runCatching { repo.markReceived(owner, id, 1) }.isFailure)
        assertTrue(runCatching { repo.assign(owner, id, listOf(2), listOf("")) }.isFailure)
        repo.saveRecipient(owner, a.copy(email = "new@example.com"))
        assertTrue(runCatching { repo.assign(owner, id, listOf(2), listOf(a.id)) }.isFailure)
        repo.markReceived(owner, id, 2)
        assertTrue(runCatching { repo.markReceived(owner, id, 2) }.isFailure)
        db.close()
        open()
        val restored = plan()
        assertEquals(receiving, restored.collectTo)
        assertTrue(restored.parts.all { it.receiver == receiving })
        assertEquals(a, restored.parts[1].recipient)
        assertEquals(PartStatus.PAID, restored.parts[1].status)
    }

    @Test fun eachModeRequiresTheRightRecipientDetails() = runBlocking {
        repo.saveRecipient(owner, first.copy(upiId = ""))
        val id = repo.recipients(owner).first().single().id
        for (destination in listOf("", "owner@bank")) {
            repo.create(owner, 100, 2, destination)
            val plan = plan()
            assertTrue(runCatching { repo.assign(owner, plan.id, listOf(1), listOf(id)) }.isFailure)
            repo.clear(owner, plan.id)
        }
    }

    @Test fun requestReplayCannotChangeAmountDestinationOrLocalState() = runBlocking {
        val request = PaymentRequest(UUID.randomUUID().toString(), 1, 500, "owner@bank")
        repo.accept(owner, request.copy(status = PartStatus.PAID))
        assertEquals(request, repo.inbox(owner).first().single())
        assertTrue(repo.inbox(guest).first().isEmpty())
        assertTrue(runCatching { repo.resolveRequest(owner, request.id, true) }.isFailure)
        assertTrue(runCatching { repo.prepareRequest(guest, request.id) }.isFailure)
        assertEquals(SplitPart(1, 500, "owner@bank", PartStatus.REVIEW), repo.prepareRequest(owner, request.id))
        repo.accept(owner, request.copy(index = 2, paise = 1000, receiver = "other@bank"))
        db.close()
        open()
        assertEquals(request.copy(status = PartStatus.REVIEW), repo.inbox(owner).first().single())
        repo.resolveRequest(owner, request.id, false)
        repo.prepareRequest(owner, request.id)
        repo.resolveRequest(owner, request.id, true)
        repo.accept(owner, request)
        assertTrue(runCatching { repo.prepareRequest(owner, request.id) }.isFailure)
        assertEquals(request.copy(status = PartStatus.PAID), repo.inbox(owner).first().single())
        repo.accept(guest, request)
        assertEquals(request, repo.inbox(guest).first().single())
    }

    @Test fun inboxRejectsMalformedDeliveriesAndSerializesPaymentAttempts() = runBlocking {
        val request = PaymentRequest(UUID.randomUUID().toString(), 1, 200, "owner@bank")
        for (invalid in listOf(
            request.copy(id = "bad"), request.copy(index = 0), request.copy(index = 101),
            request.copy(paise = 0), request.copy(paise = Long.MAX_VALUE), request.copy(receiver = "owner@bank&am=5"),
        )) assertTrue(runCatching { repo.accept(owner, invalid) }.isFailure)
        assertTrue(repo.inbox(owner).first().isEmpty())
        val requests = listOf(request, request.copy(id = UUID.randomUUID().toString(), index = 2))
        requests.forEach { repo.accept(owner, it) }
        val results = requests.map { async { runCatching { repo.prepareRequest(owner, it.id) } } }.awaitAll()
        assertEquals(1, results.count { it.isSuccess })
        assertEquals(1, repo.inbox(owner).first().count { it.status == PartStatus.REVIEW })
    }

    @Test fun directoryIsOwnerScopedAndRejectsDuplicateMobileOnInsertOrEdit() = runBlocking {
        repo.saveRecipient(owner, first)
        repo.saveRecipient(guest, first)
        repo.saveRecipient(owner, second)
        val saved = repo.recipients(owner).first()
        val other = repo.recipients(guest).first().single()
        assertEquals("+919876543210", saved.first().mobile)
        assertNotEquals(saved.first().id, other.id)
        val duplicate = second.copy(mobile = "(+91) 98765 43210")
        for (row in listOf(duplicate, duplicate.copy(id = saved.last().id))) {
            val failure = runCatching { repo.saveRecipient(owner, row) }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
        }
        assertTrue(runCatching { repo.deleteRecipient(guest, saved.first().id) }.isFailure)
        assertTrue(runCatching { repo.saveRecipient(guest, saved.last()) }.isFailure)
        assertEquals(saved, repo.recipients(owner).first())
        assertEquals(listOf(other), repo.recipients(guest).first())
    }

    @Test fun assignmentsAreIndependentSnapshotsAndLockThePaymentAddress() = runBlocking {
        repo.create(owner, 100, 3)
        repo.saveRecipient(owner, first)
        repo.saveRecipient(owner, second)
        val (a, b) = repo.recipients(owner).first()
        val id = plan().id
        repo.assign(owner, id, listOf(3, 1), listOf(a.id, b.id))
        repo.saveRecipient(owner, a.copy(upiId = "edited@bank"))
        repo.deleteRecipient(owner, b.id)
        db.close()
        open()
        assertEquals(listOf(b, null, a), plan().parts.map { it.recipient })
        assertTrue(runCatching { repo.prepare(owner, id, 3, "edited@bank") }.isFailure)
        val assigned = repo.prepare(owner, id, 3, a.upiId)
        assertEquals(a, assigned.recipient)
        assertTrue(runCatching { repo.assign(owner, id, listOf(1), listOf("")) }.isFailure)
        repo.resolve(owner, id, 3, paid = true)
        assertTrue(runCatching { repo.assign(owner, id, listOf(3), listOf("")) }.isFailure)
        repo.assign(owner, id, listOf(1), listOf(""))
        assertEquals(SplitPart(1, 34), plan().parts.first())
        assertEquals("manual@bank", repo.prepare(owner, id, 1, "manual@bank").receiver)
    }

    @Test fun invalidBatchAssignmentsLeaveEveryShareUntouched() = runBlocking {
        repo.create(owner, 100, 2)
        repo.saveRecipient(owner, first)
        repo.saveRecipient(guest, second)
        val id = repo.recipients(owner).first().single().id
        val foreignId = repo.recipients(guest).first().single().id
        val original = plan()
        for (ids in listOf(listOf(id, foreignId), listOf(id, id), listOf(id, ""), listOf(id))) {
            assertTrue(runCatching { repo.assign(owner, original.id, listOf(1, 2), ids) }.isFailure)
        }
        assertEquals(original, plan())
    }

    @Test fun handoffSurvivesReopenAndNeedsExplicitResolution() = runBlocking {
        repo.create(owner, 10_000, 3)
        val id = plan().id
        val prepared = repo.prepare(owner, id, 1, "test@bank")
        assertEquals(SplitPart(1, 3_334, "test@bank", PartStatus.REVIEW), prepared)
        db.close()
        open()
        val restored = plan()
        assertEquals(10_000L, restored.totalPaise)
        assertEquals(listOf(prepared, SplitPart(2, 3_333), SplitPart(3, 3_333)), restored.parts)
        assertTrue(runCatching { repo.clear(owner, id) }.isFailure)
        assertTrue(runCatching { repo.prepare(owner, id, 2, "second@bank") }.isFailure)
        assertTrue(runCatching { repo.resolve(owner, id, 2, paid = true) }.isFailure)
        repo.resolve(owner, id, 1, paid = false)
        assertEquals(prepared.copy(status = PartStatus.OPEN), plan().parts.first())
        repo.prepare(owner, id, 1, "new@bank")
        repo.resolve(owner, id, 1, paid = true)
        assertTrue(runCatching { repo.resolve(owner, id, 1, paid = false) }.isFailure)
        assertTrue(runCatching { repo.prepare(owner, id, 1, "new@bank") }.isFailure)
        assertEquals(SplitPart(1, 3_334, "new@bank", PartStatus.PAID), plan().parts.first())
    }

    @Test fun concurrentAttemptsCanOnlyPrepareOnePart() = runBlocking {
        repo.create(owner, 1_000, 4)
        val id = plan().id
        val attempts = listOf(1, 1, 3, 4).map { index ->
            async { runCatching { repo.prepare(owner, id, index, "test@bank") } }
        }.awaitAll()
        val prepared = attempts.single { it.isSuccess }.getOrThrow()
        assertEquals(prepared, plan().parts.single { it.status == PartStatus.REVIEW })
    }

    @Test fun plansAreIsolatedAndNeverPartOfTheLedgerOutbox() = runBlocking {
        repo.create(owner, 500, 2)
        val id = plan().id
        assertNull(repo.observe(guest).first())
        repo.create(guest, 6_000, 3)
        assertTrue(runCatching { repo.prepare(guest, id, 1, "test@bank") }.isFailure)
        assertTrue(runCatching { repo.clear(guest, id) }.isFailure)
        repo.prepare(owner, id, 2, "test@bank")
        repo.resolve(owner, id, 2, paid = true)
        val ledger = LedgerRepository(db).observe(owner).first()
        assertEquals(0, ledger.pending)
        assertTrue(ledger.entries.isEmpty())
        repo.clear(owner, id)
        assertNull(repo.observe(owner).first())
        assertEquals(6_000L, repo.observe(guest).first()?.totalPaise)
    }

    @Test fun invalidOrOldRequestsCannotModifyTheCurrentPlan() = runBlocking {
        repo.create(owner, 500, 2)
        val old = plan()
        assertTrue(runCatching { repo.create(owner, 900, 4) }.isFailure)
        assertEquals(old, plan())
        repo.clear(owner, old.id)
        repo.create(owner, 500, 2)
        val current = plan()
        assertNotEquals(old.id, current.id)
        assertTrue(runCatching { repo.prepare(owner, old.id, 1, "test@bank") }.isFailure)
        assertTrue(runCatching { repo.clear(owner, old.id) }.isFailure)
        assertTrue(runCatching { repo.prepare(owner, current.id, 0, "test@bank") }.isFailure)
        assertTrue(runCatching { repo.prepare(owner, current.id, 1, "test@bank&am=2") }.isFailure)
        assertEquals(current, plan())
    }
}
