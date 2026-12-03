package be.jellepauwels.wtracker.settings

import android.content.Context
import be.jellepauwels.wtracker.stats.Body

/** Body weight and backpack weight for the calorie estimate. Only kept on this phone. */
object BodySettings {
    private const val PREFS = "body"
    private const val KEY_WEIGHT = "weight_kg"
    private const val KEY_BACKPACK = "backpack_kg"

    fun weightKg(context: Context): Float? = prefs(context).getFloat(KEY_WEIGHT, 0f).takeIf { it > 0f }
    fun backpackKg(context: Context): Float? = prefs(context).getFloat(KEY_BACKPACK, 0f).takeIf { it > 0f }

    /** Null while no body weight is filled in: then no calories are shown. */
    fun body(context: Context): Body? =
        weightKg(context)?.let { Body(it.toDouble(), (backpackKg(context) ?: 0f).toDouble()) }

    fun setWeightKg(context: Context, kg: Float?) = prefs(context).edit().putFloat(KEY_WEIGHT, kg ?: 0f).apply()
    fun setBackpackKg(context: Context, kg: Float?) = prefs(context).edit().putFloat(KEY_BACKPACK, kg ?: 0f).apply()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
