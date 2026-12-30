package com.paisacid.app.core.network

import com.paisacid.app.core.model.Category
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import com.paisacid.app.core.model.Payment
import com.paisacid.app.core.network.LedgerWire.encode
import com.paisacid.app.domain.Change
import com.paisacid.app.domain.MAX_PAISE
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

class LedgerWireTest {
    private val owner = uuid()
    private val tx = Entry(
        uuid(), Kind.EXPENSE, MAX_PAISE, LocalDate.of(2024, 2, 29),
        Category.TRAVEL, Payment.UPI, note = "  जयपुर 🚆\n₹  ",
    )
    private val expense = Change(tx.id, tx, null, false, 1, uuid())
    private val month = Change("2024-02", null, MAX_PAISE, false, 2, uuid())

    @Test fun preservingIntegerPaiseLocalDatesWhitespaceAndDeletion() {
        val income = Entry(uuid(), Kind.INCOME, 1, tx.date, source = "  Tuition  ")
        val records = listOf(
            expense, month,
            Change(income.id, income, null, false, 3, uuid()),
            Change(uuid(), null, null, true, 4, uuid()),
            Change("2023-12", null, null, true, 5, uuid()),
        )
        val response = JSONArray()
        for (change in records) {
            val request = change.encode()
            assertFalse(request.has("user_id"))
            response.put(request.put("user_id", owner))
        }
        assertEquals(records, LedgerWire.decode(response.toString(), owner))
        assertEquals(emptyList<Change>(), LedgerWire.decode("[]", owner))
    }

    @Test fun rejectsEntirePageWithWrongOwnerOrMalformedRow() {
        val invalid = listOf(
            "user_id" to uuid(), "amount_paise" to 0, "amount_paise" to 101.5,
            "amount_paise" to MAX_PAISE + 1, "category" to "Mystery",
            "entry_date" to "2025-02-29", "payment" to JSONObject.NULL,
            "deleted" to true, "mutation" to "bad-id",
        )
        for ((key, value) in invalid) {
            val page = JSONArray().put(month.encode().put("user_id", owner))
                .put(expense.encode().put("user_id", owner).put(key, value))
            val error = assertThrows(CloudError::class.java) { LedgerWire.decode(page.toString(), owner) }
            assertEquals(LedgerWire.INVALID, error.message)
        }
    }

    @Test fun parserErrorsDoNotExposeFinancialPayload() {
        val malformed = """[{"note":"sensitive note","amount_paise":]"""
        val error = assertThrows(CloudError::class.java) { LedgerWire.decode(malformed, owner) }
        assertEquals(LedgerWire.INVALID, error.message)
        assertEquals(null, error.cause)
    }

    private fun uuid() = UUID.randomUUID().toString()
}
