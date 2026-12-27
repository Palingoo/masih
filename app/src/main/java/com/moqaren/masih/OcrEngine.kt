package com.moqaren.masih

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

interface OcrEngine {
    suspend fun recognize(bitmap: Bitmap, lang: String = "ara+eng"): String
    fun close()
}

class TesseractEngine(private val ctx: Context) : OcrEngine {
    private var api: TessBaseAPI? = null

    private fun prepare(): File {
        val dir = File(ctx.filesDir, "tessdata")
        if (!dir.exists()) dir.mkdirs()
        listOf("ara.traineddata", "eng.traineddata").forEach { name ->
            val out = File(dir, name)
            if (!out.exists()) {
                ctx.assets.open("tessdata/$name").use { i -> out.outputStream().use { o -> i.copyTo(o) } }
            }
        }
        return dir
    }

    private fun getApi(lang: String): TessBaseAPI {
        val existing = api
        if (existing != null) return existing
        val dir = prepare()
        val a = TessBaseAPI()
        a.setDebug(false)
        a.init(ctx.filesDir.absolutePath, lang)
        api = a
        return a
    }

    override suspend fun recognize(bitmap: Bitmap, lang: String): String = withContext(Dispatchers.Default) {
        val a = getApi(lang)
        a.setImage(bitmap)
        val text = a.utF8Text ?: ""
        a.clear()
        text.trim()
    }

    override fun close() {
        api?.end()
        api = null
    }
}
