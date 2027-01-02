// SPDX-License-Identifier: Apache-2.0

package com.android.systemui.media.controls.ui.drawable

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import com.android.internal.graphics.ColorUtils
import kotlin.math.max
import kotlin.math.min

/**
 * The cover and the background of the stock player, in the look of the player of the island. The
 * background is drawn once for each track, blurring it on the screen would cost power all the time.
 */
object MediaCardArt {
    private const val COVER_SIZE_DP = 76
    private const val BACKDROP_WIDTH = 96
    private const val BLUR_RADIUS = 5
    private const val BLUR_PASSES = 3
    private const val COVER_ALPHA = 128
    private val CardColor = Color.rgb(0x0C, 0x0D, 0x10)

    /** The cover cut to a square, large enough for the large player. */
    @JvmStatic
    fun cover(context: Context, icon: Icon?): Bitmap? {
        val size = (COVER_SIZE_DP * context.resources.displayMetrics.density).toInt()
        var drawable = icon?.loadDrawable(context) ?: return null
        if (drawable is BitmapDrawable) {
            val source = drawable.bitmap ?: return null
            // A hardware bitmap cannot be drawn into another bitmap.
            if (source.config == Bitmap.Config.HARDWARE) {
                val copy = source.copy(Bitmap.Config.ARGB_8888, false) ?: return null
                drawable = BitmapDrawable(context.resources, copy)
            }
            drawable.setMipMap(true)
        }
        val width = drawable.intrinsicWidth
        val height = drawable.intrinsicHeight
        val scale = if (width > 0 && height > 0) size.toFloat() / min(width, height) else 1f
        val halfWidth = if (width > 0 && height > 0) width * scale / 2f else size / 2f
        val halfHeight = if (width > 0 && height > 0) height * scale / 2f else size / 2f
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val bounds = Rect()
        RectF(
                size / 2f - halfWidth,
                size / 2f - halfHeight,
                size / 2f + halfWidth,
                size / 2f + halfHeight,
            )
            .roundOut(bounds)
        drawable.bounds = bounds
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    /** A dark card with a trace of the cover, or only of [accent] if there is none. */
    @JvmStatic
    fun backdrop(context: Context, cover: Bitmap?, accent: Int, width: Int, height: Int): Drawable {
        val ratio = if (width > 0 && height > 0) height.toFloat() / width else 0.3f
        val w = BACKDROP_WIDTH
        val h = (w * ratio).toInt().coerceIn(8, w)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(CardColor)
        if (cover != null) {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = COVER_ALPHA }
            val top = (w - h) / 2f
            canvas.drawBitmap(cover, null, RectF(0f, -top, w.toFloat(), w - top), paint)
            blur(bitmap)
        }
        val accentAlpha = if (cover != null) 26 else 56
        shade(canvas, ColorUtils.setAlphaComponent(accent, accentAlpha), Color.TRANSPARENT)
        // Keeps white text readable on every cover.
        if (cover != null) shade(canvas, Color.argb(77, 0, 0, 0), Color.argb(140, 0, 0, 0))
        return BitmapDrawable(context.resources, bitmap).apply { setDither(true) }
    }

    private fun shade(canvas: Canvas, top: Int, bottom: Int) {
        val paint = Paint()
        val height = canvas.height.toFloat()
        paint.shader = LinearGradient(0f, 0f, 0f, height, top, bottom, Shader.TileMode.CLAMP)
        canvas.drawPaint(paint)
    }

    private fun blur(bitmap: Bitmap) {
        val w = bitmap.width
        val h = bitmap.height
        var source = IntArray(w * h)
        var target = IntArray(w * h)
        bitmap.getPixels(source, 0, w, 0, 0, w, h)
        repeat(BLUR_PASSES) {
            for (y in 0 until h) average(source, target, y * w, 1, w)
            for (x in 0 until w) average(target, source, x, w, h)
        }
        bitmap.setPixels(source, 0, w, 0, 0, w, h)
    }

    /** Replaces every pixel of one row or column with the average around it. */
    private fun average(source: IntArray, target: IntArray, start: Int, step: Int, count: Int) {
        for (i in 0 until count) {
            val from = max(0, i - BLUR_RADIUS)
            val to = min(count - 1, i + BLUR_RADIUS)
            var red = 0
            var green = 0
            var blue = 0
            for (j in from..to) {
                val color = source[start + j * step]
                red += Color.red(color)
                green += Color.green(color)
                blue += Color.blue(color)
            }
            val n = to - from + 1
            target[start + i * step] = Color.rgb(red / n, green / n, blue / n)
        }
    }
}
