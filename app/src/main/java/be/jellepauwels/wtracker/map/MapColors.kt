package be.jellepauwels.wtracker.map

/**
 * Colours of routes on the map (README "Kleuren en zichtbaarheid van routes").
 * The only place these colours are defined; the rest of the base map style is in
 * assets/style/wtracker.json.
 */
object MapColors {
    /** Recorded (walked) track: pink. */
    const val RECORDED_TRACK = "#EC407A"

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
    const val CONTOUR_LABEL = "#6E6E6E"
    const val CONTOUR_LABEL_HALO = "#FFFFFF"

    /** Peak triangle in the legend (matches wtracker.json). */
    const val PEAK = "#6B5B4B"
}
