package com.paisacid.app.data

import androidx.room.withTransaction
import com.paisacid.app.core.database.CaseDatabase
import com.paisacid.app.core.database.StoredIdentity
import com.paisacid.app.core.database.StoredPart
import com.paisacid.app.core.database.StoredRecipient
import com.paisacid.app.core.database.StoredRequest
import com.paisacid.app.domain.MAX_PAISE
import com.paisacid.app.domain.MAX_PARTS
import com.paisacid.app.domain.PartStatus
import com.paisacid.app.domain.PaymentRequest
import com.paisacid.app.domain.Recipient
import com.paisacid.app.domain.SplitPart
import com.paisacid.app.domain.SplitPlan
import com.paisacid.app.domain.isUuid
import com.paisacid.app.domain.normalizeIndianMobile
import com.paisacid.app.domain.recipientError
import com.paisacid.app.domain.splitPaise
import com.paisacid.app.domain.validRecipientEmail
import com.paisacid.app.domain.validUpiId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale
import java.util.UUID

class SplitRepository(private val db: CaseDatabase) {
    private val dao = db.splits()

    fun recipients(owner: String): Flow<List<Recipient>> {
        checkOwner(owner)
        return dao.recipients(owner).map { rows -> rows.map { it.details.recipient() } }.distinctUntilChanged()
    }

    suspend fun saveRecipient(owner: String, recipient: Recipient) {
        checkOwner(owner)
        recipientError(recipient.name, recipient.mobile, recipient.upiId, recipient.email)?.let {
            throw IllegalArgumentException(it)
        }
        val creating = recipient.id.isEmpty()
        val details = StoredIdentity(
            if (creating) UUID.randomUUID().toString() else recipient.id,
            recipient.name.trim(),
            checkNotNull(normalizeIndianMobile(recipient.mobile)),
            recipient.upiId.trim(),
            recipient.email.trim().lowercase(Locale.ROOT).ifEmpty { null },
        )
        db.withTransaction {
            val duplicate = dao.recipientId(owner, details.mobile)
            require(duplicate == null || duplicate == details.id) {
                "This mobile number is already saved. Edit the existing recipient."
            }
            val row = StoredRecipient(owner, details)
            if (creating) dao.addRecipient(row)
            else require(dao.updateRecipient(row) == 1) { "This recipient is no longer available." }
        }
    }

    suspend fun deleteRecipient(owner: String, id: String) {
        checkOwner(owner)
        require(dao.deleteRecipient(owner, id) == 1) { "This recipient is no longer available." }
    }

    /** Copy the selected identities so future directory edits cannot redirect an assigned payment. */
    suspend fun assign(owner: String, planId: String, indices: List<Int>, recipientIds: List<String>) {
        require(indices.isNotEmpty() && indices.size == recipientIds.size && indices.distinct().size == indices.size) {
            "Select a different part for each recipient."
        }
        val removing = recipientIds.singleOrNull() == ""
        require(removing || (recipientIds.all(::isUuid) && recipientIds.distinct().size == recipientIds.size)) {
            "Select a different recipient for each part."
        }
        db.withTransaction {
            val parts = current(owner, planId)
            check(parts.none { it.status == PartStatus.REVIEW })
            val selected = indices.map { index ->
                parts.single { it.partNumber == index }.also { check(it.status == PartStatus.OPEN) }
            }
            val byId = if (removing) emptyMap() else dao.recipientsById(owner, recipientIds)
                .associate { it.details.id to it.details }
            require(removing || byId.size == selected.size) { "A recipient is no longer available. Select again." }
            val assigned = parts.mapNotNull { it.recipient?.email }.toMutableSet()
            selected.forEachIndexed { i, part ->
                val recipient = byId[recipientIds[i]]
                val destination = if (part.collectTo.isNotEmpty()) {
                    require(part.recipient == null) { "A requested part cannot be reassigned." }
                    val email = recipient?.email.orEmpty()
                    require(validRecipientEmail(email)) { "Save the payer’s account email before assigning a request." }
                    require(assigned.add(email)) { "Choose a different account email for each payer." }
                    part.collectTo
                } else {
                    require(recipient == null || validUpiId(recipient.upiId)) {
                        "Add a UPI ID for each selected person before paying them."
                    }
                    recipient?.upiId.orEmpty()
                }
                dao.update(part.copy(recipient = recipient, receiver = destination))
            }
        }
    }

    fun observe(owner: String): Flow<SplitPlan?> {
        checkOwner(owner)
        return dao.observe(owner).map { rows ->
            if (rows.isEmpty()) null
            else SplitPlan(rows.first().planId, rows.sumOf { it.paise }, rows.map { it.part() }, rows.first().collectTo)
        }.distinctUntilChanged()
    }

    suspend fun create(owner: String, totalPaise: Long, count: Int, collectTo: String = "") {
        checkOwner(owner)
        require(collectTo.isEmpty() || validUpiId(collectTo)) { "Enter a valid receiving UPI ID." }
        val amounts = splitPaise(totalPaise, count)
        val planId = UUID.randomUUID().toString()
        db.withTransaction {
            check(dao.parts(owner).isEmpty())
            dao.insert(amounts.mapIndexed { i, amount ->
                StoredPart(owner, planId, i + 1, amount, receiver = collectTo, collectTo = collectTo)
            })
        }
    }

    /** Persist the receiver and lock the plan before handing control to another app. */
    suspend fun prepare(owner: String, planId: String, index: Int, receiver: String): SplitPart {
        require(validUpiId(receiver))
        return db.withTransaction {
            val parts = current(owner, planId)
            check(parts.none { it.status == PartStatus.REVIEW })
            val part = parts.single { it.partNumber == index }
            require(part.collectTo.isEmpty()) { "Only the assigned payer can pay this request." }
            check(part.status == PartStatus.OPEN)
            require(part.recipient == null || part.recipient.upiId == receiver) {
                "The UPI ID must match the assigned recipient."
            }
            val pending = part.copy(receiver = receiver, status = PartStatus.REVIEW)
            dao.update(pending)
            pending.part()
        }
    }

    suspend fun resolve(owner: String, planId: String, index: Int, paid: Boolean) {
        db.withTransaction {
            val part = current(owner, planId).single { it.partNumber == index }
            check(part.collectTo.isEmpty() && part.status == PartStatus.REVIEW)
            dao.update(part.copy(status = if (paid) PartStatus.PAID else PartStatus.OPEN))
        }
    }

    /** The organizer checks their own bank history before recording receipt. */
    suspend fun markReceived(owner: String, planId: String, index: Int) {
        db.withTransaction {
            val part = current(owner, planId).single { it.partNumber == index }
            check(part.collectTo.isNotEmpty() && part.recipient != null && part.status == PartStatus.OPEN)
            dao.update(part.copy(status = PartStatus.PAID))
        }
    }

    fun inbox(owner: String): Flow<List<PaymentRequest>> {
        checkOwner(owner)
        return dao.inbox(owner).map { rows -> rows.map { it.request } }.distinctUntilChanged()
    }

    /** First delivery wins. A retry cannot redirect a request or reset the payer's local status. */
    suspend fun accept(owner: String, request: PaymentRequest) {
        checkOwner(owner)
        require(isUuid(request.id) && request.index in 1..MAX_PARTS)
        require(request.paise in 1..MAX_PAISE && validUpiId(request.receiver))
        dao.accept(StoredRequest(owner, request.copy(status = PartStatus.OPEN), System.currentTimeMillis()))
    }

    suspend fun prepareRequest(owner: String, id: String): SplitPart {
        checkOwner(owner)
        return db.withTransaction {
            check(!dao.pendingReview(owner)) { "Check your previous payment first." }
            val row = checkNotNull(dao.request(owner, id))
            check(row.request.status == PartStatus.OPEN)
            val request = row.request.copy(status = PartStatus.REVIEW)
            dao.updateRequest(row.copy(request = request))
            SplitPart(request.index, request.paise, request.receiver, request.status)
        }
    }

    suspend fun resolveRequest(owner: String, id: String, paid: Boolean) {
        checkOwner(owner)
        db.withTransaction {
            val row = checkNotNull(dao.request(owner, id))
            check(row.request.status == PartStatus.REVIEW)
            val status = if (paid) PartStatus.PAID else PartStatus.OPEN
            dao.updateRequest(row.copy(request = row.request.copy(status = status)))
        }
    }

    suspend fun clear(owner: String, planId: String) {
        db.withTransaction {
            check(current(owner, planId).none { it.status == PartStatus.REVIEW })
            dao.clear(owner, planId)
        }
    }

    private suspend fun current(owner: String, planId: String): List<StoredPart> {
        checkOwner(owner)
        val parts = dao.parts(owner)
        check(parts.isNotEmpty() && parts.all { it.planId == planId })
        return parts
    }

    private fun checkOwner(owner: String) = require(owner == LedgerRepository.LOCAL || isUuid(owner))
    private fun StoredPart.part() = SplitPart(partNumber, paise, receiver, status, recipient?.recipient())
}
