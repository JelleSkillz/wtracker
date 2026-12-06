package be.jellepauwels.wtracker.places

import android.content.Context

/** Tags the user took out of the suggestions. Places that have such a tag keep it. */
object HiddenTags {
    private const val PREFS = "places"
    private const val KEY = "hidden_tags"

    fun load(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet())!!.toSet()

    fun hide(context: Context, tag: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putStringSet(KEY, load(context) + tag).apply()
    }

    /** Typing a hidden tag again brings it back into the suggestions. */
    fun show(context: Context, tag: String) {
        val current = load(context)
        if (tag !in current) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, current - tag).apply()
    }
}
