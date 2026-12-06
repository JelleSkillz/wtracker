package be.jellepauwels.wtracker.places

/** Rules for the tags of saved places, kept apart from the UI so they can be tested. */
object Tags {

    /** Cleans what the user typed: trimmed, lower case, inner spaces collapsed; null when empty. */
    fun normalize(input: String): String? =
        input.trim().lowercase().replace(Regex("""\s+"""), " ").takeIf { it.isNotEmpty() }

    /**
     * Suggestions while typing: [used] tags (most used first) that are not [hidden],
     * not already [chosen], and start with (or else contain) what is [typed].
     */
    fun suggestions(used: List<String>, hidden: Set<String>, chosen: List<String>, typed: String, max: Int = 8): List<String> {
        val query = normalize(typed) ?: ""
        val open = used.filter { it !in hidden && it !in chosen }
        if (query.isEmpty()) return open.take(max)
        val starts = open.filter { it.startsWith(query) }
        val contains = open.filter { !it.startsWith(query) && it.contains(query) }
        return (starts + contains).take(max)
    }
}
