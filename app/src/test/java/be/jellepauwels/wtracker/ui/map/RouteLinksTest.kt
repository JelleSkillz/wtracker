package be.jellepauwels.wtracker.ui.map

import org.junit.Assert.assertEquals
import org.junit.Test

class RouteLinksTest {
    @Test
    fun linksInOrder() {
        val r = RouteInfo("GR 5A", null, "nwn", "13658", "https://www.groteroutepaden.be/x", "nl:GR 5A")
        assertEquals(
            listOf(LinkKind.Website, LinkKind.Wikipedia, LinkKind.WaymarkedTrails),
            r.links().map { it.first },
        )
        assertEquals("https://hiking.waymarkedtrails.org/#route?id=13658", r.links().last().second)
    }

    @Test
    fun wikipediaTag() {
        assertEquals("https://en.wikipedia.org/wiki/GR_12", wikipediaUrl("en:GR 12"))
        assertEquals(null, wikipediaUrl("GR 12"))
    }
}
