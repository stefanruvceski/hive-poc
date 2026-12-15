package app.stride.wallet.domain

import app.stride.wallet.model.Receipt
import app.stride.wallet.model.ReceiptStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class ReceiptExportTest {
    private fun receipt(id: String, url: String = "https://suf.purs.gov.rs/v/?vl=$id") = Receipt(
        id = id, url = url, status = ReceiptStatus.OK, company = "Maxi d.o.o.", shop = "Maxi 12", tin = "100000001",
        total = 8379.98, time = "2026-10-25T14:03:11", invoiceNumber = "AB-1", journal = "ПИБ: 100000001",
        addedAt = "2026-10-25T12:00:00Z",
    )

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val out = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                out[e.name] = zip.readBytes()
            }
        }
        return out
    }

    @Test fun zipName() {
        assertEquals("hive-receipts-2026-12-15.zip", ReceiptExport.zipName("2026-12-15"))
    }

    @Test fun fileNamesAreSafeAndUnique() {
        val used = mutableSetOf<String>()
        val a = ReceiptExport.fileBase(receipt("rcp_1abcdef"), used)
        val b = ReceiptExport.fileBase(receipt("rcp_2abcdef"), used)
        assertTrue(a, Regex("2026-10-25_1403_[a-z0-9-]+_abcdef").matches(a))
        assertNotEquals(a, b)
        assertEquals("$a-2", b)
    }

    @Test fun pendingReceiptUsesWhenItWasSaved() {
        val r = Receipt("pending1", "https://x", addedAt = "2026-12-01T09:05:44.123Z")
        assertTrue(ReceiptExport.fileBase(r, mutableSetOf()).startsWith("2026-12-01_0905_"))
        assertEquals("Not read from the tax office yet.\n\nhttps://x\n", ReceiptExport.text(r))
    }

    @Test fun textIsTheJournalWithTheLink() {
        val r = receipt("r1").copy(journal = "ПИБ: 1\nУКУПНО 8.379,98\n\n")
        assertEquals("ПИБ: 1\nУКУПНО 8.379,98\n\n${r.url}\n", ReceiptExport.text(r))
    }

    @Test fun csvQuotesAndKeepsEveryReceipt() {
        val csv = ReceiptExport.csv(listOf("a" to receipt("r1").copy(note = "gorivo, \"put\""), "b" to receipt("r2").copy(total = null)))
        val lines = csv.removePrefix("﻿").trimEnd().split("\r\n")
        assertTrue(csv.startsWith("﻿"))
        assertEquals("file,date,time,shop,company,pib,total_rsd,invoice_number,status,note,url", lines[0])
        assertTrue(lines[1], lines[1].startsWith("a,2026-10-25,14:03,"))
        assertTrue(lines[1], lines[1].endsWith(",100000001,8379.98,AB-1,ok,\"gorivo, \"\"put\"\"\",https://suf.purs.gov.rs/v/?vl=r1"))
        assertTrue(lines[2], lines[2].contains(",100000001,,AB-1,ok,"))
        assertEquals(3, lines.size)
    }

    @Test fun zipHoldsCsvQrAndTextPerReceipt() {
        val out = ByteArrayOutputStream()
        ReceiptExport.zip(listOf(receipt("r1"), receipt("mani1", url = "")), out) { link -> link.toByteArray() }
        val files = unzip(out.toByteArray())

        assertEquals("receipts.csv", files.keys.first())
        assertEquals(4, files.size) // csv + r1.png + r1.txt + mani1.txt (no link, no QR)
        val png = files.keys.single { it.endsWith(".png") }
        assertEquals("https://suf.purs.gov.rs/v/?vl=r1", String(files.getValue(png)))
        assertTrue(files.keys.any { it.endsWith("_mani1.txt") })
    }
}
