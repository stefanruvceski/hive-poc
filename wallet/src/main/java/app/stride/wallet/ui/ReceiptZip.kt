package app.stride.wallet.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import app.stride.wallet.domain.Barcodes
import app.stride.wallet.domain.ReceiptExport
import app.stride.wallet.model.CardFormat
import app.stride.wallet.model.Receipt
import java.io.ByteArrayOutputStream

/** "Export all receipts (ZIP)": writes `ReceiptExport.zip` into the file the user picked (SAF). Call off the main thread. */
object ReceiptZip {
    /** Pixels per QR module and the quiet zone around the code, in modules. */
    private const val SCALE = 8
    private const val MARGIN = 4

    /** The receipt link's QR code as a PNG: black modules on white, with a quiet zone. */
    fun qrPng(link: String): ByteArray? {
        val m = Barcodes.matrix(link, CardFormat.QR_CODE) ?: return null
        val size = (m.width + 2 * MARGIN) * SCALE
        val pixels = IntArray(size * size) { Color.WHITE }
        for (y in 0 until m.height) for (x in 0 until m.width) {
            if (!m.get(x, y)) continue
            for (dy in 0 until SCALE) {
                val row = ((y + MARGIN) * SCALE + dy) * size + (x + MARGIN) * SCALE
                pixels.fill(Color.BLACK, row, row + SCALE)
            }
        }
        val bitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    /** True when the ZIP was written. */
    fun write(context: Context, uri: Uri, receipts: List<Receipt>): Boolean = runCatching {
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: return false
        out.use { ReceiptExport.zip(receipts, it, ::qrPng) }
        true
    }.getOrDefault(false)
}
