package com.paisacid.app.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.paisacid.app.data.LedgerRepository
import com.paisacid.app.data.SplitRepository
import com.paisacid.app.domain.PartStatus
import com.paisacid.app.domain.PaymentRequest
import com.paisacid.app.domain.Recipient
import com.paisacid.app.domain.SplitPart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.YearMonth
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SplitMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "migration-${UUID.randomUUID()}.db"
    private val owner = UUID.randomUUID().toString()

    @Test fun openingVersionOnePreservesTheLedgerAndAddsLocalSplits() = runBlocking {
        seedVersion(1)
        val upgraded = Room.databaseBuilder(context, CaseDatabase::class.java, name).build()
        try {
            val ledger = LedgerRepository(upgraded).observe(owner).first()
            assertEquals(12_345L, ledger.budgets[YearMonth.of(2025, 2)])
            assertEquals(1, ledger.pending)
            assertEquals(7L, upgraded.ledger().revision(owner))
            val splits = SplitRepository(upgraded)
            assertNull(splits.observe(owner).first())
            splits.create(owner, 300, 2)
            assertEquals(300L, splits.observe(owner).first()?.totalPaise)
        } finally {
            upgraded.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun openingVersionTwoPreservesUnresolvedHandoffs() = runBlocking {
        seedVersion(2)
        val upgraded = Room.databaseBuilder(context, CaseDatabase::class.java, name).build()
        try {
            val splits = SplitRepository(upgraded)
            val expected = listOf(SplitPart(1, 150, "test@bank", PartStatus.REVIEW), SplitPart(2, 150))
            assertEquals(expected, splits.observe(owner).first()?.parts)
            splits.saveRecipient(owner, Recipient("", "Example", "9876543210", "test@bank"))
            assertEquals(1, splits.recipients(owner).first().size)
            assertEquals(expected, splits.observe(owner).first()?.parts)
        } finally {
            upgraded.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun openingVersionThreePreservesPeopleAndUnassignedParts() = runBlocking {
        seedVersion(3)
        val upgraded = Room.databaseBuilder(context, CaseDatabase::class.java, name).build()
        try {
            val splits = SplitRepository(upgraded)
            val person = Recipient("example", "Meera", "+919876543210", "test@bank")
            val plan = requireNotNull(splits.observe(owner).first())
            assertEquals("", plan.collectTo)
            assertEquals(person, splits.recipients(owner).first().single())
            assertEquals(person, plan.parts[0].recipient)
            assertNull(plan.parts[1].recipient)
            val request = PaymentRequest(UUID.randomUUID().toString(), 1, 123, "owner@bank")
            splits.accept(owner, request)
            assertEquals(listOf(request), splits.inbox(owner).first())
        } finally {
            upgraded.close()
            context.deleteDatabase(name)
        }
    }

    private fun seedVersion(version: Int) {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val schema = assets.open("${CaseDatabase::class.java.name}/$version.json").bufferedReader()
            .use { JSONObject(it.readText()).getJSONObject("database") }
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                fun create(item: JSONObject) {
                    db.execSQL(item.getString("createSql").replace("\${TABLE_NAME}", table))
                }
                create(entity)
                val indices = entity.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) create(indices.getJSONObject(j))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL(
                """INSERT INTO case_items (owner, itemKey, firstSeen, pending, limitPaise, deleted, revision, mutation)
                   VALUES (?, '2025-02', 1, 1, 12345, 0, 6, ?)""",
                arrayOf(owner, UUID.randomUUID().toString()),
            )
            db.execSQL("INSERT INTO sync_cursors(owner, revision) VALUES (?, 7)", arrayOf(owner))
            if (version >= 2) {
                db.execSQL(
                    """INSERT INTO split_parts (owner, planId, partNumber, paise, receiver, status)
                       VALUES (?, 'sample', 1, 150, 'test@bank', 'REVIEW'), (?, 'sample', 2, 150, '', 'OPEN')""",
                    arrayOf(owner, owner),
                )
            }
            if (version == 3) {
                db.execSQL(
                    """INSERT INTO split_recipients (owner, id, name, mobile, upiId)
                       VALUES (?, 'example', 'Meera', '+919876543210', 'test@bank')""", arrayOf(owner),
                )
                db.execSQL(
                    """UPDATE split_parts SET recipient_id='example', recipient_name='Meera',
                       recipient_mobile='+919876543210', recipient_upiId='test@bank'
                       WHERE owner=? AND partNumber=1""", arrayOf(owner),
                )
            }
            db.version = schema.getInt("version")
        }
    }
}
