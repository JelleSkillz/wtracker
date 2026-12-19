package be.jellepauwels.wtracker.map

import android.content.Context
import android.content.SharedPreferences

/** Shared preferences file for map display settings (layers, orientation). */
internal fun mapPreferences(context: Context): SharedPreferences =
    context.getSharedPreferences("map", Context.MODE_PRIVATE)
