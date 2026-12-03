package be.jellepauwels.wtracker.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpxParserTest {

    private fun parse(xml: String) = GpxParser.parse(xml.byteInputStream())

    @Test
    fun readsTrackWithNameAndHeights() {
        val gpx = parse(
            """<?xml version="1.0"?>
            <gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1">
              <metadata><name>GR 5 etappe 1</name></metadata>
              <trk><name>ignored</name><trkseg>
                <trkpt lat="50.1" lon="5.1"><ele>200.5</ele><name>pt</name></trkpt>
                <trkpt lat="50.2" lon="5.2"></trkpt>
              </trkseg><trkseg>
                <trkpt lat="50.3" lon="5.3"/><trkpt lat="50.4" lon="5.4"/>
              </trkseg></trk>
            </gpx>""",
        )
        assertEquals("GR 5 etappe 1", gpx.name)
        assertEquals(2, gpx.lines.size)
        assertEquals(200.5, gpx.lines[0][0].ele!!, 0.0)
        assertNull(gpx.lines[0][1].ele)
    }

    @Test
    fun readsRoutesAndGpx10WithoutNamespace() {
        val gpx = parse(
            """<gpx version="1.0"><rte><name>Lus</name>
              <rtept lat="51" lon="4"/><rtept lat="51.01" lon="4.01"/><rtept lat="51.02" lon="4.0"/>
            </rte><wpt lat="1" lon="1"><name>wp</name></wpt></gpx>""",
        )
        assertEquals("Lus", gpx.name)
        assertEquals(3, gpx.pointCount)
    }

    @Test(expected = GpxFormatException::class)
    fun rejectsOtherXml() {
        parse("<kml><Document/></kml>")
    }

    @Test(expected = GpxFormatException::class)
    fun rejectsGpxWithoutTrack() {
        parse("""<gpx><wpt lat="1" lon="1"/></gpx>""")
    }

    @Test
    fun progressAlongRoute() {
        // 0.01° latitude ≈ 1112 m, straight north.
        val points = RouteMath.points(listOf(listOf(GpxPoint(50.0, 5.0), GpxPoint(50.01, 5.0), GpxPoint(50.02, 5.0)))) { null }
        assertEquals(2224.0, points.last().distanceM, 5.0)
        val p = RouteMath.progress(points, 50.005, 5.0003)!!
        assertEquals(556.0, p.doneM, 5.0)
        assertEquals(1668.0, p.remainingM, 5.0)
        assertEquals(21.5, p.offRouteM, 2.0)
        assertTrue(p.onRoute)
    }

    @Test
    fun gapsBetweenLooseLinesDoNotCount() {
        // Two pieces 1112 m long each, 5 km apart: 2224 m walked, drawn as two parts.
        val points = RouteMath.points(
            listOf(
                listOf(GpxPoint(50.0, 5.0), GpxPoint(50.01, 5.0)),
                listOf(GpxPoint(50.06, 5.0), GpxPoint(50.07, 5.0)),
            ),
        ) { null }
        assertEquals(2224.0, points.last().distanceM, 5.0)
        assertEquals(2, RouteMath.parts(points).size)
        // Close to the second piece: progress is measured along that piece, not across the gap.
        val p = RouteMath.progress(points, 50.065, 5.0)!!
        assertEquals(1668.0, p.doneM, 5.0)
        assertTrue(p.onRoute)
    }

    @Test
    fun estimateAddsClimbing() {
        // 9 km at 4.5 km/h = 2 h, plus 300 m climbing = 30 min.
        assertEquals(150 * 60_000L, RouteMath.estimate(9000.0, 300.0))
    }
}
