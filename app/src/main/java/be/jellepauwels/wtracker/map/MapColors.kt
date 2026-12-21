package be.jellepauwels.wtracker.map

/**
 * Colours of routes on the map (README "Kleuren en zichtbaarheid van routes").
 * The only place these colours are defined; the rest of the base map style is in
 * assets/style/wtracker.json.
 */
object MapColors {
    /** Recorded (walked) track: pink. */
    const val RECORDED_TRACK = "#EC407A"

    /** Stretches that did not count (vehicle, GPS jump), dashed on the summary map: grey. */
    const val IGNORED_TRACK = "#757575"

    /** Start and end point of a hike on the summary map. */
    const val START = "#2E7D32"
    const val END = "#C62828"

    /** Imported GPX route to follow: dark blue (phase 10). */
    const val IMPORTED_ROUTE = "#0D47A1"

    /** Land colour, used as background while no map file is imported yet. */
    const val EMPTY_BACKGROUND = "#F7F6F4"

    /** Relief shading: soft, so roads, paths and routes stay clearly visible. */
    const val HILLSHADE_SHADOW = "#5C5348"
    const val HILLSHADE_HIGHLIGHT = "#FFFFFF"
    const val HILLSHADE_ACCENT = "#5C5348"
    const val RELIEF_SAMPLE_LIGHT = "#F7F6F4"
    const val RELIEF_SAMPLE_DARK = "#B9B2A9"

    /** Contour lines: grey, slightly transparent; labels a bit darker. */
    const val CONTOUR = "#808080"

    /** GR paths: thin red-white dashed line, below the own tracks (README "Kleuren"). */
    const val GR_RED = "#C62828"
    const val GR_WHITE = "#FFFFFF"

    /** Hiking node numbers: green like the signs in the field. */
    const val NODE = "#2E7D32"

    /** Paths meant for mountain bikes: orange dotted, off by default. */
    const val MTB = "#EF6C00"

    /** Search result: pin and the glow under a found route. */
    const val SEARCH_PIN = "#6A1B9A"
    const val SEARCH_HIGHLIGHT = "#FFD600"
    const val CONTOUR_LABEL = "#6E6E6E"
    const val CONTOUR_LABEL_HALO = "#FFFFFF"

    /** Peak triangle in the legend (matches wtracker.json). */
    const val PEAK = "#6B5B4B"

    /** Saved places (v2): pins in teal. Also used in res/drawable/ic_place_pin.xml and ic_place_photo_pin.xml. */
    const val PLACE = "#00838F"
}
