package be.jellepauwels.wtracker.map

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Builds the map style from the template in assets/style/wtracker.json.
 *
 * The template uses one placeholder source "basemap". For every imported base map file
 * a source is added, and every layer that uses "basemap" is copied for that source.
 * This way several region files can be shown side by side.
 */
object MapStyle {

    private const val TEMPLATE = "style/wtracker.json"
    private const val PLACEHOLDER_SOURCE = "basemap"

    /** Land colour, used as background while no map file is imported yet. */
    private const val EMPTY_BACKGROUND = "#F7F6F4"

    fun build(context: Context, files: MapFiles.Imported): String {
        val basemaps = files.basemaps
        val template = JSONObject(context.assets.open(TEMPLATE).bufferedReader().use { it.readText() })
        val sources = template.getJSONObject("sources")
        val placeholder = sources.getJSONObject(PLACEHOLDER_SOURCE)
        sources.remove(PLACEHOLDER_SOURCE)

        val sourceIds = basemaps.mapIndexed { i, file ->
            val id = "$PLACEHOLDER_SOURCE-$i"
            sources.put(id, JSONObject(placeholder.toString()).put("url", "pmtiles://file://${file.absolutePath}"))
            id
        }

        val layers = template.getJSONArray("layers")
        val result = JSONArray()
        for (i in 0 until layers.length()) {
            val layer = layers.getJSONObject(i)
            if (layer.optString("source") != PLACEHOLDER_SOURCE) {
                result.put(layer)
                continue
            }
            for (sourceId in sourceIds) {
                val copy = JSONObject(layer.toString())
                copy.put("source", sourceId)
                if (sourceIds.size > 1) copy.put("id", "${layer.getString("id")}-$sourceId")
                result.put(copy)
            }
        }
        if (basemaps.isEmpty()) setBackground(result, EMPTY_BACKGROUND)
        addHillshade(sources, result, files.terrains)
        addContours(sources, result, files.contours)
        addRecordedTrack(sources, result)
        template.put("layers", result)
        return template.toString()
    }

    private fun setBackground(layers: JSONArray, color: String) {
        for (i in 0 until layers.length()) {
            val layer = layers.getJSONObject(i)
            if (layer.optString("type") == "background") {
                layer.optJSONObject("paint")?.put("background-color", color)
            }
        }
    }

    /**
     * Source and layer for the recorded track (pink, no outline), below the labels so
     * names stay readable. The points are filled in at runtime, see [RECORDED_TRACK_SOURCE].
     */
    private fun addRecordedTrack(sources: JSONObject, layers: JSONArray) {
        sources.put(
            RECORDED_TRACK_SOURCE,
            JSONObject().put("type", "geojson")
                .put("data", JSONObject().put("type", "FeatureCollection").put("features", JSONArray())),
        )
        val layer = JSONObject()
            .put("id", "recorded-track")
            .put("type", "line")
            .put("source", RECORDED_TRACK_SOURCE)
            .put("layout", JSONObject().put("line-cap", "round").put("line-join", "round"))
            .put("paint", JSONObject().put("line-color", MapColors.RECORDED_TRACK).put("line-width", 5))
        var index = layers.length()
        for (i in 0 until layers.length()) {
            if (layers.getJSONObject(i).optString("type") == "symbol") {
                index = i
                break
            }
        }
        insert(layers, index, layer)
    }

    /**
     * Relief shading from the elevation data (Mapterhorn: terrarium-encoded WebP, 512 px).
     * Placed above land use and below water, roads and labels, so it never hides them.
     */
    private fun addHillshade(sources: JSONObject, layers: JSONArray, terrains: List<File>) {
        var index = layers.length()
        for (i in 0 until layers.length()) {
            if (layers.getJSONObject(i).optString("id").startsWith(HILLSHADE_BELOW)) {
                index = i
                break
            }
        }
        terrains.forEachIndexed { i, file ->
            val sourceId = "$TERRAIN_SOURCE-$i"
            sources.put(
                sourceId,
                JSONObject().put("type", "raster-dem")
                    .put("url", "pmtiles://file://${file.absolutePath}")
                    .put("tileSize", TERRAIN_TILE_SIZE)
                    .put("encoding", "terrarium"),
            )
            val layer = JSONObject()
                .put("id", "$HILLSHADE_LAYER-$i")
                .put("type", "hillshade")
                .put("source", sourceId)
                .put("maxzoom", 24)
                .put(
                    "paint",
                    JSONObject()
                        .put("hillshade-exaggeration", HILLSHADE_EXAGGERATION)
                        .put("hillshade-shadow-color", MapColors.HILLSHADE_SHADOW)
                        .put("hillshade-highlight-color", MapColors.HILLSHADE_HIGHLIGHT)
                        .put("hillshade-accent-color", MapColors.HILLSHADE_ACCENT),
                )
            insert(layers, index + i, layer)
        }
    }

    /**
     * Contour lines (thin grey, every 100 m thicker) right above the relief and below water,
     * roads and paths; height labels on the thick lines, below the other labels.
     */
    private fun addContours(sources: JSONObject, layers: JSONArray, contours: List<File>) {
        contours.forEachIndexed { i, file ->
            val sourceId = "$CONTOURS_SOURCE-$i"
            sources.put(
                sourceId,
                JSONObject().put("type", "vector").put("url", "pmtiles://file://${file.absolutePath}"),
            )
            for (major in listOf(false, true)) {
                val layer = JSONObject()
                    .put("id", "$CONTOUR_LAYER-${if (major) "major" else "minor"}-$i")
                    .put("type", "line")
                    .put("source", sourceId)
                    .put("source-layer", CONTOURS_SOURCE_LAYER)
                    .put("minzoom", CONTOUR_MIN_ZOOM)
                    .put("filter", JSONArray("""["==", ["get", "major"], ${if (major) 1 else 0}]"""))
                    .put("layout", JSONObject().put("line-join", "round"))
                    .put(
                        "paint",
                        JSONObject()
                            .put("line-color", MapColors.CONTOUR)
                            .put("line-opacity", if (major) 0.75 else 0.55)
                            .put(
                                "line-width",
                                JSONArray(
                                    if (major) """["interpolate", ["linear"], ["zoom"], 12, 0.8, 16, 1.6]"""
                                    else """["interpolate", ["linear"], ["zoom"], 12, 0.4, 16, 0.9]""",
                                ),
                            ),
                    )
                insert(layers, indexOf(layers, HILLSHADE_BELOW), layer)
            }
            val label = JSONObject()
                .put("id", "$CONTOUR_LAYER-label-$i")
                .put("type", "symbol")
                .put("source", sourceId)
                .put("source-layer", CONTOURS_SOURCE_LAYER)
                .put("minzoom", CONTOUR_LABEL_MIN_ZOOM)
                .put("filter", JSONArray("""["==", ["get", "major"], 1]"""))
                .put(
                    "layout",
                    JSONObject()
                        .put("symbol-placement", "line")
                        .put("text-field", JSONArray("""["to-string", ["get", "ele"]]"""))
                        .put("text-font", JSONArray("""["Noto Sans Regular"]"""))
                        .put("text-size", 10)
                        .put("symbol-spacing", 350),
                )
                .put(
                    "paint",
                    JSONObject()
                        .put("text-color", MapColors.CONTOUR_LABEL)
                        .put("text-halo-color", "#FFFFFF")
                        .put("text-halo-width", 1.2),
                )
            insert(layers, firstSymbolIndex(layers), label)
        }
    }

    /** Index of the first layer whose id starts with [prefix], or the end of the list. */
    private fun indexOf(layers: JSONArray, prefix: String): Int {
        for (i in 0 until layers.length()) {
            if (layers.getJSONObject(i).optString("id").startsWith(prefix)) return i
        }
        return layers.length()
    }

    private fun firstSymbolIndex(layers: JSONArray): Int {
        for (i in 0 until layers.length()) {
            if (layers.getJSONObject(i).optString("type") == "symbol") return i
        }
        return layers.length()
    }

    private fun insert(array: JSONArray, index: Int, value: JSONObject) {
        for (i in array.length() downTo index + 1) array.put(i, array.get(i - 1))
        array.put(index, value)
    }

    const val RECORDED_TRACK_SOURCE = "recorded-track"

    /** Icon for heritage (castles, forts, ruins, monuments), used by the layer "poi-heritage". */
    const val HERITAGE_ICON = "heritage"

    private const val TERRAIN_SOURCE = "terrain"
    /** Id prefix of the relief layers (one per elevation file); used by the layers menu. */
    const val HILLSHADE_LAYER = "hillshade"
    private const val HILLSHADE_BELOW = "water-area"
    private const val CONTOURS_SOURCE = "contours"
    private const val CONTOURS_SOURCE_LAYER = "contours"
    /** Id prefix of the contour layers (lines and labels); used by the layers menu. */
    const val CONTOUR_LAYER = "contour"
    private const val CONTOUR_MIN_ZOOM = 12
    private const val CONTOUR_LABEL_MIN_ZOOM = 13
    private const val TERRAIN_TILE_SIZE = 512
    private const val HILLSHADE_EXAGGERATION = 0.35
}
