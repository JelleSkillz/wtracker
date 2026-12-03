package be.jellepauwels.wtracker.route

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import javax.xml.parsers.SAXParserFactory

/** One point of an imported route. [ele] is the height from the file, if any (m). */
data class GpxPoint(val lat: Double, val lon: Double, val ele: Double? = null)

/** What a GPX file contains: a name and one or more lines (tracks, track segments or routes). */
data class GpxContent(val name: String?, val lines: List<List<GpxPoint>>) {
    val pointCount get() = lines.sumOf { it.size }
}

class GpxFormatException(message: String) : Exception(message)

/**
 * Reads GPX 1.0 and 1.1: every track segment (trkseg) and every route (rte) becomes a line.
 * Waypoints (wpt) are skipped. Namespaces are ignored, so files from any app work.
 */
object GpxParser {

    fun parse(input: InputStream): GpxContent {
        val handler = Handler()
        try {
            SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().parse(input, handler)
        } catch (e: org.xml.sax.SAXException) {
            throw GpxFormatException("Not a GPX file: ${e.message}")
        }
        if (!handler.sawGpx) throw GpxFormatException("Not a GPX file")
        val lines = handler.lines.filter { it.size >= 2 }
        if (lines.isEmpty()) throw GpxFormatException("No track or route in the file")
        return GpxContent(handler.name?.trim()?.ifEmpty { null }, lines)
    }

    private class Handler : DefaultHandler() {
        var sawGpx = false
        var name: String? = null
        val lines = mutableListOf<List<GpxPoint>>()

        private var current: MutableList<GpxPoint>? = null
        private var lat = 0.0
        private var lon = 0.0
        private var ele: Double? = null
        private var inPoint = false
        private val text = StringBuilder()
        private val path = ArrayDeque<String>()

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
            val tag = local(localName, qName)
            path.addLast(tag)
            text.setLength(0)
            when (tag) {
                "gpx" -> sawGpx = true
                "trkseg", "rte" -> current = mutableListOf()
                "trkpt", "rtept" -> {
                    lat = attributes.getValue("lat")?.toDoubleOrNull() ?: Double.NaN
                    lon = attributes.getValue("lon")?.toDoubleOrNull() ?: Double.NaN
                    ele = null
                    inPoint = true
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val tag = local(localName, qName)
            val parent = path.getOrNull(path.size - 2)
            when {
                tag == "ele" && inPoint -> ele = text.toString().trim().toDoubleOrNull()
                tag == "trkpt" || tag == "rtept" -> {
                    inPoint = false
                    if (lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) {
                        current?.add(GpxPoint(lat, lon, ele))
                    }
                }
                tag == "trkseg" || tag == "rte" -> {
                    current?.let { lines += it }
                    current = null
                }
                // The first name of the file, track or route (not of a point) is the route name.
                tag == "name" && name == null && parent in setOf("metadata", "trk", "rte", "gpx") ->
                    name = text.toString()
            }
            path.removeLastOrNull()
            text.setLength(0)
        }

        private fun local(localName: String?, qName: String?) =
            (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty().substringAfter(':')).lowercase()
    }
}
