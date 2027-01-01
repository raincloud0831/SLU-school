package com.slu.campus

import com.slu.campus.ui.components.EdgePhysics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgePhysicsTest {
    @Test
    fun pullIsSymmetricBoundedAndGetsHarder() {
        val positions = (0..100).map { EdgePhysics.offset(it * 25f, 100f) }
        val steps = positions.zipWithNext { a, b -> b - a }
        assertEquals(0f, positions.first(), 0f)
        assertTrue(steps.all { it > 0f })
        assertTrue(steps.zipWithNext().all { (a, b) -> a > b })
        assertTrue(positions.last() < 100f)
        assertEquals(-positions[5], EdgePhysics.offset(-125f, 100f), 0.001f)
    }

    @Test
    fun interruptedSpringCanBeTakenOverAtItsDisplayedPosition() {
        for (y in listOf(-80f, -12f, 0f, 12f, 80f)) {
            assertEquals(y, EdgePhysics.offset(EdgePhysics.pull(y, 100f), 100f), 0.001f)
        }
    }

    @Test
    fun impactScalesWithRemainingVelocityAndHeadroom() {
        val small = EdgePhysics.impact(600f, 0f, 100f)
        val large = EdgePhysics.impact(8000f, 0f, 100f)
        assertEquals(0f, EdgePhysics.impact(0f, 0f, 100f), 0f)
        assertTrue(small > 0 && large > small)
        assertTrue(large < 2100f)
        assertEquals(-large, EdgePhysics.impact(-8000f, 0f, 100f), 0.001f)
        assertTrue(EdgePhysics.impact(8000f, 90f, 100f) < small)
        assertEquals(large * 3f, EdgePhysics.impact(24000f, 0f, 300f), 0.01f)
    }
}
