package be.jellepauwels.wtracker.route

import org.junit.Assert.assertEquals
import org.junit.Test

class RouteNameTest {
    @Test
    fun removesGpxDownloadPrefix() {
        assertEquals("Kasteel Ravenhof", RouteRepository.cleanName("GPX Download: Kasteel Ravenhof"))
        assertEquals("GR 129", RouteRepository.cleanName("GR 129"))
        assertEquals("GPX Download:", RouteRepository.cleanName("GPX Download:"))
    }
}
