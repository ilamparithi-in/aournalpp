package dev.ilamparithi.aournalpp.ui.animation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SpringOverscrollMathTest {

    @Test
    fun applyResistance_isSymmetricBoundedAndZeroAtOrigin() {
        assertEquals(0f, SpringOverscrollMath.applyResistance(0f), 0.0001f)

        val positive = SpringOverscrollMath.applyResistance(200f)
        val negative = SpringOverscrollMath.applyResistance(-200f)
        assertEquals(-positive, negative, 0.0001f)
        assertTrue(positive > 0f)
        assertTrue(positive < SpringOverscrollMath.MAX_OFFSET_PX)

        // Asymptotically bounded even for extreme drag distances
        val extreme = SpringOverscrollMath.applyResistance(50000f)
        assertTrue(extreme <= SpringOverscrollMath.MAX_OFFSET_PX)
        assertTrue(extreme > SpringOverscrollMath.MAX_OFFSET_PX * 0.99f)
    }

    @Test
    fun velocityToImpulsePx_preservesDirectionAndCapsExtremeFling() {
        assertEquals(0f, SpringOverscrollMath.velocityToImpulsePx(0f), 0.0001f)

        val downKick = SpringOverscrollMath.velocityToImpulsePx(2400f)
        val upKick = SpringOverscrollMath.velocityToImpulsePx(-2400f)
        assertTrue(downKick > 0f)
        assertEquals(-downKick, upKick, 0.0001f)

        val capped = SpringOverscrollMath.velocityToImpulsePx(100000f)
        assertEquals(SpringOverscrollMath.MAX_VELOCITY_IMPULSE, abs(capped), 0.0001f)
    }
}
