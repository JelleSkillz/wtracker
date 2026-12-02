package be.jellepauwels.wtracker.map

import android.content.Context

/** How the map is turned: fixed with north up, or following the direction the phone points. */
enum class MapOrientation { NorthUp, HeadingUp }

/** Remembers the chosen [MapOrientation] between app starts. */
object MapOrientationStore {
    private const val PREFS = "map"
    private const val KEY = "orientation"

    fun load(context: Context): MapOrientation =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?.let { name -> MapOrientation.entries.firstOrNull { it.name == name } }
            ?: MapOrientation.NorthUp

    fun save(context: Context, orientation: MapOrientation) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, orientation.name)
            .apply()
    }
}
