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
}
