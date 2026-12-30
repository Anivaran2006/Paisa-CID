package com.paisacid.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paisacid.app.core.database.CaseDatabase
import com.paisacid.app.core.model.Category
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import com.paisacid.app.core.model.Payment
import com.paisacid.app.domain.Change
import com.paisacid.app.domain.LedgerCloud
import com.paisacid.app.domain.summarize
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LedgerRepositoryTest {
    private val owner = UUID.randomUUID().toString()
    private val other = UUID.randomUUID().toString()
    private val date = LocalDate.of(2024, 2, 29)
    private val month = YearMonth.from(date)
    private val entry = Entry(
        UUID.randomUUID().toString(), Kind.EXPENSE, 2_000, date,
        Category.TRAVEL, Payment.CASH, note = "Metro",
    )
    private val cloud = MemoryCloud()
    private lateinit var db: CaseDatabase
    private lateinit var repository: LedgerRepository

    @Before fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, CaseDatabase::class.java).build()
        repository = LedgerRepository(db)
    }

    @After fun close() = db.close()

    @Test fun updatesAndDeletesAreScopedEvenWithIdenticalEntryIds() = runBlocking {
        repository.save(owner, entry)
        repository.save(other, entry.copy(amountPaise = 3_000))
        repository.save(LedgerRepository.LOCAL, entry.copy(amountPaise = 55))
        repository.setBudget(owner, month, 5_000)
        repository.save(owner, entry.copy(amountPaise = 4_000))
        val edited = repository.observe(owner).first()
        assertEquals(2, edited.pending)
        assertEquals(1_000L, summarize(edited, month, date).remaining)
        repository.delete(owner, entry.id)
        assertTrue(repository.observe(owner).first().entries.isEmpty())
        assertEquals(3_000L, repository.observe(other).first().entries.single().amountPaise)
        val guest = repository.observe(LedgerRepository.LOCAL).first()
        assertEquals(55L, guest.entries.single().amountPaise)
        assertTrue(guest.budgets.isEmpty())
        assertEquals(0, guest.pending)
        repository.sync(owner, cloud)
        assertTrue(cloud.rows.keys.all { it.first == owner })
        assertTrue(cloud.rows.getValue(owner to entry.id).deleted)
        assertEquals(1, repository.pending(other))
        val denied = runCatching { repository.sync(LedgerRepository.LOCAL, cloud) }
        assertTrue(denied.exceptionOrNull() is IllegalArgumentException)
        repository.restore(owner, entry)
        repository.sync(owner, cloud)
        assertEquals(entry, cloud.rows.getValue(owner to entry.id).entry)
        assertEquals(2, cloud.rows.size)
    }

    @Test fun recoversLostAcknowledgementAndKeepsEditMadeDuringUpload() = runBlocking {
        repository.save(owner, entry)
        cloud.afterWrite = {
            repository.save(owner, entry.copy(note = "Corrected"))
            throw IOException("Connection lost after commit")
        }
        try {
            repository.sync(owner, cloud)
            fail("First upload should fail after server commit")
        } catch (_: IOException) {
            assertEquals(1, repository.pending(owner))
        }
        val resumed = LedgerRepository(db)
        resumed.sync(owner, cloud)
        resumed.sync(owner, cloud)
        assertEquals(1, cloud.rows.size)
        assertEquals("Corrected", cloud.rows.getValue(owner to entry.id).entry?.note)
        assertEquals(2L, cloud.revision)
        assertEquals(0, resumed.pending(owner))
    }

    @Test fun concurrentServerChangesRequireAnExplicitChoiceIncludingDeletes() = runBlocking {
        repository.save(owner, entry)
        repository.sync(owner, cloud)
        repository.save(owner, entry.copy(amountPaise = 900))
        val original = cloud.rows.getValue(owner to entry.id)
        cloud.push(owner, original.copy(entry = entry.copy(amountPaise = 88), mutation = UUID.randomUUID().toString()))
        repository.sync(owner, cloud)
        val paused = repository.observe(owner).first()
        assertEquals(1, paused.conflicts)
        assertEquals(900L, paused.entries.single().amountPaise)
        val choice = paused.unresolved.single()
        assertEquals(88L, choice.remote.entry?.amountPaise)
        repository.resolve(owner, choice.key, keepMine = true)
        repository.sync(owner, cloud)
        val edited = cloud.rows.getValue(owner to entry.id)
        assertEquals(900L, edited.entry?.amountPaise)
        repository.save(owner, entry)
        cloud.push(owner, edited.copy(deleted = true, entry = null, mutation = UUID.randomUUID().toString()))
        repository.sync(owner, cloud)
        val deleted = repository.observe(owner).first()
        assertEquals(1, deleted.conflicts)
        val stale = runCatching { repository.resolve(owner, choice.key, keepMine = true) }
        assertTrue(stale.exceptionOrNull() is ConcurrentModificationException)
        repository.resolve(owner, deleted.unresolved.single().key, keepMine = false)
        val accepted = repository.observe(owner).first()
        assertTrue(accepted.entries.isEmpty())
        assertEquals(0, accepted.pending)
        assertEquals(0, accepted.conflicts)
    }

    @Test fun staleEditorCannotOverwriteANewerRecord() = runBlocking {
        repository.save(owner, entry)
        val updated = entry.copy(note = "Changed elsewhere")
        repository.save(owner, updated, expected = entry)
        val save = runCatching { repository.save(owner, entry.copy(amountPaise = 120), expected = entry) }
        val delete = runCatching { repository.delete(owner, entry.id, expected = entry) }
        val undo = runCatching { repository.restore(owner, entry) }
        assertTrue(save.exceptionOrNull() is ConcurrentModificationException)
        assertTrue(delete.exceptionOrNull() is ConcurrentModificationException)
        assertTrue(undo.exceptionOrNull() is ConcurrentModificationException)
        assertEquals(updated, repository.observe(owner).first().entries.single())
    }

    @Test fun downloadsEveryPageAndRollsBackMalformedPages() = runBlocking {
        val first = Change("2024-02", null, 1_000, false, 0, UUID.randomUUID().toString())
        cloud.push(owner, first)
        cloud.push(owner, first.copy(key = "2024-03", mutation = UUID.randomUUID().toString()))
        cloud.push(owner, first.copy(key = "2024-04", mutation = UUID.randomUUID().toString()))
        val broken = object : LedgerCloud by cloud {
            override suspend fun pull(owner: String, after: Long): List<Change> =
                listOf(first.copy(revision = 1), first.copy(revision = 2, key = "invalid"))
        }
        val failure = runCatching { repository.sync(owner, broken) }
        assertTrue(failure.exceptionOrNull() is IOException)
        assertTrue(repository.observe(owner).first().budgets.isEmpty())
        repository.sync(owner, cloud)
        assertEquals(3, repository.observe(owner).first().budgets.size)
        repository.setBudget(owner, month, null)
        repository.sync(owner, cloud)
        assertFalse(month in repository.observe(owner).first().budgets)
        assertTrue(cloud.rows.getValue(owner to month.toString()).deleted)
    }
}

/** A one-row page exercises cursor handling on every pull, including the final empty page. */
private class MemoryCloud : LedgerCloud {
    var revision = 0L
    var afterWrite: (suspend () -> Unit)? = null
    val rows = mutableMapOf<Pair<String, String>, Change>()

    override suspend fun push(owner: String, change: Change): Change {
        val key = owner to change.key
        val current = rows[key]
        if (current != null && (current.mutation == change.mutation || current.revision != change.revision)) {
            return current
        }
        val result = change.copy(revision = ++revision)
        rows[key] = result
        val callback = afterWrite
        afterWrite = null
        callback?.invoke()
        return result
    }

    override suspend fun pull(owner: String, after: Long): List<Change> = rows
        .filterKeys { it.first == owner }
        .values.filter { it.revision > after }.sortedBy { it.revision }.take(1)
}
