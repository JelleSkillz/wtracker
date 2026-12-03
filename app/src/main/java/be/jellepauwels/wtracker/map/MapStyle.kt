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

    private fun insert(array: JSONArray, index: Int, value: JSONObject) {
        for (i in array.length() downTo index + 1) array.put(i, array.get(i - 1))
        array.put(index, value)
    }

    const val RECORDED_TRACK_SOURCE = "recorded-track"

    private const val TERRAIN_SOURCE = "terrain"
    /** Id prefix of the relief layers (one per elevation file); used by the layers menu. */
    const val HILLSHADE_LAYER = "hillshade"
    private const val HILLSHADE_BELOW = "water-area"
    private const val TERRAIN_TILE_SIZE = 512
    private const val HILLSHADE_EXAGGERATION = 0.35
}
