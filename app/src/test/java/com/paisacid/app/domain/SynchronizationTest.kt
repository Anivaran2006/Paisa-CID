package com.paisacid.app.domain

import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

class SynchronizationTest {
    private fun id() = UUID.randomUUID().toString()
    private val mine = Change("2024-04", null, 15_000, false, 12, id())
    private val local = LocalChange(mine, pending = true, sentMutation = mine.mutation)

    @Test fun successfulUploadAndRepeatedPageOnlyApplyOnce() {
        val ack = mine.copy(revision = 16)
        val synced = local.reconcile(ack)
        assertFalse(synced.pending)
        assertEquals(ack, synced.value)
        assertEquals(synced, synced.reconcile(ack))
        assertEquals(synced, synced.reconcile(mine.copy(revision = 13, limitPaise = 99)))
    }

    @Test fun newerEditSurvivesAcknowledgementEvenAfterARetry() {
        val second = mine.copy(limitPaise = 7_500, mutation = id())
        val ack = mine.copy(revision = 20)
        val edited = local.copy(value = second)
        val rebased = edited.reconcile(ack)
        assertTrue(rebased.pending)
        assertNull(rebased.conflict)
        assertEquals(second.copy(revision = 20), rebased.value)
        assertEquals(rebased, edited.copy(sentMutation = second.mutation).reconcile(ack, mine.mutation))
    }

    @Test fun independentChangesWithTheSameResultNeedNoConflict() {
        val same = mine.copy(revision = 17, mutation = id())
        assertEquals(LocalChange(same, pending = false), local.reconcile(same))
    }

    @Test fun conflictKeepsBothVersionsUntilAnExplicitDecision() {
        val remote = mine.copy(revision = 17, mutation = id(), limitPaise = 9_999)
        val paused = local.reconcile(remote)
        assertEquals(mine, paused.value)
        assertTrue(paused.pending)
        assertEquals(remote, paused.conflict)
        assertEquals(paused, paused.reconcile(remote.copy(revision = 15)))
        val newer = remote.copy(limitPaise = 8_888, revision = 25, mutation = id())
        val updated = paused.reconcile(newer)
        assertEquals(LocalChange(newer, false), updated.resolve(keepMine = false, newMutation = id()))
        val retryId = id()
        val retry = updated.resolve(keepMine = true, newMutation = retryId)
        assertEquals(LocalChange(mine.copy(revision = 25, mutation = retryId), true), retry)
    }

    @Test fun tombstonesPreventStaleResurrection() {
        val tombstone = mine.copy(revision = 30, mutation = id(), limitPaise = null, deleted = true)
        val removed = LocalChange(mine, pending = false).reconcile(tombstone)
        assertTrue(removed.value.deleted)
        assertEquals(removed, removed.reconcile(mine))
        assertEquals(tombstone, local.reconcile(tombstone).conflict)
        assertTrue(tombstone.validRemote())
        assertFalse(tombstone.copy(limitPaise = 80).validRemote())
    }

    @Test fun malformedCloudRowsFailValidation() {
        val entry = Entry(id(), Kind.INCOME, 100, LocalDate.of(2024, 1, 1), source = "Salary")
        val row = Change(entry.id, entry, null, false, 1, id())
        assertTrue(row.validRemote())
        assertFalse(row.copy(key = id()).validRemote())
        assertFalse(row.copy(entry = entry.copy(amountPaise = -1)).validRemote())
        assertFalse(row.copy(limitPaise = 10).validRemote())
        assertFalse(row.copy(mutation = "bad").validRemote())
        assertFalse(row.copy(revision = 0).validRemote())
        assertFalse(mine.copy(key = "2024-13").validRemote())
    }
}
