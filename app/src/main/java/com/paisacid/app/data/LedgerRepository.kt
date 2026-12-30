package com.paisacid.app.data

import androidx.room.withTransaction
import com.paisacid.app.core.database.CaseDatabase
import com.paisacid.app.core.database.CaseItem
import com.paisacid.app.core.database.StoredVersion
import com.paisacid.app.core.database.SyncCursor
import com.paisacid.app.core.model.Conflict
import com.paisacid.app.core.model.ConflictVersion
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Ledger
import com.paisacid.app.domain.Change
import com.paisacid.app.domain.LedgerCloud
import com.paisacid.app.domain.LocalChange
import com.paisacid.app.domain.MAX_PAISE
import com.paisacid.app.domain.isUuid
import com.paisacid.app.domain.validRemote
import com.paisacid.app.domain.validationError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.YearMonth
import java.util.UUID

class LedgerRepository(private val db: CaseDatabase) {
    private val dao = db.ledger()
    private val syncLock = Mutex()

    fun observe(owner: String): Flow<Ledger> {
        checkOwner(owner)
        return dao.observe(owner).map { rows ->
            val entries = mutableListOf<Entry>()
            val budgets = mutableMapOf<YearMonth, Long>()
            for (row in rows) {
                if (row.local.deleted) continue
                row.local.entry?.let(entries::add)
                row.local.limitPaise?.let { budgets[YearMonth.parse(row.itemKey)] = it }
            }
            Ledger(entries, budgets, rows.count { it.pending }, rows.mapNotNull { it.dispute() })
        }.distinctUntilChanged().flowOn(Dispatchers.Default)
    }

    suspend fun pending(owner: String): Int {
        checkOwner(owner)
        return dao.pending(owner)
    }

    suspend fun save(owner: String, entry: Entry, expected: Entry? = null) {
        validationError(entry)?.let { throw IllegalArgumentException(it) }
        edit(owner, entry.id, entry = entry, expected = expected)
    }

    suspend fun delete(owner: String, id: String, expected: Entry? = null) {
        require(isUuid(id))
        edit(owner, id, expected = expected)
    }

    suspend fun restore(owner: String, entry: Entry) {
        validationError(entry)?.let { throw IllegalArgumentException(it) }
        edit(owner, entry.id, entry = entry, restoring = true)
    }

    suspend fun setBudget(owner: String, month: YearMonth, limitPaise: Long?) {
        require(month.year in 1900..9999)
        require(limitPaise == null || limitPaise in 1..MAX_PAISE)
        edit(owner, month.toString(), limitPaise = limitPaise)
    }

    private suspend fun edit(
        owner: String,
        key: String,
        entry: Entry? = null,
        limitPaise: Long? = null,
        expected: Entry? = null,
        restoring: Boolean = false,
    ) {
        checkOwner(owner)
        db.withTransaction {
            val current = dao.item(owner, key)
            if (expected != null && current?.local?.entry != expected) throw ConcurrentModificationException()
            if (restoring && current?.local?.deleted != true) throw ConcurrentModificationException()
            val deleted = entry == null && limitPaise == null
            if (current == null && deleted) return@withTransaction
            if (current != null && current.local.entry == entry && current.local.limitPaise == limitPaise) {
                return@withTransaction
            }
            // The pending flag is the durable outbox. A subsequent offline edit coalesces
            // into this row but preserves the last server revision and any outstanding send.
            val next = StoredVersion(entry, limitPaise, deleted, current?.local?.revision ?: 0, mutationId())
            dao.put(
                CaseItem(
                    owner, key, current?.firstSeen ?: System.currentTimeMillis(), next,
                    pending = owner != LOCAL, sentMutation = current?.sentMutation, conflict = current?.conflict,
                ),
            )
        }
    }

    /** Only explicit user action may discard local edits or replace the remote version. */
    suspend fun resolve(owner: String, key: String, keepMine: Boolean) {
        require(isUuid(owner))
        db.withTransaction {
            val item = dao.item(owner, key.substringBefore(':'))
            if (item == null || item.dispute()?.key != key) throw ConcurrentModificationException()
            val decision = item.asLocal().resolve(keepMine, mutationId())
            dao.put(decision.toRow(owner, item.firstSeen))
        }
    }

    /** Called by the app-scoped worker. No network call holds a Room transaction. */
    suspend fun sync(owner: String, cloud: LedgerCloud): Unit = syncLock.withLock {
        require(isUuid(owner))
        // Recover acknowledgements lost after a successful remote write before sending new edits.
        download(owner, cloud)
        var uploaded = false
        while (true) {
            val item = db.withTransaction {
                val item = dao.next(owner) ?: return@withTransaction null
                dao.put(item.copy(sentMutation = item.local.mutation))
                item
            } ?: break
            val request = item.local.toChange(item.itemKey)
            val response = cloud.push(owner, request)
            if (response.key != request.key || response.revision <= request.revision || !response.validRemote()) {
                throw IOException("Invalid sync acknowledgement")
            }
            if (response.mutation == request.mutation && response != request.copy(revision = response.revision)) {
                throw IOException("Inconsistent sync acknowledgement")
            }
            db.withTransaction { merge(owner, response, item.sentMutation) }
            uploaded = true
        }
        // A push response cannot advance the cursor because unrelated rows may have changed first.
        if (uploaded) download(owner, cloud)
    }

    private suspend fun download(owner: String, cloud: LedgerCloud) {
        var after = dao.revision(owner) ?: 0L
        while (true) {
            val page = cloud.pull(owner, after)
            if (page.isEmpty()) return
            db.withTransaction {
                for (change in page) {
                    if (!change.validRemote() || change.revision <= after) throw IOException("Invalid sync page")
                    merge(owner, change)
                    after = change.revision
                }
                // A crash before commit replays the page safely.
                dao.checkpoint(SyncCursor(owner, after))
            }
        }
    }

    private suspend fun merge(owner: String, remote: Change, priorAttempt: String? = null) {
        val item = dao.item(owner, remote.key)
        val old = item?.asLocal()
        val merged = old?.reconcile(remote, priorAttempt) ?: LocalChange(remote, pending = false)
        if (old != merged) dao.put(merged.toRow(owner, item?.firstSeen ?: System.currentTimeMillis()))
    }

    private fun checkOwner(owner: String) = require(owner == LOCAL || isUuid(owner))
    private fun mutationId(): String = UUID.randomUUID().toString()

    companion object {
        const val LOCAL = "local"
    }
}

private fun CaseItem.asLocal() =
    LocalChange(local.toChange(itemKey), pending, sentMutation, conflict?.toChange(itemKey))

private fun LocalChange.toRow(owner: String, firstSeen: Long) =
    CaseItem(owner, value.key, firstSeen, value.stored(), pending, sentMutation, conflict?.stored())

private fun Change.stored() = StoredVersion(entry, limitPaise, deleted, revision, mutation)

private fun StoredVersion.toChange(key: String) = Change(key, entry, limitPaise, deleted, revision, mutation)

private fun CaseItem.dispute(): Conflict? = conflict?.let { remote ->
    Conflict(
        key = "$itemKey:${local.mutation}:${remote.mutation}:${remote.revision}",
        budgetMonth = if (itemKey.length == 7) YearMonth.parse(itemKey) else null,
        local = ConflictVersion(local.entry, local.limitPaise),
        remote = ConflictVersion(remote.entry, remote.limitPaise),
    )
}
