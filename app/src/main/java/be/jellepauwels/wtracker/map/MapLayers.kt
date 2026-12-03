package be.jellepauwels.wtracker.map

import android.content.Context
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory

/** Map layers the user can turn on and off in the layers menu. */
data class MapLayers(val relief: Boolean = true, val contours: Boolean = true) {

    /** Shows or hides the relief and contour layers in [style]. */
    fun applyTo(style: Style) {
        for (layer in style.layers) {
            val visible = when {
                layer.id.startsWith(MapStyle.HILLSHADE_LAYER) -> relief
                layer.id.startsWith(MapStyle.CONTOUR_LAYER) -> contours
                else -> continue
            }
            layer.setProperties(PropertyFactory.visibility(if (visible) Property.VISIBLE else Property.NONE))
        }
    }
}

/** Remembers the chosen [MapLayers] between app starts. */
object MapLayersStore {
    private const val PREFS = "map"
    private const val KEY_RELIEF = "layer_relief"
    private const val KEY_CONTOURS = "layer_contours"

    fun load(context: Context): MapLayers {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return MapLayers(prefs.getBoolean(KEY_RELIEF, true), prefs.getBoolean(KEY_CONTOURS, true))
    }

    fun save(context: Context, layers: MapLayers) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_RELIEF, layers.relief)
            .putBoolean(KEY_CONTOURS, layers.contours)
            .apply()
    }
}
