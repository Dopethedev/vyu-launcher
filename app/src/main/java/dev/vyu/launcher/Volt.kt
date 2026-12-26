package dev.vyu.launcher

import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.toColorInt
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader

// Curved graphite fins. Everything, including the linework, is baked once.
// Normalized coordinates keep the lit bands in view at any aspect ratio.
internal fun volt(canvas: Canvas) = with(canvas) {
    save()
    scale(width / 420f, height / 880f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    val clamp = Shader.TileMode.CLAMP
    fun colors(vararg stops: String) = stops.map { ("#$it").toColorInt() }.toIntArray()
    fun glow(x: Float,y: Float,r: Float,color: Int) {
        paint.shader=RadialGradient(x,y,r,color,color and 0xffffff,clamp)
        drawCircle(x,y,r,paint)
    }
    paint.shader=LinearGradient(0f,0f,136f,660f,colors("0B0D0C","202521","0B0E0D"),null,clamp)
    drawRect(0f,0f,420f,880f,paint)
    glow(304f,392f,345f,0x393C542A)
    fun fin(left:Float, right:Float, bend:Float, light:Float, body:IntArray, edge:IntArray,
            grooves:Int=0, thickness:Float=1.3f) {
        // Flatten each end of the curve so the center catches the steepest highlight.
        val curve=Path().apply {
            moveTo(-28f,left)
            cubicTo(112f,left-24f,108f+bend,right+44f,460f,right)
        }
        val face=Path(curve).apply { lineTo(460f,970f); lineTo(-28f,970f); close() }
        paint.shader=LinearGradient(86f,right,185f,left+80f,body,null,clamp)
        drawPath(face,paint)
        save()
        clipPath(face)
        if(light>0f) glow(365f,right+50f,276f,Color.argb((light*255).toInt(),180,230,56))
        paint.style=Paint.Style.STROKE
        paint.strokeWidth=.65f
        paint.shader=LinearGradient(20f,left,395f,right,colors("00CDD3BD","38EBF2D7","04E6FECD"),null,clamp)
        save()
        repeat(grooves) {
            translate(2.5f,4.0f+it*.18f)
            drawPath(curve,paint)
        }
        restore()
        restore()
        paint.shader=LinearGradient(14f,left,420f,right,edge,null,clamp)
        paint.strokeWidth=thickness
        drawPath(curve,paint)
        paint.style=Paint.Style.FILL
    }
    val steel=colors("191C1A","6D746D","95988C","1F2724")
    val glint=colors("20271F","91B433","E1FF68","ADDC19","445719")
    fin(522f,155f,40f,0f,colors("303533","171C19","090B0A"),colors("202423","3E4741","202421"),16,.8f)
    fin(634f,285f,94f,0f,colors("454B46","141814","0B0D0C"),steel,8)
    fin(683f,378f,32f,.20f,colors("0B100D","30392C","151F0C","0F110E"),glint,0,2f)
    fin(737f,398f,65f,0f,colors("5B750B","C2EE27","DBFF56","466008","121610"),glint,0,1f)
    fin(741f,477f,8f,0f,colors("252A22","0C100C","282D25","080A09"),colors("3B4B15","0E100D","3B480C"),23,2f)
    fin(865f,562f,54f,0f,colors("5C6259","1D211D","090C0A","161A15"),steel,0)
    fin(873f,613f,94f,0f,colors("262C22","11150F","080A09"),colors("23271F","4A5145","2B3623"),12)
    fin(942f,714f,4f,.12f,colors("111509","363F1C","0C0F0A"),glint,0,2.4f)
    fin(948f,734f,7f,0f,colors("333B2F","11140F","32382C"),steel,0)
    restore()
}
