package com.paisacid.app.data

import com.paisacid.app.core.model.Entry
import java.io.OutputStream
import java.math.BigDecimal

/** Stream one account's visible rows. The caller owns the stream and handles I/O errors. */
fun writeCsv(out: OutputStream, entries: List<Entry>) {
    val csv = out.bufferedWriter(Charsets.UTF_8)
    // BOM for spreadsheet apps that otherwise interpret Indian scripts in a legacy encoding.
    csv.write("\uFEFFDate,Type,Amount (INR),Category,Payment method,Income source,Note\r\n")
    for (entry in entries) {
        csv.append(entry.date.toString()).append(',')
            .append(entry.kind.label).append(',')
            .append(BigDecimal.valueOf(entry.amountPaise, 2).toPlainString()).append(',')
            .append(entry.category?.label.orEmpty()).append(',')
            .append(entry.payment?.label.orEmpty()).append(',')
            .append(csvText(entry.source)).append(',')
            .append(csvText(entry.note)).append("\r\n")
    }
    csv.flush()
}

/**
 * Only source and note are free-form. Escape embedded quotes and enclose the complete
 * value, including line breaks. A leading apostrophe tells spreadsheets to treat
 * potentially active text literally, including when they trim invisible characters.
 */
private fun csvText(value: String): String = buildString {
    append('"')
    val prefix = value.takeWhile {
        it.isWhitespace() || it.isISOControl() || it.category == CharCategory.FORMAT
    }
    val first = value.getOrNull(prefix.length)
    if (prefix.any { it.isISOControl() } || (first != null && first in "=+-@＝＋－＠")) append('\'')
    append(value.replace("\"", "\"\""))
    append('"')
}
