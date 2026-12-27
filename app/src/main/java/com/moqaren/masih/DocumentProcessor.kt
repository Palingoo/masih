package com.moqaren.masih

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

interface DocumentProcessor {
    fun rotate(src: Bitmap, degrees: Int): Bitmap
    fun filter(src: Bitmap, mode: FilterMode): Bitmap
    fun crop(src: Bitmap, rect: Rect): Bitmap
    fun perspective(src: Bitmap, quad: FloatArray): Bitmap
}

enum class FilterMode { COLOR, GRAY, BW, CONTRAST }

object SimpleProcessor : DocumentProcessor {
    override fun rotate(src: Bitmap, degrees: Int): Bitmap {
        val m = Matrix()
        m.postRotate(degrees.toFloat())
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    override fun filter(src: Bitmap, mode: FilterMode): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint()
        if (mode != FilterMode.COLOR) {
            val cm: ColorMatrix = when (mode) {
                FilterMode.GRAY -> {
                    val m = ColorMatrix()
                    m.setSaturation(0f)
                    m
                }
                FilterMode.CONTRAST -> ColorMatrix(
                    floatArrayOf(
                        1.6f, 0f, 0f, 0f, -60f,
                        0f, 1.6f, 0f, 0f, -60f,
                        0f, 0f, 1.6f, 0f, -60f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                else -> {
                    val m = ColorMatrix()
                    m.setSaturation(0f)
                    val t = ColorMatrix()
                    t.setScale(3f, 3f, 3f, 1f)
                    m.postConcat(t)
                    m
                }
            }
            paint.colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    override fun crop(src: Bitmap, rect: Rect): Bitmap {
        val r = Rect(max(0, rect.left), max(0, rect.top), min(src.width, rect.right), min(src.height, rect.bottom))
        if (r.width() <= 0 || r.height() <= 0) return src
        return Bitmap.createBitmap(src, r.left, r.top, r.width(), r.height())
    }

    override fun perspective(src: Bitmap, quad: FloatArray): Bitmap {
        val wTop = dist(quad[0], quad[1], quad[2], quad[3])
        val wBot = dist(quad[6], quad[7], quad[4], quad[5])
        val hLeft = dist(quad[0], quad[1], quad[6], quad[7])
        val hRight = dist(quad[2], quad[3], quad[4], quad[5])
        val w = max(wTop, wBot).toInt().coerceAtLeast(1)
        val h = max(hLeft, hRight).toInt().coerceAtLeast(1)
        val src4 = floatArrayOf(quad[0], quad[1], quad[2], quad[3], quad[4], quad[5], quad[6], quad[7])
        val dst4 = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat())
        val m = Matrix()
        m.setPolyToPoly(src4, 0, dst4, 0, 4)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        return sqrt(dx * dx + dy * dy)
    }
}
