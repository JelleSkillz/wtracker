package be.jellepauwels.wtracker.map

import android.content.Context
import androidx.core.content.edit

/** How the map is turned: fixed with north up, or following the direction the phone points. */
enum class MapOrientation { NorthUp, HeadingUp }

/** Remembers the chosen [MapOrientation] between app starts. */
object MapOrientationStore {
    private const val KEY = "orientation"

    fun load(context: Context): MapOrientation =
        mapPreferences(context).getString(KEY, null)
            ?.let { name -> MapOrientation.entries.firstOrNull { it.name == name } }
            ?: MapOrientation.NorthUp

    fun save(context: Context, orientation: MapOrientation) {
        mapPreferences(context).edit { putString(KEY, orientation.name) }
    }
}
