package dev.vyu.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.HardwareRenderer
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RecordingCanvas
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.Typeface
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val SHADER_MARKER = "vyu-shaders-v3"

// On a cold install/update Android clears codeCacheDir, so the first Customize
// or Studio theme visit would otherwise compile several Skia/Mali GPU pipelines
// mid-animation. Exercise those exact pipelines once on a tiny 64x64 offscreen
// surface; warm launches return immediately after checking the marker file.
internal suspend fun warmShadersIfCold(context: Context, lens: Lens?) {
    if (Build.VERSION.SDK_INT < 29) return
    withContext(Dispatchers.Default) {
        runCatching {
            val marker = File(context.codeCacheDir, SHADER_MARKER)
            if (marker.exists()) return@runCatching
            warmHardwarePipelines(context, lens)
            marker.parentFile?.mkdirs()
            marker.createNewFile()
            Unit
        }
    }
}

@RequiresApi(29)
private fun warmHardwarePipelines(context: Context, lens: Lens?) {
    val reader = ImageReader.newInstance(
        64, 64, PixelFormat.RGBA_8888, 2,
        HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
    )
    val renderer = HardwareRenderer()
    val argb = createBitmap(24, 24)
    var alpha: Bitmap? = null
    val nodes = ArrayList<RenderNode>(7)
    try {
        val inter = runCatching { context.resources.getFont(R.font.inter) }.getOrNull() ?: Typeface.DEFAULT
        val weights = arrayOf(
            Typeface.create(inter, 400, false),
            Typeface.create(inter, 500, false),
            Typeface.create(inter, 600, false),
            Typeface.create(inter, 700, false)
        )
        val metrics = context.resources.displayMetrics
        val spScale = (metrics.density * context.resources.configuration.fontScale).coerceAtLeast(1f)

        argb.eraseColor(0xFF4A78C2.toInt())
        alpha = runCatching { argb.extractAlpha() }.getOrNull()
        renderer.setSurface(reader.surface)
        renderer.setLightSourceGeometry(32f, 0f, 400f, 100f)
        renderer.setLightSourceAlpha(0.1f, 0.1f)

        // Exact Customize sheet backing hierarchy: clipped elevated RoundRect parent
        // containing an Offscreen compositing RenderNode drawing Lens + tint + rim.
        val sheetBacking = RenderNode("warmup-sheet-backing").apply {
            setPosition(0, 0, 48, 48)
            setUseCompositingLayer(true, null)
        }.also(nodes::add)
        sheetBacking.beginRecording().also { c ->
            try {
                drawGlassBacking(c, 48f, 48f, 12f, lens)
            } finally {
                sheetBacking.endRecording()
            }
        }
        val sheetNode = RenderNode("warmup-sheet").apply {
            setPosition(8, 8, 56, 56)
            elevation = 16f
            clipToOutline = true
            setOutline(Outline().apply {
                setRoundRect(0, 0, 48, 48, 12f)
                this.alpha = 1f
            })
        }.also(nodes::add)
        sheetNode.beginRecording().also { c ->
            try {
                c.drawRenderNode(sheetBacking)
                recordWarmupPass(c, argb, alpha, weights, spScale)
            } finally {
                sheetNode.endRecording()
            }
        }

        // Exact Studio matte icon plate hierarchy (Himal/Echo rrect + Koi near-circle).
        val plateNode = buildPlateNode("warmup-plate", 4, 4, 24, 6f, argb, alpha).also(nodes::add)
        val discNode = buildPlateNode("warmup-disc", 32, 4, 24, 11.5f, argb, alpha).also(nodes::add)

        // Elevated CircleShape pill shadow node (Slider thumb shadow).
        val thumbNode = RenderNode("warmup-thumb").apply {
            setPosition(4, 36, 24, 52)
            elevation = 8f
            clipToOutline = true
            setOutline(Outline().apply {
                setRoundRect(0, 0, 20, 16, 8f)
                this.alpha = 1f
            })
        }.also(nodes::add)
        thumbNode.beginRecording().also { c ->
            try {
                c.drawColor(Color.WHITE)
                val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                }
                c.drawRoundRect(0f, 0f, 20f, 16f, 8f, 8f, border)
            } finally {
                thumbNode.endRecording()
            }
        }

        // ModulateAlpha compositing node (Home grid fade, dim overlay, backdrop crossfade).
        val fadeNode = RenderNode("warmup-fade").apply {
            setPosition(32, 32, 60, 60)
            setUseCompositingLayer(false, null)
            setHasOverlappingRendering(false)
            setAlpha(0.5f)
        }.also(nodes::add)
        fadeNode.beginRecording().also { c ->
            try {
                val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
                c.drawBitmap(argb, Rect(0, 0, argb.width, argb.height), Rect(0, 0, 28, 28), p)
                p.color = 0xCCFFFFFF.toInt()
                c.drawRoundRect(2f, 2f, 26f, 26f, 6f, 6f, p)
                p.typeface = weights[1]
                p.textSize = 12f * spScale
                c.drawText("Aa", 2f, 22f, p)
            } finally {
                fadeNode.endRecording()
            }
        }

        val root = RenderNode("warmup").apply { setPosition(0, 0, 64, 64) }.also(nodes::add)
        val canvas = root.beginRecording()
        try {
            canvas.enableZ()
            canvas.drawRenderNode(sheetNode)
            canvas.drawRenderNode(plateNode)
            canvas.drawRenderNode(discNode)
            canvas.drawRenderNode(thumbNode)
            canvas.disableZ()
            canvas.drawRenderNode(fadeNode)
            recordWarmupPass(canvas, argb, alpha, weights, spScale)
            if (Build.VERSION.SDK_INT >= 33 && lens != null) {
                lens.warmUp(canvas, 48f, 48f)
            }
        } finally {
            root.endRecording()
        }

        renderer.setContentRoot(root)
        renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        reader.acquireLatestImage()?.close()
    } finally {
        runCatching { renderer.setContentRoot(null) }
        runCatching { renderer.setSurface(null) }
        for (node in nodes.asReversed()) runCatching { node.discardDisplayList() }
        runCatching { renderer.destroy() }
        runCatching { reader.close() }
        argb.recycle()
        alpha?.recycle()
    }
}

@RequiresApi(29)
private fun buildPlateNode(
    name: String, left: Int, top: Int, size: Int, radius: Float, argb: Bitmap, alpha: Bitmap?
): RenderNode {
    val node = RenderNode(name).apply {
        setPosition(left, top, left + size, top + size)
        elevation = 2f
        clipToOutline = true
        setOutline(Outline().apply {
            setRoundRect(0, 0, size, size, radius)
            this.alpha = 1f
        })
    }
    val c = node.beginRecording()
    try {
        c.drawColor(0xFFDFEDFA.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val src = Rect(0, 0, argb.width, argb.height)
        val dst = Rect(0, 0, size, size)
        if (alpha != null) {
            paint.colorFilter = PorterDuffColorFilter(0xFF0B3174.toInt(), PorterDuff.Mode.SRC_IN)
            c.drawBitmap(alpha, src, dst, paint)
        }
        paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            0f, 0f, 0f, 0f, 11f,
            0f, 0f, 0f, 0f, 49f,
            0f, 0f, 0f, 0f, 116f,
            .22f * 2.2f, .67f * 2.2f, .11f * 2.2f, 0f, -120f
        )))
        c.drawBitmap(argb, src, dst, paint)
    } finally {
        node.endRecording()
    }
    return node
}

@RequiresApi(29)
private fun drawGlassBacking(canvas: RecordingCanvas, w: Float, h: Float, radius: Float, lens: Lens?) {
    if (Build.VERSION.SDK_INT >= 33 && lens != null) {
        lens.warmUp(canvas, w, h)
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = 0x9906163B.toInt()
    canvas.drawRect(0f, 0f, w, h, paint)
    paint.shader = LinearGradient(
        0f, 0f, 0f, h,
        intArrayOf(0x38FFFFFF, 0x16FFFFFF, 0x09FFFFFF, 0x27B4EBFF),
        floatArrayOf(0f, .18f, .65f, 1f),
        Shader.TileMode.CLAMP
    )
    canvas.drawRect(0f, 0f, w, h, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1.5f
    paint.shader = LinearGradient(
        0f, 0f, w, h,
        intArrayOf(0xEDFFFFFF.toInt(), 0x73FFFFFF, 0x1FFFFFFF, 0x7AFFFFFF, 0xB8FFFFFF.toInt()),
        floatArrayOf(0f, .27f, .57f, .87f, 1f),
        Shader.TileMode.CLAMP
    )
    canvas.drawRoundRect(0f, 0f, w, h, radius, radius, paint)
}

@RequiresApi(29)
private fun recordWarmupPass(
    canvas: RecordingCanvas, argb: Bitmap, alpha: Bitmap?,
    weights: Array<Typeface>, spScale: Float
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val src = Rect(0, 0, argb.width, argb.height)
    val dst = Rect(0, 0, 20, 20)

    // 1. ColorMatrixColorFilter pipelines (Dark, Clear, luminance-alpha Tinted).
    val darkMatrix = FloatArray(20).apply {
        for (i in 0..2) {
            this[5 * i + i] = .86f
            for (k in 0..2) this[5 * i + k] -= .17f
            this[5 * i + 4] = 14f
        }
        this[18] = 1f
    }
    paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(darkMatrix))
    canvas.drawBitmap(argb, src, dst, paint)

    val clearMatrix = FloatArray(20).apply {
        for (i in 0..2) {
            this[5 * i] = .22f; this[5 * i + 1] = .67f; this[5 * i + 2] = .11f
            this[5 * i + 4] = 30f
        }
        this[18] = .82f
    }
    paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(clearMatrix))
    canvas.drawBitmap(argb, src, Rect(20, 0, 40, 20), paint)

    val tintedAlphaMatrix = floatArrayOf(
        0f, 0f, 0f, 0f, 255f,
        0f, 0f, 0f, 0f, 212f,
        0f, 0f, 0f, 0f, 153f,
        .22f * 2.2f, .67f * 2.2f, .11f * 2.2f, 0f, -120f
    )
    paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(tintedAlphaMatrix))
    canvas.drawBitmap(argb, src, Rect(40, 0, 60, 20), paint)

    // 2. Monochrome ALPHA_8 SRC_IN tint pipeline.
    if (alpha != null) {
        paint.colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(alpha, src, Rect(0, 20, 20, 40), paint)
    }
    paint.colorFilter = null

    // 3. Cubic-Bezier squircle clip path + stroked LinearGradient (Clear/Default icon rims).
    val squircle = Path().apply {
        val w = 24f; val h = 24f
        moveTo(w * .5f, 0f)
        cubicTo(w * .94f, 0f, w, h * .06f, w, h * .5f)
        cubicTo(w, h * .94f, w * .94f, h, w * .5f, h)
        cubicTo(w * .06f, h, 0f, h * .94f, 0f, h * .5f)
        cubicTo(0f, h * .06f, w * .06f, 0f, w * .5f, 0f)
        close()
    }
    canvas.withClip(squircle) {
        drawBitmap(argb, src, Rect(0, 0, 24, 24), paint)
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            0f, 0f, 24f, 24f,
            intArrayOf(0x85FFFFFF.toInt(), 0x14FFFFFF, 0x00FFFFFF, 0x47FFFFFF),
            floatArrayOf(0f, .28f, .65f, 1f),
            Shader.TileMode.CLAMP
        )
        drawRect(0f, 0f, 24f, 24f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.shader = LinearGradient(
            0f, 0f, 24f, 24f,
            intArrayOf(0xF2FFFFFF.toInt(), 0x1FFFFFFF, 0x0AFFFFFF, 0xD1FFFFFF.toInt()),
            floatArrayOf(0f, .42f, .66f, 1f),
            Shader.TileMode.CLAMP
        )
        drawPath(squircle, paint)
    }

    // 4. Rounded-rect clipped bitmap + border (ThemeCard preview pipeline).
    val cardRect = RectF(20f, 20f, 44f, 52f)
    val cardPath = Path().apply { addRoundRect(cardRect, 8f, 8f, Path.Direction.CW) }
    paint.shader = null
    canvas.withClip(cardPath) {
        drawBitmap(argb, src, Rect(20, 20, 44, 52), paint)
    }
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2f
    paint.color = 0xFFFF9556.toInt()
    canvas.drawRoundRect(cardRect, 8f, 8f, paint)

    // 5. Stroked Eye path, Tick round-cap lines, Slider circle + rainbow 7-stop gradient, text.
    val eye = Path().apply {
        val w = 18f; val h = 14f
        moveTo(.04f * w, h / 2f)
        cubicTo(.28f * w, -.19f * h, .72f * w, -.19f * h, .96f * w, h / 2f)
        cubicTo(.72f * w, 1.19f * h, .28f * w, 1.19f * h, .04f * w, h / 2f)
        close()
    }
    paint.color = Color.WHITE
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2f
    paint.strokeCap = Paint.Cap.ROUND
    canvas.drawPath(eye, paint)
    canvas.drawLine(46f, 24f, 50f, 28f, paint)
    canvas.drawLine(50f, 28f, 56f, 20f, paint)
    canvas.drawCircle(52f, 38f, 6f, paint)
    paint.style = Paint.Style.FILL
    canvas.drawCircle(52f, 38f, 5f, paint)

    val rainbow = IntArray(7) { i -> Color.HSVToColor(floatArrayOf(i * 60f, .78f, 1f)) }
    paint.shader = LinearGradient(0f, 54f, 64f, 54f, rainbow, null, Shader.TileMode.CLAMP)
    canvas.drawRoundRect(0f, 54f, 64f, 62f, 4f, 4f, paint)
    paint.shader = null

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = Color.WHITE
    }
    val sample = "AaBbCcDdEe0123456789%·✓"
    val sizes = floatArrayOf(12f, 13f, 14f, 15f, 17f)
    for (weight in weights) {
        textPaint.typeface = weight
        for (sp in sizes) {
            textPaint.textSize = sp * spScale
            canvas.drawText(sample, 2f, 52f, textPaint)
        }
        textPaint.textSize = 14f * spScale
        canvas.drawText("0123456789%·✓", 2f, 36f, textPaint)
    }
}
