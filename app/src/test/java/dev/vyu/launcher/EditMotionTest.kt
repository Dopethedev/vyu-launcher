package dev.vyu.launcher

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class EditMotionTest {
    @Test fun staggeredCueStaysSmallAndSettlesExactly() {
        for (row in 0..5) {
            for (phase in listOf(-1f,0f,1f,2f)) {
                assertEquals(0f,editRotation(row,phase),0f)
            }
            val samples=(0..100).map { editRotation(row,it/100f) }
            assertTrue(samples.all { abs(it)<=1.5f })
            assertTrue(samples.min() < -.9f && samples.max() > .9f)
        }
        assertNotEquals(editRotation(0,.06f),editRotation(1,.06f))
    }
}
