package com.paisacid.app.core.network

import com.paisacid.app.core.model.Category
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import com.paisacid.app.core.model.Payment
import com.paisacid.app.core.network.LedgerWire.decode
import com.paisacid.app.core.network.LedgerWire.encode
import com.paisacid.app.domain.Change
import com.paisacid.app.domain.LedgerCloud
import com.paisacid.app.domain.validRemote
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** The RPC derives ownership from the authenticated session and returns the winning record. */
class CloudClient(private val auth: AuthClient) : LedgerCloud {
    override suspend fun push(owner: String, change: Change): Change {
        val response = auth.ledgerRequest(
            owner,
            "rpc/paisa_apply",
            JSONObject().put("p_change", change.encode()),
        )
        return decode(response, owner).singleOrNull()?.takeIf { it.key == change.key }
            ?: throw CloudError(LedgerWire.INVALID)
    }

    override suspend fun pull(owner: String, after: Long): List<Change> {
        val path = "paisa_ledger?user_id=eq.$owner&revision=gt.$after&order=revision.asc&limit=100"
        return decode(auth.ledgerRequest(owner, path), owner)
    }
}

internal object LedgerWire {
    const val INVALID = "The cloud returned an invalid record. Sync is paused."

    fun Change.encode() = JSONObject().apply {
        put("record_key", key)
        put("revision", revision)
        put("mutation", mutation)
        put("deleted", deleted)
        if (limitPaise != null) put("amount_paise", limitPaise)
        entry?.let { tx ->
            put("amount_paise", tx.amountPaise)
            put("kind", tx.kind.name)
            put("entry_date", tx.date.toString())
            put("category", tx.category?.name)
            put("payment", tx.payment?.name)
            put("source", tx.source)
            put("note", tx.note)
        }
    }

    fun decode(response: String, owner: String): List<Change> = try {
        val rows = JSONArray(response)
        List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            require(row.getString("user_id") == owner)
            val key = row.getString("record_key")
            val deleted = row.get("deleted") as Boolean
            val budget = key.length == 7
            if (deleted) require(row.isNull("amount_paise"))
            if (deleted || budget) {
                require(listOf("kind", "entry_date", "category", "payment", "source", "note").all(row::isNull))
            }
            val entry = if (deleted || budget) null else Entry(
                id = key,
                kind = Kind.valueOf(row.getString("kind")),
                amountPaise = row.integer("amount_paise"),
                date = LocalDate.parse(row.getString("entry_date")),
                category = if (row.isNull("category")) null else Category.valueOf(row.getString("category")),
                payment = if (row.isNull("payment")) null else Payment.valueOf(row.getString("payment")),
                source = row.getString("source"),
                note = row.getString("note"),
            )
            Change(
                key = key,
                entry = entry,
                limitPaise = if (budget && !deleted) row.integer("amount_paise") else null,
                deleted = deleted,
                revision = row.integer("revision"),
                mutation = row.getString("mutation"),
            ).also { require(it.validRemote()) }
        }
    } catch (_: Exception) {
        // Never expose a malformed financial payload through parser exception messages.
        throw CloudError(INVALID)
    }

    // JSONObject.getLong also accepts fractional numbers and silently truncates them.
    private fun JSONObject.integer(name: String): Long = (get(name) as Number).toString().toLong()
}
