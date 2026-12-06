package be.jellepauwels.wtracker.places

/** File and folder names for exporting photos of places. Pure, so it can be tested. */
object ExportNames {
    private val forbidden = Regex("""[\/:*?"<>|\u0000-\u001F]""")

    /** A name that is safe as a file or folder name on Android, Windows and Drive. */
    fun safe(name: String): String =
        name.replace(forbidden, "_").trim().trimEnd('.').take(80).ifEmpty { "_" }

    /**
     * "2026-12-06 Kapel Sint-Jozef.jpg" for every place (id -> (date, name)).
     * Places that would get the same name also get their id: "... (12).jpg".
     * The same place always gets the same name, so a second export can skip it.
     */
    fun fileNames(places: Map<Long, Pair<String, String>>): Map<Long, String> {
        val base = places.mapValues { (_, v) -> safe(listOf(v.first, v.second.trim()).filter { it.isNotEmpty() }.joinToString(" ")) }
        val counts = base.values.groupingBy { it }.eachCount()
        return base.mapValues { (id, b) -> if (counts.getValue(b) > 1) "$b ($id).jpg" else "$b.jpg" }
    }
}
