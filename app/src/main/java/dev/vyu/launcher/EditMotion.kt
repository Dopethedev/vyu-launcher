package dev.vyu.launcher

import kotlin.math.PI
import kotlin.math.sin

// Stagger neighboring rows by up to 67 ms. A smooth envelope brings
// every icon back to rest, including when animator scale is zero.
internal fun editRotation(row:Int,phase:Float):Float {
    val t=((phase-(row*3%5)*.03f)/.88f).coerceIn(0f,1f)
    if(t==0f || t==1f) return 0f
    val amplitude=if(row%2==0) 1.5f else -1.5f
    return amplitude*(sin(PI*t)*sin(4*PI*t)).toFloat()
}
