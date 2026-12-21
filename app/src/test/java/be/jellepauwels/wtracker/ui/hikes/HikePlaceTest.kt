package be.jellepauwels.wtracker.ui.hikes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HikePlaceTest {

    private val nlLoop: (String) -> String = { "Lus $it" }

    @Test
    fun differentMunicipalitiesShowArrow() {
        assertEquals(
            "Brasschaat → Kapellen",
            formatHikePlace("Brasschaat", "Kapellen", isLoop = false, loopLabel = nlLoop),
        )
    }

    @Test
    fun sameMunicipalityAndLoopShowsLoopLabel() {
        assertEquals(
            "Lus Brasschaat",
            formatHikePlace("Brasschaat", "Brasschaat", isLoop = true, loopLabel = nlLoop),
        )
    }

    @Test
    fun sameMunicipalityWithoutLoopShowsSingleName() {
        assertEquals(
            "Brasschaat",
            formatHikePlace("Brasschaat", "Brasschaat", isLoop = false, loopLabel = nlLoop),
        )
    }

    @Test
    fun onlyOneKnownShowsThatMunicipality() {
        assertEquals("Brasschaat", formatHikePlace("Brasschaat", null, isLoop = false, loopLabel = nlLoop))
        assertEquals("Kapellen", formatHikePlace(null, "Kapellen", isLoop = false, loopLabel = nlLoop))
    }

    @Test
    fun neitherKnownReturnsNull() {
        assertNull(formatHikePlace(null, null, isLoop = false, loopLabel = nlLoop))
        assertNull(formatHikePlace("", "  ", isLoop = true, loopLabel = nlLoop))
    }
}
