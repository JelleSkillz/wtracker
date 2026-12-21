package be.jellepauwels.wtracker.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchIndexTest {

    private fun hit(id: Long, name: String, kind: String, lat: Double, lon: Double) = SearchResult(
        id = id,
        name = name,
        kind = kind,
        lat = lat,
        lon = lon,
        bbox = null,
        ref = null,
        near = null,
        ele = null,
        municipality = null,
        province = null,
        distanceM = null,
    )

    @Test
    fun normalizeStripsAccentsAndLowercases() {
        assertEquals("liege", SearchIndex.normalize("Liège"))
        assertEquals("kesterheide", SearchIndex.normalize("Kesterheide"))
    }

    @Test
    fun deduplicateCollapsesSamePlaceAcrossRegionalIndexes() {
        val first = hit(1L, "Maastricht", "city", 50.8514, 5.6910)
        val duplicate = hit(2L, "Maastricht", "city", 50.8516, 5.6912)
        val kept = SearchIndex.deduplicateResults(listOf(first, duplicate))
        assertEquals(listOf(first), kept)
    }

    @Test
    fun deduplicateKeepsDistinctPlacesWithSameName() {
        val be = hit(1L, "Kalmthout", "village", 51.383, 4.476)
        val elsewhere = hit(2L, "Kalmthout", "village", 50.900, 4.900)
        val kept = SearchIndex.deduplicateResults(listOf(be, elsewhere))
        assertEquals(listOf(be, elsewhere), kept)
    }

    @Test
    fun deduplicateKeepsDifferentKindsAtSameLocation() {
        val place = hit(1L, "Hoge Kempen", "park", 50.97, 5.65)
        val route = hit(2L, "Hoge Kempen", "route", 50.97, 5.65)
        val kept = SearchIndex.deduplicateResults(listOf(place, route))
        assertEquals(listOf(place, route), kept)
    }
}
