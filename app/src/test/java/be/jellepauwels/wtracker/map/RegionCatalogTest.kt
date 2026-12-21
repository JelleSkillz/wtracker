package be.jellepauwels.wtracker.map

import org.junit.Assert.assertEquals
import org.junit.Test

class RegionCatalogTest {

    @Test
    fun localNameKeepsPrefixedAndExpandsLegacyShortNames() {
        val prefixed = CatalogFile("basemap-belgium-antwerp.pmtiles", 100L, "abc")
        assertEquals("basemap-belgium-antwerp.pmtiles", prefixed.localName("belgium-antwerp"))

        val legacyMap = CatalogFile("basemap.pmtiles", 100L, "abc")
        assertEquals("basemap-belgium-antwerp.pmtiles", legacyMap.localName("belgium-antwerp"))

        val legacySearch = CatalogFile("search.db", 100L, "abc")
        assertEquals("search-belgium-antwerp.db", legacySearch.localName("belgium-antwerp"))
    }

    @Test
    fun downloadUrlUsesExplicitUrlOrBaseUrl() {
        val base = "https://github.com/JelleSkillz/wtracker/releases/download/maps-v2/"
        val implicit = CatalogFile("basemap-be.pmtiles", 10L, "aa")
        assertEquals(
            "https://github.com/JelleSkillz/wtracker/releases/download/maps-v2/basemap-be.pmtiles",
            implicit.downloadUrl(base),
        )
        val explicit = CatalogFile("basemap-be.pmtiles", 10L, "aa", url = "https://example.com/custom.pmtiles")
        assertEquals("https://example.com/custom.pmtiles", explicit.downloadUrl(base))
    }

    @Test
    fun regionStatusReflectsInstallAndVersion() {
        val region = CatalogRegion(
            id = "belgium-antwerp",
            country = "Belgium",
            nameNl = "Antwerpen",
            nameEn = "Antwerp",
            bbox = doubleArrayOf(4.1, 50.9, 5.2, 51.5),
            size = 123_000L,
            files = emptyList(),
        )
        assertEquals(RegionStatus.NotInstalled, regionStatus(region, "20261221", null))
        assertEquals(
            RegionStatus.Installed,
            regionStatus(region, "20261221", InstalledRegion("belgium-antwerp", "20261221", listOf("a"), 123_000L)),
        )
        assertEquals(
            RegionStatus.UpdateAvailable,
            regionStatus(region, "20261221", InstalledRegion("belgium-antwerp", "20261101", listOf("a"), 120_000L)),
        )
        assertEquals("Antwerpen", region.displayName("nl-BE"))
        assertEquals("Antwerp", region.displayName("en-GB"))
    }

    @Test
    fun matchCatalogRegionsPreservesOrderDeduplicatesAndSkipsUnknown() {
        val antwerp = CatalogRegion("belgium-antwerp", "Belgium", "Antwerpen", "Antwerp", doubleArrayOf(), 100L, emptyList())
        val liege = CatalogRegion("belgium-liege", "Belgium", "Luik", "Liège", doubleArrayOf(), 200L, emptyList())
        val catalog = MapCatalog("20261221", listOf(antwerp, liege))

        val matched = be.jellepauwels.wtracker.route.RouteCoverage.matchCatalogRegions(
            listOf("belgium-liege", "unknown-region", "belgium-antwerp", "belgium-liege"),
            catalog,
        )
        assertEquals(listOf(liege, antwerp), matched)
    }
}
