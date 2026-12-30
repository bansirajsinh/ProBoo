package com.proboo.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader.TileMode.CLAMP
import kotlin.math.roundToInt

/** The app and the native limit window share the same opaque, offline backdrop.
 * Render only on a size change. A capped texture keeps each frame to one draw. */
internal object DropletBackdrop {
    fun render(width: Int, height: Int): Bitmap {
        val scale = minOf(1f, 1280f / maxOf(width, height, 1))
        val w = (width * scale).roundToInt().coerceAtLeast(1)
        val h = (height * scale).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF010105.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

        // Each lens has a dark core, blue dispersion and a narrow reflected light.
        // Work in local coordinates so a wide window still has curved edges.
        fun lens(x: Float, y: Float, rx: Float, ry: Float, tilt: Float, light: Float) {
            canvas.save()
            canvas.translate(w * x, h * y)
            canvas.rotate(tilt)
            val radius = rx * w
            canvas.scale(1f, ry * h / radius)
            paint.style = Paint.Style.FILL
            paint.shader = RadialGradient(0f, 0f, radius,
                intArrayOf(0xFF060821.toInt(), 0xFD070D37.toInt(), 0xFE010315.toInt(),
                    0xFF000106.toInt(), 0xFF030731.toInt(), 0xFF17235B.toInt(),
                    0xFF070A1E.toInt(), 0xFF010105.toInt(), 0xFF202035.toInt()),
                floatArrayOf(0f, .31f, .54f, .65f, .736f, .807f, .875f, .985f, 1f), CLAMP)
            canvas.drawCircle(0f, 0f, radius, paint)
            // Offset the inner reflection from the rim to create a refracted crescent.
            paint.shader = RadialGradient(-.09f * radius, -.05f * radius, .96f * radius,
                intArrayOf(0x000C25FF, 0x000C25FF, 0x50283CED, 0x746C699F, 0x3041369E, 0x00120223),
                floatArrayOf(0f, .77f, .847f, .917f, .96f, 1f), CLAMP)
            canvas.drawCircle(0f, 0f, radius, paint)
            paint.shader = LinearGradient(0f, (light - .71f) * radius, 0f, (light + .75f) * radius,
                intArrayOf(0xC3000003.toInt(), 0x31000311, 0x00000410, 0xB3000006.toInt()), null, CLAMP)
            canvas.drawCircle(0f, 0f, radius, paint)
            paint.style = Paint.Style.STROKE
            paint.shader = LinearGradient(0f, (light - .55f) * radius, 0f, (light + .59f) * radius,
                intArrayOf(0x006D82FF, 0x348697DA, 0xEAF9FAFF.toInt(), 0x6DA9C3FF, 0x006080E1),
                floatArrayOf(0f, .24f, .48f, .65f, 1f), CLAMP)
            val hairline = (minOf(w, h) / 400f).coerceAtLeast(1f)
            fun rim(thickness: Float, alpha: Int) {
                paint.alpha = alpha
                paint.strokeWidth = hairline * thickness
                canvas.drawCircle(0f, 0f, radius - paint.strokeWidth / 2, paint)
            }
            rim(10f, 14)
            rim(4f, 34)
            rim(1.65f, 70)
            rim(.78f, 238)
            paint.alpha = 255
            canvas.restore()
        }

        if (h >= w) {
            lens(.055f, .47f, .80f, .45f, 4f, -.30f)
            lens(-.32f, .18f, .91f, .68f, 8f, -.05f)
            lens(1.18f, .99f, .76f, .34f, -18f, -.50f)
        } else {
            lens(.41f, .67f, .42f, .80f, -8f, -.40f)
            lens(.03f, .28f, .53f, 1.12f, 12f, .02f)
            lens(1.07f, .92f, .32f, .61f, -9f, -.40f)
        }
        return bitmap
    }
}
