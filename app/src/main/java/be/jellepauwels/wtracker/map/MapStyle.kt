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

    fun build(context: Context, basemaps: List<File>): String {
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

    private fun insert(array: JSONArray, index: Int, value: JSONObject) {
        for (i in array.length() downTo index + 1) array.put(i, array.get(i - 1))
        array.put(index, value)
    }

    const val RECORDED_TRACK_SOURCE = "recorded-track"
}
