package be.jellepauwels.wtracker.export

import be.jellepauwels.wtracker.data.Hike
import be.jellepauwels.wtracker.data.PointFlag
import be.jellepauwels.wtracker.data.TrackPoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpxExportTest {

    @Test
    fun toGpx_escapesXmlSplitsSegmentsAndFiltersValidPoints() {
        val hike = Hike(id = 1, name = """A & B <"Trail"> '1'""", startTime = 1_700_000_000_000L)
        val points = listOf(
            TrackPoint(hikeId = 1, time = 1_700_000_001_000L, lat = 50.5, lon = 5.5, altitude = 357.0, elevation = 312.46, accuracy = 4f, speed = 1.2f, flag = PointFlag.Valid, segment = 0),
            TrackPoint(hikeId = 1, time = 1_700_000_002_000L, lat = 50.6, lon = 5.6, altitude = null, accuracy = 50f, speed = 1.2f, flag = PointFlag.Outlier, segment = 0),
            TrackPoint(hikeId = 1, time = 1_700_000_003_000L, lat = 50.7, lon = 5.7, altitude = null, accuracy = 4f, speed = 20f, flag = PointFlag.Vehicle, segment = 0),
            TrackPoint(hikeId = 1, time = 1_700_000_010_000L, lat = 0.00001, lon = -0.00002, altitude = null, accuracy = 5f, speed = 1.3f, flag = PointFlag.Valid, segment = 2),
        )

        val gpx = GpxExport.toGpx(hike, points, creator = "wtracker <dev>")

        assertTrue(gpx.contains("""creator="wtracker &lt;dev&gt;""""))
        assertTrue(gpx.contains("<name>A &amp; B &lt;&quot;Trail&quot;&gt; &apos;1&apos;</name>"))
        assertTrue(gpx.contains("""<trkpt lat="50.5000000" lon="5.5000000"><ele>312.5</ele>"""))
        // Near-zero coordinates must not use scientific notation (1.0E-5 is invalid GPX xsd:decimal).
        assertTrue(gpx.contains("""<trkpt lat="0.0000100" lon="-0.0000200"><time>"""))
        assertFalse(gpx.contains("50.6"))
        assertFalse(gpx.contains("50.7"))
        assertTrue(gpx.split("<trkseg>").size == 3) // 2 segments
    }
}
