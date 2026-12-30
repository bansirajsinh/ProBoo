package com.proboo.app.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader.TileMode.CLAMP
import android.graphics.SweepGradient
import android.graphics.drawable.Drawable

/** Static glass artwork shared by Compose and the native limit window.
 * Keep shader parameters, not a screen-sized bitmap or a live blur layer. */
internal class DropletBackdrop : Drawable() {
    private val layers = mutableListOf<Pair<Paint, (Canvas, Paint) -> Unit>>()

    override fun onBoundsChange(bounds: Rect) {
        layers.clear()
        if (bounds.isEmpty) return
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val unit = minOf(w, h)
        val line = unit / 400f
        fun layer(paint: Paint, draw: (Canvas, Paint) -> Unit) {
            layers.add(paint to draw)
        }
        fun ink() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        layer(ink().apply {
            shader = LinearGradient(0f, 0f, w * .64f, h,
                intArrayOf(0xFF081331.toInt(), 0xFF060D22.toInt(), 0xFF0E1534.toInt(), 0xFF050C20.toInt()),
                null, CLAMP)
        }) { c, p -> c.drawRect(0f, 0f, w, h, p) }

        // Midnight base, pools of indigo and blue, a small mint reflection.
        fun light(x: Float, y: Float, radius: Float, rgb: Int) {
            val cx = w * x
            val cy = h * y
            val r = unit * radius
            layer(ink().apply {
                shader = RadialGradient(cx, cy, r, rgb, rgb and 0x00FFFFFF, CLAMP)
            }) { c, p -> c.drawCircle(cx, cy, r, p) }
        }
        light(.90f, .09f, .84f, 0xAD544CD2.toInt())
        light(.04f, .49f, .83f, 0xA8225BC6.toInt())
        light(.94f, .78f, .84f, 0x884C3BCA.toInt())
        light(.17f, 1.04f, .62f, 0x6C0FAFBD)

        fun drop(x: Float, y: Float, radius: Float, tint: Int) {
            val cx = x * w
            val cy = y * h
            val r = unit * radius
            fun circle(paint: Paint) = layer(paint) { c, p -> c.drawCircle(cx, cy, r, p) }
            // Two offset light sources give the far edge its magnified band of colour.
            circle(ink().apply {
                shader = RadialGradient(cx, cy, r,
                    intArrayOf(0x1605102A, 0x3D081438, 0x55050F2A, tint, 0x25163474, 0x757193DE),
                    floatArrayOf(0f, .42f, .70f, .91f, .98f, 1f), CLAMP)
            })
            circle(ink().apply {
                shader = LinearGradient(cx - .54f * r, cy - .84f * r, cx + .54f * r, cy + .84f * r,
                    intArrayOf(0x718DAFFF, 0x0A6AA0FF, 0x30030920, 0x058BCBFF, 0x588DE5FF),
                    floatArrayOf(0f, .13f, .52f, .82f, 1f), CLAMP)
            })
            val reflection = SweepGradient(cx, cy,
                intArrayOf(0x1340BEFF, 0x918FE5FF.toInt(), 0x1F7CC2FF, 0x055681CE, 0x25B1CCFF,
                    0xDAF2FAFF.toInt(), 0x3DB7D4FF, 0x086B67EC, 0x1340BEFF),
                floatArrayOf(0f, .11f, .24f, .42f, .53f, .63f, .70f, .84f, 1f))
            fun rim(weight: Float, opacity: Int) {
                val paint = ink().apply {
                    style = Paint.Style.STROKE
                    strokeWidth = line * weight
                    shader = reflection
                    alpha = opacity
                }
                val inside = r - paint.strokeWidth * .5f
                layer(paint) { c, p -> c.drawCircle(cx, cy, inside, p) }
            }
            rim(6f, 32)
            rim(1.1f, 202)
            // Limit the specular spot to its own small patch of glass.
            val shine = ink().apply {
                shader = RadialGradient(cx - r * .62f, cy - r * .63f, r * .13f,
                    0x4ACEEAFF, 0x00AFCFFF, CLAMP)
            }
            layer(shine) { c, p ->
                c.drawCircle(cx - r * .62f, cy - r * .63f, r * .13f, p)
            }
        }
        drop(.93f, .095f, .37f, 0x562B67FF)
        drop(-.07f, .49f, .46f, 0x52438CF8)
        drop(.86f, .76f, .34f, 0x565B64FD)
        if (h > w) {
            drop(.825f, .346f, .072f, 0x414BCEDD)
            drop(.18f, .875f, .11f, 0x4A25BFB5)
        }
    }

    override fun draw(canvas: Canvas) {
        val checkpoint = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.clipRect(0, 0, bounds.width(), bounds.height())
        for (i in layers.indices) {
            val (paint, draw) = layers[i]
            draw(canvas, paint)
        }
        canvas.restoreToCount(checkpoint)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Unused by Android")
    override fun getOpacity() = PixelFormat.OPAQUE
}
