package dev.vyu.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withTranslation
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.atan
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

// The light is fixed at the edge of the planet. Pull the centre further away
// on wide screens to keep both ends of the horizon visible without stretching.
internal fun orbit(c: Canvas) {
    val w = c.width.toFloat()
    val h = c.height.toFloat()
    val unit = min(w, h)
    val sx = .68f * w
    val sy = .57f * h
    val r = 1.11f * w * (1.6f * w / h).coerceIn(1f, 4f)
    val cx = .99f * w
    val dy = sqrt(r * r - (cx - sx) * (cx - sx))
    val cy = sy + dy
    val paint = Paint(Paint.DITHER_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val clamp = Shader.TileMode.CLAMP
    fun palette(vararg colors: String) = IntArray(colors.size) { ("#" + colors[it]).toColorInt() }
    fun glow(x: Float, y: Float, radius: Float, color: Int) {
        val rgb = color and 0xffffff
        val alpha = color ushr 24
        val half = rgb or ((alpha / 2) shl 24)
        val faint = rgb or ((alpha / 8) shl 24)
        paint.shader = RadialGradient(x, y, radius, intArrayOf(color,half,faint,rgb),
            floatArrayOf(0f,.23f,.57f,1f), clamp)
        c.drawCircle(x, y, radius, paint)
    }

    // Space and the atmospheric falloff share one gradient with the surface.
    val far = r + unit
    val stops = floatArrayOf(-.82f,-.48f,-.21f,-.069f,-.018f,-.002f,0f,.002f,.01f,.033f,.09f,.22f,.54f,1f)
    for (i in stops.indices) stops[i] = (r + stops[i] * unit) / far
    paint.shader = RadialGradient(cx, cy, far, palette(
        "060A21","07214B","05326C","0B64B3","38ACE5","B5F8FF","EEFFFF",
        "73F4FF","29BBFF","1075DF","0749A4","061B53","030B22","020516"
    ), stops, clamp)
    c.drawRect(0f, 0f, w, h, paint)

    val top = cy - r
    val clouds = orbitClouds(w, h - top, cx, r, unit)
    paint.shader = null
    try {
        c.drawBitmap(clouds, null, RectF(0f, top, w, h), paint)
    } finally {
        clouds.recycle()
    }
    paint.shader = LinearGradient(0f, sy, w, sy, palette("EC020719","BA071434","4C072454",
        "00072454","5304112C"), floatArrayOf(0f,.17f,.42f,.68f,1f), clamp)
    c.drawRect(0f, 0f, w, h, paint)

    val stars = Random(174)
    paint.shader = null
    repeat(274) {
        val x = stars.nextFloat() * w
        val y = stars.nextFloat() * sy
        val size = stars.nextFloat()
        if (y < sy - .13f * unit) {
            paint.color = Color.argb(17 + (133 * size).toInt(),183,219,255)
            c.drawCircle(x, y, unit * (.00045f + .00135f * size * size * size), paint)
        }
    }
    paint.color = Color.WHITE // Reset the alpha from the last star before tinting with shaders.
    glow(w * .21f, h * .08f, unit * .77f, 0x300f496c)
    glow(w * .93f, h * .28f, unit * .73f, 0x282085bb)

    glow(.86f * w, .94f * h, .57f * unit, 0x691759ce)
    glow(.32f * w, .88f * h, .48f * unit, 0x470267ad)

    // The brightest light grazes the horizon, so the flare is tangent to the limb.
    glow(sx, sy, unit * .42f, 0x8624dcfa.toInt())
    glow(sx, sy, unit * .125f, 0xdeadfaff.toInt())
    glow(sx, sy, unit * .046f, 0xffffffff.toInt())
    c.withTranslation(sx, sy) {
        rotate(atan((sx - cx) / dy) * 57.29578f)
        scale(1f, .09f)
        glow(0f, 0f, unit * .28f, 0xedffffff.toInt())
    }
}

// A small projected noise field gives the cloud banks foreshortening. The
// same seed and fixed sample budget keep their texture stable across densities.
private fun orbitClouds(w: Float, h: Float, cx: Float, r: Float, unit: Float): Bitmap {
    val seed = Random(384)
    val values = FloatArray(8192) { seed.nextFloat() - .5f }
    // Bilinear value noise. Offset each row by an odd stride to avoid visible tiling.
    val mask = values.lastIndex
    fun sample(x: Float, y: Float): Float {
        val ix = x.toInt()
        val iy = y.toInt()
        val dx = x - ix
        val dy = y - iy
        val k = iy * 257 + ix
        val a = values[k and mask] * (1 - dx) + values[(k + 1) and mask] * dx
        val b = values[(k + 257) and mask] * (1 - dx) + values[(k + 258) and mask] * dx
        return a + (b - a) * dy
    }
    val cols = w.toInt().coerceIn(1,352)
    val rows = h.toInt().coerceIn(1,208)
    val pixels = IntArray(rows * cols)
    for (i in 0 until cols) {
        val x = (i + .5f) * w / cols
        val edge = r - sqrt(r * r - (x - cx) * (x - cx))
        val u = x / w * 7f
        for (j in 0 until rows) {
            val depth = ((j + .5f) * h / rows - edge) / unit
            if (depth <= 0f) continue
            val v = sqrt(depth) * 19f
            val twist = sample(u,v)
            val a = u + twist * .46f + 2f
            val b = v + sample(u + 18f, v) * .67f + 1f
            val cloud = twist + .7f * sample(2f*a,2f*b) + .48f * sample(5f*a,5f*b) +
                .34f * sample(11f*a,11f*b) + .25f * sample(24f*a,24f*b)
            val light = min(1f, depth * 36f) / (1f + 4f * depth)
            val alpha = (cloud * 211f * light).toInt().coerceIn(0, 160)
            pixels[j * cols + i] = Color.argb(alpha,169,220,255)
        }
    }
    return Bitmap.createBitmap(pixels, cols, rows, Bitmap.Config.ARGB_8888)
}
