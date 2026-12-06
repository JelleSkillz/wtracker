package be.jellepauwels.wtracker.map

import android.content.Context
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory

/** Map layers the user can turn on and off in the layers menu. */
data class MapLayers(
    val relief: Boolean = true,
    val contours: Boolean = true,
    val gr: Boolean = true,
    val nodes: Boolean = true,
    /** Off by default: only needed to recognise MTB paths in the woods. */
    val mtb: Boolean = false,
    /** Saved places (v2). */
    val places: Boolean = true,
) {

    /** Shows or hides the relief and contour layers in [style]. */
    fun applyTo(style: Style) {
        for (layer in style.layers) {
            val visible = when {
                layer.id.startsWith(MapStyle.HILLSHADE_LAYER) -> relief
                layer.id.startsWith(MapStyle.CONTOUR_LAYER) -> contours
                layer.id.startsWith(MapStyle.GR_LAYER) -> gr
                layer.id.startsWith(MapStyle.NODE_LAYER) -> nodes
                layer.id.startsWith(MapStyle.MTB_LAYER) -> mtb
                layer.id == MapStyle.PLACES_LAYER -> places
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
    private const val KEY_GR = "layer_gr"
    private const val KEY_NODES = "layer_nodes"
    private const val KEY_MTB = "layer_mtb"
    private const val KEY_PLACES = "layer_places"

    fun load(context: Context): MapLayers {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return MapLayers(
            relief = prefs.getBoolean(KEY_RELIEF, true),
            contours = prefs.getBoolean(KEY_CONTOURS, true),
            gr = prefs.getBoolean(KEY_GR, true),
            nodes = prefs.getBoolean(KEY_NODES, true),
            mtb = prefs.getBoolean(KEY_MTB, false),
            places = prefs.getBoolean(KEY_PLACES, true),
        )
    }

    fun save(context: Context, layers: MapLayers) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_RELIEF, layers.relief)
            .putBoolean(KEY_CONTOURS, layers.contours)
            .putBoolean(KEY_GR, layers.gr)
            .putBoolean(KEY_NODES, layers.nodes)
            .putBoolean(KEY_MTB, layers.mtb)
            .putBoolean(KEY_PLACES, layers.places)
            .apply()
    }
}
