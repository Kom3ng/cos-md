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

    @Test
    fun segmentedListCardRadiiFollowPositionAndActiveState() {
        val top = M3ExpressiveTokens.segmentedCardRadiiDp(positionInGroup = 1, isActive = false)
        assertEquals(20f, top[0], 0.001f)
        assertEquals(4f, top[1], 0.001f)

        val mid = M3ExpressiveTokens.segmentedCardRadiiDp(positionInGroup = 2, isActive = false)
        assertEquals(4f, mid[0], 0.001f)
        assertEquals(4f, mid[1], 0.001f)

        val bottom = M3ExpressiveTokens.segmentedCardRadiiDp(positionInGroup = 3, isActive = false)
        assertEquals(4f, bottom[0], 0.001f)
        assertEquals(20f, bottom[1], 0.001f)

        val single = M3ExpressiveTokens.segmentedCardRadiiDp(positionInGroup = 4, isActive = false)
        assertEquals(20f, single[0], 0.001f)
        assertEquals(20f, single[1], 0.001f)

        val activeTop = M3ExpressiveTokens.segmentedCardRadiiDp(positionInGroup = 1, isActive = true)
        assertEquals(28f, activeTop[0], 0.001f)
        assertEquals(28f, activeTop[1], 0.001f)
    }
}
