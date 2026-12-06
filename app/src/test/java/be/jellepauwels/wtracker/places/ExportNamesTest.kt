package be.jellepauwels.wtracker.places

import org.junit.Assert.assertEquals
import org.junit.Test

class ExportNamesTest {
    @Test
    fun safeNames() {
        assertEquals("a_b_c", ExportNames.safe("a/b:c"))
        assertEquals("kapel", ExportNames.safe(" kapel. "))
        assertEquals("_", ExportNames.safe("   "))
    }

    @Test
    fun sameNamesGetTheirId() {
        val names = ExportNames.fileNames(mapOf(
            1L to ("2026-12-06" to "Kapel"),
            2L to ("2026-12-06" to "Kapel"),
            3L to ("2026-12-06" to ""),
        ))
        assertEquals("2026-12-06 Kapel (1).jpg", names[1])
        assertEquals("2026-12-06 Kapel (2).jpg", names[2])
        assertEquals("2026-12-06.jpg", names[3])
    }
}
