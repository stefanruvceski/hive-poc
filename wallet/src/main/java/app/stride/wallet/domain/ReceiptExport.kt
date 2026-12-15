package app.stride.wallet.domain

import app.stride.wallet.model.Receipt
import java.io.OutputStream
import java.text.Normalizer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Every receipt in one ZIP (pure, tested): `receipts.csv` plus, per receipt, its QR code as a PNG (receipts with a
 * tax-office link) and its printed text. The PNG comes from the caller (`ui/ReceiptZip` draws it with ZXing), so this
 * stays plain JVM.
 */
object ReceiptExport {
    fun zipName(today: String) = "hive-receipts-$today.zip"

    /** `YYYY-MM-DDTHH:mm`: when the receipt was issued, else when it was saved. */
    private fun whenOf(r: Receipt): String = (r.time ?: r.addedAt).padEnd(16, '0').take(16)

    private fun slug(text: String): String {
        val latin = (FiscalParse.latin(text) ?: text).replace("Đ", "Dj").replace("đ", "dj")
        val s = Normalizer.normalize(latin, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).trimEnd('-')
        return s.ifEmpty { "receipt" }
    }

    /** A file name (no extension) for [r] that is not in [used] yet; adds it to [used]. */
    fun fileBase(r: Receipt, used: MutableSet<String>): String {
        val t = whenOf(r)
        val base = "${t.take(10)}_${t.substring(11, 13)}${t.substring(14, 16)}_${slug(Brands.title(r))}_${r.id.takeLast(6)}"
        var name = base
        var n = 2
        while (name in used) name = "$base-${n++}"
        used += name
        return name
    }

    /** The receipt as printed with its link; a note instead when it has not been read yet. */
    fun text(r: Receipt): String {
        val body = r.journal?.takeIf { it.isNotBlank() }?.trimEnd() ?: "Not read from the tax office yet."
        return if (r.url.isBlank()) "$body\n" else "$body\n\n${r.url}\n"
    }

    private fun quote(cell: String) =
        if (cell.any { it == '"' || it == ',' || it == ';' || it == '\n' || it == '\r' }) "\"" + cell.replace("\"", "\"\"") + "\"" else cell

    private val header = listOf("file", "date", "time", "shop", "company", "pib", "total_rsd", "invoice_number", "status", "note", "url")

    /** One row per receipt, UTF-8 with a byte-order mark so spreadsheets open it correctly. */
    fun csv(rows: List<Pair<String, Receipt>>): String {
        val lines = listOf(header) + rows.map { (file, r) ->
            val t = whenOf(r)
            listOf(
                file, t.take(10), t.substring(11, 16), Brands.title(r), r.company.orEmpty(), r.tin?.trim().orEmpty(),
                r.total?.let { String.format(java.util.Locale.ROOT, "%.2f", it) }.orEmpty(), r.invoiceNumber.orEmpty(),
                r.status.name.lowercase(), r.note, r.url,
            )
        }
        return "﻿" + lines.joinToString("\r\n") { cells -> cells.joinToString(",") { quote(it) } } + "\r\n"
    }

    /** Writes the ZIP to [out]: the CSV, then `<name>.png` (when [png] draws the link) and `<name>.txt` per receipt. */
    fun zip(receipts: List<Receipt>, out: OutputStream, png: (String) -> ByteArray?) {
        val used = mutableSetOf<String>()
        val rows = receipts.map { fileBase(it, used) to it }
        ZipOutputStream(out).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put("receipts.csv", csv(rows).toByteArray(Charsets.UTF_8))
            for ((file, r) in rows) {
                if (r.url.isNotBlank()) png(r.url)?.let { put("$file.png", it) }
                put("$file.txt", text(r).toByteArray(Charsets.UTF_8))
            }
        }
    }
}
