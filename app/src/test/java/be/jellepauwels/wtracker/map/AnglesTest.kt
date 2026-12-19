package be.jellepauwels.wtracker.map

import org.junit.Assert.assertEquals
import org.junit.Test

class AnglesTest {

    @Test
    fun delta_takesShortestWayAroundNorth() {
        assertEquals(2f, Angles.delta(359f, 1f), 0.001f)
        assertEquals(-2f, Angles.delta(1f, 359f), 0.001f)
        assertEquals(90f, Angles.delta(270f, 0f), 0.001f)
        assertEquals(-90f, Angles.delta(0f, 270f), 0.001f)
        assertEquals(180f, Angles.delta(0f, 180f), 0.001f)
        assertEquals(180f, Angles.delta(180f, 0f), 0.001f)
    }

    @Test
    fun normalize_alwaysInZeroTo360() {
        assertEquals(0f, Angles.normalize(0f), 0.001f)
        assertEquals(0f, Angles.normalize(360f), 0.001f)
        assertEquals(350f, Angles.normalize(-10f), 0.001f)
        assertEquals(5f, Angles.normalize(725f), 0.001f)
    }

    @Test
    fun approach_wrapsSmoothlyAndAcceleratesOnBigTurns() {
        // Big turn (>= 60°) uses the fast factor directly.
        assertEquals(90f, Angles.approach(0f, 180f, slow = 0.1f, fast = 0.5f), 0.001f)
        // Small turn across north stays near 0° instead of spinning backwards.
        val stepped = Angles.approach(358f, 2f, slow = 0.25f, fast = 0.8f)
        assertEquals(true, stepped > 358f || stepped < 2f)
    }
}
