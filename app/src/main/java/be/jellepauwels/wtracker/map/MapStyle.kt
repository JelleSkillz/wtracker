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
        addRoutes(sources, result, files.routes)
        addImportedRoute(sources, result)
        addRecordedTrack(sources, result)
        addPlaces(sources, result)
        addSearchPin(sources, result)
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

    /**
     * Hiking routes, node numbers and MTB paths from routes*.pmtiles, above the roads and
     * below the labels and the own tracks (README "Volgorde van lagen").
     */
    private fun addRoutes(sources: JSONObject, layers: JSONArray, routes: List<File>) {
        routes.forEachIndexed { i, file ->
            val sourceId = "$ROUTES_SOURCE-$i"
            sources.put(sourceId, JSONObject().put("type", "vector").put("url", "pmtiles://file://${file.absolutePath}"))
            fun layer(id: String, type: String, sourceLayer: String, minZoom: Int) = JSONObject()
                .put("id", "$id-$i").put("type", type).put("source", sourceId)
                .put("source-layer", sourceLayer).put("minzoom", minZoom)

            val lines = listOf(
                layer(MTB_LAYER, "line", "mtb", MTB_MIN_ZOOM)
                    .put("layout", JSONObject().put("line-join", "round"))
                    .put("paint", JSONObject()
                        .put("line-color", MapColors.MTB)
                        .put("line-dasharray", JSONArray("[1, 1.2]"))
                        .put("line-width", JSONArray("""["interpolate", ["linear"], ["zoom"], 11, 1.2, 16, 3]"""))),
                layer("$GR_LAYER-casing", "line", "hiking", GR_MIN_ZOOM)
                    .put("layout", JSONObject().put("line-join", "round"))
                    .put("paint", JSONObject()
                        .put("line-color", MapColors.GR_WHITE)
                        .put("line-width", JSONArray("""["interpolate", ["linear"], ["zoom"], 8, 1.5, 16, 4]"""))),
                layer("$GR_LAYER-line", "line", "hiking", GR_MIN_ZOOM)
                    .put("paint", JSONObject()
                        .put("line-color", MapColors.GR_RED)
                        .put("line-dasharray", JSONArray("[2, 2]"))
                        .put("line-width", JSONArray("""["interpolate", ["linear"], ["zoom"], 8, 1, 16, 2.5]"""))),
            )
            for (l in lines) insert(layers, firstSymbolIndex(layers), l)

            // Glow under a route found with the search (filter set at runtime).
            val highlight = layer(SEARCH_HIGHLIGHT_LAYER, "line", "hiking", 0)
                .put("filter", JSONArray("""["==", ["get", "ref"], ""]"""))
                .put("layout", JSONObject().put("line-join", "round").put("line-cap", "round"))
                .put("paint", JSONObject()
                    .put("line-color", MapColors.SEARCH_HIGHLIGHT)
                    .put("line-opacity", 0.7)
                    .put("line-width", JSONArray("""["interpolate", ["linear"], ["zoom"], 6, 6, 16, 12]""")))
            insert(layers, indexOf(layers, "$GR_LAYER-casing-$i"), highlight)

            val label = layer("$GR_LAYER-label", "symbol", "hiking", GR_LABEL_MIN_ZOOM)
                .put("layout", JSONObject()
                    .put("symbol-placement", "line")
                    .put("text-field", JSONArray("""["get", "ref"]"""))
                    .put("text-font", JSONArray("""["Noto Sans Medium"]"""))
                    .put("text-size", 11)
                    .put("symbol-spacing", 400))
                .put("paint", JSONObject()
                    .put("text-color", MapColors.GR_RED)
                    .put("text-halo-color", "#FFFFFF")
                    .put("text-halo-width", 1.5))
            val nodeCircle = layer("$NODE_LAYER-circle", "circle", "nodes", NODE_MIN_ZOOM)
                .put("paint", JSONObject()
                    .put("circle-radius", 9)
                    .put("circle-color", "#FFFFFF")
                    .put("circle-stroke-color", MapColors.NODE)
                    .put("circle-stroke-width", 1.5))
            val nodeLabel = layer("$NODE_LAYER-label", "symbol", "nodes", NODE_MIN_ZOOM)
                .put("layout", JSONObject()
                    .put("text-field", JSONArray("""["get", "ref"]"""))
                    .put("text-font", JSONArray("""["Noto Sans Medium"]"""))
                    .put("text-size", 10)
                    .put("text-allow-overlap", true)
                    .put("text-ignore-placement", true))
                .put("paint", JSONObject().put("text-color", MapColors.NODE))
            // Below the place and street names, above everything else.
            for (l in listOf(label, nodeCircle, nodeLabel)) insert(layers, firstSymbolIndex(layers), l)
        }
    }

    /**
     * The imported route (dark blue, no outline) with start and end points, below the
     * recorded track so pink lies on top of blue. Filled in at runtime, see [IMPORTED_ROUTE_SOURCE].
     */
    private fun addImportedRoute(sources: JSONObject, layers: JSONArray) {
        sources.put(
            IMPORTED_ROUTE_SOURCE,
            JSONObject().put("type", "geojson")
                .put("data", JSONObject().put("type", "FeatureCollection").put("features", JSONArray())),
        )
        val line = JSONObject()
            .put("id", "$IMPORTED_ROUTE_SOURCE-line")
            .put("type", "line")
            .put("source", IMPORTED_ROUTE_SOURCE)
            .put("filter", JSONArray("""["in", ["geometry-type"], ["literal", ["LineString", "MultiLineString"]]]"""))
            .put("layout", JSONObject().put("line-cap", "round").put("line-join", "round"))
            .put("paint", JSONObject().put("line-color", MapColors.IMPORTED_ROUTE).put("line-width", 5))
        val ends = JSONObject()
            .put("id", "$IMPORTED_ROUTE_SOURCE-ends")
            .put("type", "circle")
            .put("source", IMPORTED_ROUTE_SOURCE)
            .put("filter", JSONArray("""["==", ["geometry-type"], "Point"]"""))
            .put("paint", JSONObject()
                // The start is bigger: it holds the arrow with the walking direction.
                .put("circle-radius", JSONArray("""["case", ["has", "start"], 10, 7]"""))
                .put("circle-color", JSONArray("""["get", "color"]"""))
                .put("circle-stroke-color", "#FFFFFF")
                .put("circle-stroke-width", 2))
        val arrow = JSONObject()
            .put("id", "$IMPORTED_ROUTE_SOURCE-arrow")
            .put("type", "symbol")
            .put("source", IMPORTED_ROUTE_SOURCE)
            .put("filter", JSONArray("""["has", "bearing"]"""))
            .put("layout", JSONObject()
                .put("icon-image", ROUTE_ARROW_ICON)
                .put("icon-rotate", JSONArray("""["get", "bearing"]"""))
                .put("icon-rotation-alignment", "map")
                .put("icon-allow-overlap", true)
                .put("icon-ignore-placement", true))
        insert(layers, firstSymbolIndex(layers), line)
        insert(layers, firstSymbolIndex(layers), ends)
        layers.put(arrow)
        // "You are here" on the route: white dot with a thick route-blue ring, above the route.
        sources.put(
            ROUTE_POSITION_SOURCE,
            JSONObject().put("type", "geojson")
                .put("data", JSONObject().put("type", "FeatureCollection").put("features", JSONArray())),
        )
        layers.put(
            JSONObject()
                .put("id", "$ROUTE_POSITION_SOURCE-line")
                .put("type", "line")
                .put("source", ROUTE_POSITION_SOURCE)
                .put("filter", JSONArray("""["==", ["geometry-type"], "LineString"]"""))
                .put("layout", JSONObject().put("line-cap", "round"))
                .put("paint", JSONObject()
                    .put("line-color", MapColors.IMPORTED_ROUTE)
                    .put("line-width", 2)
                    .put("line-dasharray", JSONArray("[2, 2]"))),
        )
        layers.put(
            JSONObject()
                .put("id", "$ROUTE_POSITION_SOURCE-point")
                .put("type", "circle")
                .put("source", ROUTE_POSITION_SOURCE)
                .put("filter", JSONArray("""["==", ["geometry-type"], "Point"]"""))
                .put("paint", JSONObject()
                    .put("circle-radius", 7)
                    .put("circle-color", "#FFFFFF")
                    .put("circle-stroke-color", MapColors.IMPORTED_ROUTE)
                    .put("circle-stroke-width", 4)),
        )
    }

    /** Saved places (v2): a pin, with a camera when there is a photo, and the name from zoom 15. Filled in at runtime. */
    private fun addPlaces(sources: JSONObject, layers: JSONArray) {
        sources.put(
            PLACES_SOURCE,
            JSONObject().put("type", "geojson")
                .put("data", JSONObject().put("type", "FeatureCollection").put("features", JSONArray())),
        )
        layers.put(
            JSONObject()
                .put("id", PLACES_LAYER)
                .put("type", "symbol")
                .put("source", PLACES_SOURCE)
                .put("layout", JSONObject()
                    .put("icon-image", JSONArray("""["get", "icon"]"""))
                    .put("icon-anchor", "bottom")
                    .put("icon-allow-overlap", true)
                    .put("icon-ignore-placement", true)
                    .put("text-field", JSONArray("""["step", ["zoom"], "", 15, ["get", "name"]]"""))
                    .put("text-font", JSONArray("""["Noto Sans Medium"]"""))
                    .put("text-size", 12)
                    .put("text-anchor", "top")
                    .put("text-offset", JSONArray("[0, 0.2]"))
                    .put("text-optional", true))
                .put("paint", JSONObject()
                    .put("text-color", MapColors.PLACE)
                    .put("text-halo-color", "#FFFFFF")
                    .put("text-halo-width", 1.5)),
        )
    }

    /** Pin for a search result, on top of everything. Filled in at runtime. */
    private fun addSearchPin(sources: JSONObject, layers: JSONArray) {
        sources.put(
            SEARCH_PIN_SOURCE,
            JSONObject().put("type", "geojson")
                .put("data", JSONObject().put("type", "FeatureCollection").put("features", JSONArray())),
        )
        layers.put(
            JSONObject()
                .put("id", SEARCH_PIN_SOURCE)
                .put("type", "circle")
                .put("source", SEARCH_PIN_SOURCE)
                .put("paint", JSONObject()
                    .put("circle-radius", 9)
                    .put("circle-color", MapColors.SEARCH_PIN)
                    .put("circle-stroke-color", "#FFFFFF")
                    .put("circle-stroke-width", 3)),
        )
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
    const val IMPORTED_ROUTE_SOURCE = "imported-route"
    const val SEARCH_PIN_SOURCE = "search-pin"
    const val PLACES_SOURCE = "places"
    /** Layer of the saved places; used by the layers menu and for taps. */
    const val PLACES_LAYER = "places"
    const val PLACE_ICON = "place"
    const val PLACE_PHOTO_ICON = "place-photo"
    /** Id prefix of the route glow for a search result (one per routes file). */
    const val SEARCH_HIGHLIGHT_LAYER = "search-highlight"

    /** Icon for heritage (castles, forts, ruins, monuments), used by the layer "poi-heritage". */
    const val HERITAGE_ICON = "heritage"
    const val ROUTE_ARROW_ICON = "route-arrow"
    const val ROUTE_POSITION_SOURCE = "route-position"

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
    private const val ROUTES_SOURCE = "routes"
    /** Id prefixes of the route layers; used by the layers menu and for tapping a GR path. */
    /** All layers of routes.pmtiles (GR paths, node numbers, MTB) start with this. */
    const val ROUTES_LAYER_PREFIX = "routes-"
    const val GR_LAYER = "routes-gr"
    const val NODE_LAYER = "routes-node"
    const val MTB_LAYER = "routes-mtb"
    private const val GR_MIN_ZOOM = 8
    private const val GR_LABEL_MIN_ZOOM = 12
    private const val NODE_MIN_ZOOM = 14
    private const val MTB_MIN_ZOOM = 11
    private const val HILLSHADE_EXAGGERATION = 0.35
}
