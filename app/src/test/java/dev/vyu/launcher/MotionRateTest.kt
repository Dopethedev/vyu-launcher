package dev.vyu.launcher

import org.junit.Test
import org.junit.Assert.assertEquals

class MotionRateTest {
    private fun choose(vararg rates:Float)=motionRate(1080,2400,rates.map { Triple(1080,2400,it) })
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
