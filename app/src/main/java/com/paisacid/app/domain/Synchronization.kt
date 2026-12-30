package com.paisacid.app.domain

import com.paisacid.app.core.model.Entry
import java.time.LocalDate

/** A UUID addresses a transaction. A YYYY-MM key addresses a budget. Deletions have no body. */
data class Change(
    val key: String,
    val entry: Entry?,
    val limitPaise: Long?,
    val deleted: Boolean,
    val revision: Long,
    val mutation: String,
)

interface LedgerCloud {
    /** Compare and swap at change.revision. Return the authoritative row, including on conflict. */
    suspend fun push(owner: String, change: Change): Change

    /** One page in strictly increasing server revision order. An empty page denotes the end. */
    suspend fun pull(owner: String, after: Long): List<Change>
}

private val monthKey = Regex("(?:19[0-9]{2}|[2-9][0-9]{3})-(?:0[1-9]|1[0-2])")

internal fun Change.validRemote(): Boolean {
    if (revision <= 0 || !isUuid(mutation)) return false
    val transaction = isUuid(key)
    if (!transaction && !monthKey.matches(key)) return false
    if (deleted) return entry == null && limitPaise == null
    // Another device may be a calendar day ahead.
    return if (transaction) {
        entry != null && entry.id == key && limitPaise == null && validationError(entry, LocalDate.MAX) == null
    } else {
        entry == null && limitPaise != null && limitPaise in 1..MAX_PAISE
    }
}

/** The local edit stays visible while awaiting a user decision. Never order by a device clock. */
internal data class LocalChange(
    val value: Change,
    val pending: Boolean,
    val sentMutation: String? = null,
    val conflict: Change? = null,
) {
    fun reconcile(remote: Change, priorAttempt: String? = null): LocalChange {
        require(value.key == remote.key)
        if (remote.revision <= (conflict?.revision ?: value.revision)) return this
        val samePayload = value.entry == remote.entry &&
            value.limitPaise == remote.limitPaise && value.deleted == remote.deleted
        return when {
            !pending || samePayload -> LocalChange(remote, pending = false)
            // The user edited the record while a previous version was in flight. Its
            // acknowledgement advances the base revision without clearing the newer edit.
            remote.mutation == sentMutation || remote.mutation == priorAttempt ->
                LocalChange(value.copy(revision = remote.revision), pending = true)
            else -> copy(sentMutation = null, conflict = remote)
        }
    }

    fun resolve(keepMine: Boolean, newMutation: String): LocalChange {
        val other = requireNotNull(conflict)
        return if (keepMine) {
            LocalChange(value.copy(revision = other.revision, mutation = newMutation), pending = true)
        } else {
            LocalChange(other, pending = false)
        }
    }
}
