package dev.vyu.launcher

import org.junit.Test
import org.junit.Assert.assertEquals

class MotionRateTest {
    private fun choose(vararg rates:Float)=motionRate(1080,2400,rates.map { Triple(1080,2400,it) })
    @Test fun dotsStayInsideTheWindowAcrossLongAndShortLayouts() {
        for (total in listOf(2, 5, 9, 10, 32, 500)) {
            val count = minOf(total, 9)
            assertEquals(0f, activeDot(-.1f, total, count), 0f)
            assertEquals(count-1f, activeDot(total-.9f, total, count), .001f)
            var last = 0f
            for (step in 0..(total-1)*4) {
                val active = activeDot(step*.25f, total, count)
                assertEquals(true, active in last..(count-1f))
                assertEquals(true, active-last<=.25f)
                last=active
            }
        }
        assertEquals(.5f,activeDot(.5f,2,2),0f)
        assertEquals(4f,activeDot(14.5f,30,9),0f)
        assertEquals(7.75f,activeDot(28.75f,30,9),0f)
    }

    @Test fun panelRates() {
        assertEquals(90f,choose(60f,90f),0f)
        assertEquals(120f,choose(120f,90f,60f,144f),0f)
        assertEquals(119.88f,choose(59.94f,119.88f),0f)
    }
    @Test fun voteOnlyWhenTheDisplayNeedsIt() {
        assertEquals(true,needsMotionVote(60f,90f))
        assertEquals(true,needsMotionVote(90f,120f))
        assertEquals(false,needsMotionVote(90f,90f))
        assertEquals(false,needsMotionVote(119.88f,120f))
        assertEquals(false,needsMotionVote(144f,120f))
        assertEquals(false,needsMotionVote(60f,0f))
    }
    @Test fun leaveUnsupportedDisplaysAlone() {
        assertEquals(0f,choose(60f),0f)
        assertEquals(0f,choose(),0f)
        assertEquals(90f,motionRate(1080,2400,listOf(Triple(720,1600,120f),Triple(1080,2400,90f))),0f)
    }
}
