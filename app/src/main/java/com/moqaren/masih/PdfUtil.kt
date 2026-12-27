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
            var doc: PDDocument? = null
            try {
                doc = PDDocument.load(pdf)
                PDFTextStripper().getText(doc).trim()
            } finally {
                doc?.close()
            }
        } catch (e: Exception) {
            ""
        }
    }

    suspend fun renderPage(ctx: Context, pdf: File, index: Int, scale: Float = 2f): Bitmap? = withContext(Dispatchers.IO) {
        var fd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var page: PdfRenderer.Page? = null
        try {
            fd = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(fd)
            if (index >= renderer.pageCount) return@withContext null
            page = renderer.openPage(index)
            val b = Bitmap.createBitmap((page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888)
            b.eraseColor(Color.WHITE)
            page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            b
        } catch (e: Exception) {
            null
        } finally {
            try { page?.close() } catch (e: Exception) {}
            try { renderer?.close() } catch (e: Exception) {}
            try { fd?.close() } catch (e: Exception) {}
        }
    }

    suspend fun pageCount(pdf: File): Int = withContext(Dispatchers.IO) {
        var fd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            fd = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(fd)
            renderer.pageCount
        } catch (e: Exception) {
            0
        } finally {
            try { renderer?.close() } catch (e: Exception) {}
            try { fd?.close() } catch (e: Exception) {}
        }
    }
}
