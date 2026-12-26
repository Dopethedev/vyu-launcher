package dev.vyu.launcher

// Use the panel's actual mode value (e.g. 119.88), without changing resolution.
internal fun motionRate(width:Int, height:Int, modes:List<Triple<Int,Int,Float>>): Float =
    modes.asSequence().filter { (w,h,hz) ->
        w==width && h==height && hz>60.5f && hz<=120.5f
    }.maxOfOrNull { it.third } ?: 0f

// Changing Window attributes can force a relayout on the touch-down frame.
// Respect displays that already meet (or exceed) the requested cadence.
internal fun needsMotionVote(current:Float, target:Float) =
    target>0f && current+.5f<target
