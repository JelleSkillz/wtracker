package be.jellepauwels.wtracker.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Colours of routes on the map (README "Kleuren en zichtbaarheid van routes").
 * The only place these colours are defined.
 */
object TrackColors {
    /** Recorded (walked) track: pink. */
    val recorded = Color(0xFFEC407A)

    /** Imported GPX route to follow: dark blue (phase 10). */
    val imported = Color(0xFF0D47A1)

    /** As "#RRGGBB" for the map style. */
    fun Color.toHex(): String = "#%06X".format(0xFFFFFF and (value shr 32).toInt())
}
