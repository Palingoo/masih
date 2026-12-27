package com.moqaren.masih

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object PdfUtil {
    suspend fun export(pages: List<File>, out: File): File = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        pages.forEachIndexed { idx, f ->
            val bmp = android.graphics.BitmapFactory.decodeFile(f.absolutePath)
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, idx + 1).create()
            val page = doc.startPage(pageInfo)
            val c = page.canvas
            c.drawColor(Color.WHITE)
            val scale = minOf(595f / bmp.width, 842f / bmp.height)
            val w = bmp.width * scale; val h = bmp.height * scale
            c.drawBitmap(bmp, (595 - w) / 2f, (842 - h) / 2f, null)
            doc.finishPage(page)
            bmp.recycle()
        }
        out.outputStream().use { doc.writeTo(it) }
        doc.close()
        out
    }

    suspend fun extractText(pdf: File): String = withContext(Dispatchers.IO) {
        try {
            PDDocument.load(pdf).use { doc ->
                PDFTextStripper().getText(doc).trim()
            }
        } catch (e: Exception) {
            ""
        }
    }

    suspend fun renderPage(ctx: Context, pdf: File, index: Int, scale: Float = 2f): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val fd = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)
            PdfRenderer(fd).use { r ->
                if (index >= r.pageCount) return@withContext null
                r.openPage(index).use { p ->
                    val b = Bitmap.createBitmap((p.width * scale).toInt(), (p.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                    b.eraseColor(Color.WHITE)
                    p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    b
                }
            }
        } catch (e: Exception) { null }
    }

    suspend fun pageCount(pdf: File): Int = withContext(Dispatchers.IO) {
        try {
            val fd = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)
            PdfRenderer(fd).use { it.pageCount }
        } catch (e: Exception) { 0 }
    }
}
