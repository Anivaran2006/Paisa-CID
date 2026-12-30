package com.paisacid.app.data

import com.paisacid.app.core.model.Category
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import com.paisacid.app.core.model.Payment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate

class TransactionCsvTest {
    private val header = "\uFEFFDate,Type,Amount (INR),Category,Payment method,Income source,Note\r\n"
    private val date = LocalDate.of(2025, 2, 18)
    private val expense = Entry("1", Kind.EXPENSE, 5, date, Category.FOOD, Payment.UPI)
    private val income = Entry("2", Kind.INCOME, 120_000L, date, source = "Salary")

    private fun export(vararg rows: Entry): String {
        val output = ByteArrayOutputStream()
        writeCsv(output, rows.toList())
        return output.toString("UTF-8")
    }

    @Test fun emptyExportHasAHeader() {
        assertEquals(header, export())
    }

    @Test fun decimalRupeesUnicodeAndQuotedMultilineNotes() {
        assertEquals(
            header +
                "2025-02-18,Expense,0.05,Food,UPI,\"\",\"चाय, \"\"कड़क\"\"\n☕\"\r\n" +
                "2025-02-18,Income,1200.00,,,\"Salary\",\"\"\r\n",
            export(expense.copy(note = "चाय, \"कड़क\"\n☕"), income)
        )
    }

    @Test fun guardFormulaPrefixesEvenAfterHiddenWhitespace() {
        listOf("=", "+", "-", "@", "\r", "\n", "\t", "  \uFEFF＝", "\u200B@", "＋", "－", "＠").forEach {
            val text = it + "42"
            val quoted = "\"'" + text + "\""
            val result = export(income.copy(source = text, note = text))
            assertTrue(result.endsWith(quoted + "," + quoted + "\r\n"))
        }
    }

    @Test fun delimitersCannotBreakOutOfAQuotedField() {
        val result = export(expense.copy(note = "Chai\",=42"))
        assertTrue(result.endsWith(",\"Chai\"\",=42\"\r\n"))
    }

    @Test(expected = IOException::class) fun ioFailurePropagatesToTheCaller() {
        val broken = object : OutputStream() {
            override fun write(b: Int): Unit = throw IOException()
        }
        writeCsv(broken, listOf(income))
    }
}
