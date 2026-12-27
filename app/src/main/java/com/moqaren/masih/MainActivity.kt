package com.moqaren.masih

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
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
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 48)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        setContentView(ScrollView(this).apply { addView(content) })
        refresh()
    }

    private fun pages(): List<File> = pagesDir.listFiles()?.sortedBy { it.name } ?: emptyList()

    private fun btn(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        setOnClickListener { onClick() }
    }

    private fun refresh() {
        content.removeAllViews()
        content.addView(TextView(this).apply {
            text = "ماسح ومستخرج نصوص"
            textSize = 22f
            gravity = Gravity.CENTER
        })
        content.addView(TextView(this).apply {
            text = "كل المعالجة تتم على جهازك، بدون إنترنت ولا تتبع"
            textSize = 12f
            gravity = Gravity.CENTER
        })
        content.addView(btn("التقاط صورة") { camera.launch(Intent(this, CameraActivity::class.java)) })
        content.addView(btn("اختيار صورة من المعرض") {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        })
        content.addView(btn("استيراد PDF واستخراج نصه") { openPdf.launch(arrayOf("application/pdf")) })
        content.addView(btn("استخراج النص من الصفحات (${pages().size})") { runOcr() })
        content.addView(btn("تصدير PDF ومشاركته") { exportPdf() })

        val list = pages()
        if (list.isNotEmpty()) {
            content.addView(TextView(this).apply { text = "الصفحات:"; textSize = 14f })
            list.forEachIndexed { i, f ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(TextView(this).apply {
                    text = "صفحة ${i + 1}"
                    textSize = 14f
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(Button(this).apply {
                    text = "حذف"
                    setOnClickListener { f.delete(); refresh() }
                })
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
                contentResolver.openInputStream(uri).use { i -> f.outputStream().use { o -> i!!.copyTo(o) } }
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
                    contentResolver.openInputStream(uri).use { i -> tmp.outputStream().use { o -> i!!.copyTo(o) } }
                }
                var text = PdfUtil.extractText(tmp)
                if (text.length > 20) {
                    showText(text)
                    return@launch
                }
                val n = PdfUtil.pageCount(tmp)
                if (n == 0) { toast("ما قدرت أقرأ الملف"); refresh(); return@launch }
                val sb = StringBuilder()
                for (i in 0 until n) {
                    progress("OCR صفحة ${i + 1} من $n…")
                    val bmp = PdfUtil.renderPage(this@MainActivity, tmp, i) ?: continue
                    bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, File(pagesDir, "page_${System.currentTimeMillis()}_$i.jpg").outputStream())
                    sb.append(engine.recognize(bmp)).append("\n\n")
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
        if (list.isEmpty()) { toast("أضف صفحة أولاً"); return }
        lifecycleScope.launch {
            val sb = StringBuilder()
            try {
                list.forEachIndexed { i, f ->
                    progress("OCR صفحة ${i + 1} من ${list.size}…")
                    val bmp = BitmapFactory.decodeFile(f.absolutePath)
                    sb.append(engine.recognize(bmp)).append("\n\n")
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
        if (list.isEmpty()) { toast("أضف صفحة أولاً"); return }
        lifecycleScope.launch {
            progress("جاري إنشاء PDF…")
            val out = File(File(filesDir, "docs"), "scan_${System.currentTimeMillis()}.pdf")
            PdfUtil.export(list, out)
            val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.fileprovider", out)
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            refresh()
            startActivity(Intent.createChooser(share, "مشاركة PDF"))
        }
    }

    private fun showText(text: String) {
        content.removeAllViews()
        val et = EditText(this).apply {
            this.setText(text)
            textSize = 16f
            isFocusable = true
            isTextSelectable = true
            minHeight = 400
        }
        content.addView(et)
        content.addView(btn("نسخ الكل") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("نص", et.text.toString()))
            toast("تم النسخ")
        })
        content.addView(btn("مشاركة النص") {
            val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, et.text.toString()) }
            startActivity(Intent.createChooser(i, "مشاركة"))
        })
        content.addView(btn("رجوع") { refresh() })
    }

    private fun progress(msg: String) {
        content.removeAllViews()
        content.addView(TextView(this).apply {
            text = msg
            textSize = 16f
            gravity = Gravity.CENTER
        })
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
