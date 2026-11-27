package moe.okay.cosmd.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressiveSpringTest {

    @Test
    fun fastSpatialSpringOvershootsAndSettles() {
        val spec = M3ExpressiveTokens.SPRING_FAST_SPATIAL
        var value = 0f
        var velocity = 0f
        var maxObserved = 0f
        var settled = false

        repeat(120) {
            val next = ExpressiveSpringPhysics.stepSpring(
                value = value,
                velocity = velocity,
                target = 100f,
                dampingRatio = spec.dampingRatio,
                stiffness = spec.stiffness,
                dtSeconds = 1f / 60f
            )
            value = next.value
            velocity = next.velocity
            if (value > maxObserved) maxObserved = value
            if (next.settled) {
                settled = true
                return@repeat
            }
        }

        assertTrue("Expected spatial spring to overshoot target 100, max=$maxObserved", maxObserved > 100.5f)
        assertTrue("Expected spatial spring to settle within 2s", settled)
        assertEquals(100f, value, 0.1f)
    }

    @Test
    fun effectsSpringNeverOvershoots() {
        val spec = M3ExpressiveTokens.SPRING_DEFAULT_EFFECTS
        var value = 0f
        var velocity = 0f
        var settled = false

        repeat(120) {
            val next = ExpressiveSpringPhysics.stepSpring(
                value = value,
                velocity = velocity,
                target = 100f,
                dampingRatio = spec.dampingRatio,
                stiffness = spec.stiffness,
                dtSeconds = 1f / 60f
            )
            value = next.value
            velocity = next.velocity
            assertTrue("Effects spring must never overshoot target 100: $value", value <= 100.001f)
            if (next.settled) {
                settled = true
                return@repeat
            }
        }

        assertTrue("Expected effects spring to settle within 2s", settled)
        assertEquals(100f, value, 0.1f)
    }

    @Test
    fun nestedOpticalRadiusCalculatesCorrectly() {
        assertEquals(20f, M3ExpressiveTokens.nestedRadius(28f, 8f), 0.001f)
        assertEquals(0f, M3ExpressiveTokens.nestedRadius(8f, 16f), 0.001f)
    }
}
