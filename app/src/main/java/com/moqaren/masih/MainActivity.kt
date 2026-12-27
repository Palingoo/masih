package com.moqaren.masih

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {
    private lateinit var content: LinearLayout
    private val engine by lazy { TesseractEngine(this) }
    private val pagesDir: File by lazy { File(filesDir, "docs/pages").apply { mkdirs() } }

    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) addImageFromUri(uri)
    }
    private val openPdf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importPdf(uri)
    }
    private val camera = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val path = res.data?.getStringExtra("path")
        if (path != null && File(path).exists()) refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(36, 48, 36, 48)
        content.gravity = Gravity.CENTER_HORIZONTAL
        setContentView(ScrollView(this).apply { addView(content) })
        refresh()
    }

    private fun pages(): List<File> = pagesDir.listFiles()?.sortedBy { it.name } ?: emptyList()

    private fun btn(label: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.setOnClickListener { onClick() }
        return b
    }

    private fun refresh() {
        content.removeAllViews()
        val title = TextView(this)
        title.text = "ماسح ومستخرج نصوص"
        title.textSize = 22f
        content.addView(title)
        val sub = TextView(this)
        sub.text = "كل المعالجة تتم على جهازك، بدون إنترنت ولا تتبع"
        sub.textSize = 12f
        content.addView(sub)
        content.addView(btn("التقاط صورة") { camera.launch(Intent(this, CameraActivity::class.java)) })
        content.addView(btn("اختيار صورة من المعرض") {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        })
        content.addView(btn("استيراد PDF واستخراج نصه") { openPdf.launch(arrayOf("application/pdf")) })
        content.addView(btn("استخراج النص من الصفحات (${pages().size})") { runOcr() })
        content.addView(btn("تصدير PDF ومشاركته") { exportPdf() })

        val list = pages()
        if (list.isNotEmpty()) {
            val hdr = TextView(this)
            hdr.text = "الصفحات:"
            hdr.textSize = 14f
            content.addView(hdr)
            list.forEachIndexed { i, f ->
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                val tv = TextView(this)
                tv.text = "صفحة ${i + 1}"
                tv.textSize = 14f
                tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                row.addView(tv)
                val del = Button(this)
                del.text = "حذف"
                del.setOnClickListener { f.delete(); refresh() }
                row.addView(del)
                content.addView(row)
            }
            content.addView(btn("مسح كل الصفحات") {
                pages().forEach { it.delete() }
                refresh()
            })
        }
    }

    private fun addImageFromUri(uri: Uri) {
        lifecycleScope.launch {
            val f = File(pagesDir, "page_${System.currentTimeMillis()}.jpg")
            withContext(Dispatchers.IO) {
                val input = contentResolver.openInputStream(uri)
                if (input != null) {
                    input.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                }
            }
            refresh()
        }
    }

    private fun importPdf(uri: Uri) {
        progress("جاري قراءة الملف…")
        lifecycleScope.launch {
            try {
                val tmp = File(cacheDir, "import.pdf")
                withContext(Dispatchers.IO) {
                    val input = contentResolver.openInputStream(uri)
                    if (input != null) {
                        input.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                    }
                }
                val text = PdfUtil.extractText(tmp)
                if (text.length > 20) {
                    showText(text)
                    return@launch
                }
                val n = PdfUtil.pageCount(tmp)
                if (n == 0) {
                    toast("ما قدرت أقرأ الملف")
                    refresh()
                    return@launch
                }
                val sb = StringBuilder()
                for (i in 0 until n) {
                    progress("OCR صفحة ${i + 1} من $n…")
                    val bmp = PdfUtil.renderPage(this@MainActivity, tmp, i)
                    if (bmp != null) {
                        bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, File(pagesDir, "page_${System.currentTimeMillis()}_$i.jpg").outputStream())
                        sb.append(engine.recognize(bmp)).append("\n\n")
                    }
                }
                showText(sb.toString().trim())
            } catch (e: Exception) {
                toast("تعذّر قراءة الملف")
                refresh()
            }
        }
    }

    private fun runOcr() {
        val list = pages()
        if (list.isEmpty()) {
            toast("أضف صفحة أولاً")
            return
        }
        lifecycleScope.launch {
            val sb = StringBuilder()
            try {
                list.forEachIndexed { i, f ->
                    progress("OCR صفحة ${i + 1} من ${list.size}…")
                    val bmp = BitmapFactory.decodeFile(f.absolutePath)
                    if (bmp != null) sb.append(engine.recognize(bmp)).append("\n\n")
                }
                showText(sb.toString().trim())
            } catch (e: Exception) {
                toast("تعذّر تنفيذ OCR")
                refresh()
            }
        }
    }

    private fun exportPdf() {
        val list = pages()
        if (list.isEmpty()) {
            toast("أضف صفحة أولاً")
            return
        }
        lifecycleScope.launch {
            progress("جاري إنشاء PDF…")
            val out = File(File(filesDir, "docs"), "scan_${System.currentTimeMillis()}.pdf")
            PdfUtil.export(list, out)
            val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.fileprovider", out)
            val share = Intent(Intent.ACTION_SEND)
            share.type = "application/pdf"
            share.putExtra(Intent.EXTRA_STREAM, uri)
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            refresh()
            startActivity(Intent.createChooser(share, "مشاركة PDF"))
        }
    }

    private fun showText(text: String) {
        content.removeAllViews()
        val et = EditText(this)
        et.setText(text)
        et.textSize = 16f
        et.isFocusable = true
        et.isTextSelectable = true
        et.minimumHeight = 400
        content.addView(et)
        content.addView(btn("نسخ الكل") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("نص", et.text.toString()))
            toast("تم النسخ")
        })
        content.addView(btn("مشاركة النص") {
            val i = Intent(Intent.ACTION_SEND)
            i.type = "text/plain"
            i.putExtra(Intent.EXTRA_TEXT, et.text.toString())
            startActivity(Intent.createChooser(i, "مشاركة"))
        })
        content.addView(btn("رجوع") { refresh() })
    }

    private fun progress(msg: String) {
        content.removeAllViews()
        val tv = TextView(this)
        tv.text = msg
        tv.textSize = 16f
        content.addView(tv)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
