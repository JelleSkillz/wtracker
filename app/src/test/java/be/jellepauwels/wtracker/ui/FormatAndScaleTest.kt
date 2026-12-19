package be.jellepauwels.wtracker.ui

import be.jellepauwels.wtracker.recording.LatLon
import be.jellepauwels.wtracker.ui.map.roundDistance
import be.jellepauwels.wtracker.ui.map.trackGeoJson
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatAndScaleTest {

    @Test
    fun formatDuration_formatsMinutesHoursAndClampsNegative() {
        assertEquals("0:00", formatDuration(-5_000))
        assertEquals("0:00", formatDuration(0))
        assertEquals("5:09", formatDuration(309_000))
        assertEquals("1:05:09", formatDuration(3_909_000))
    }

    @Test
    fun roundDistance_picks1_2_or_5Steps() {
        assertEquals(10.0, roundDistance(15.0), 0.001)
        assertEquals(20.0, roundDistance(20.0), 0.001)
        assertEquals(20.0, roundDistance(49.0), 0.001)
        assertEquals(50.0, roundDistance(50.0), 0.001)
        assertEquals(500.0, roundDistance(999.0), 0.001)
        assertEquals(1000.0, roundDistance(1000.0), 0.001)
        assertEquals(2000.0, roundDistance(3500.0), 0.001)
    }

    @Test
    fun trackGeoJson_skipsSinglePointsAndFormatsMultipleSegments() {
        val empty = trackGeoJson(listOf(listOf(LatLon(50.0, 4.0))))
        assertEquals(
            """{"type":"Feature","properties":{},"geometry":{"type":"MultiLineString","coordinates":[]}}""",
            empty,
        )

        val multi = trackGeoJson(
            listOf(
                listOf(LatLon(50.0, 4.0), LatLon(50.1, 4.1)),
                listOf(LatLon(51.0, 5.0)),
                listOf(LatLon(52.0, 6.0), LatLon(52.1, 6.1)),
            ),
        )
        assertEquals(
            """{"type":"Feature","properties":{},"geometry":{"type":"MultiLineString","coordinates":[[[4.0,50.0],[4.1,50.1]],[[6.0,52.0],[6.1,52.1]]]}}""",
            multi,
        )
    }
}
