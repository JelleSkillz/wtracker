package be.jellepauwels.wtracker.ui.map

/**
 * A hiking route from routes.pmtiles: number (e.g. "GR 5"), name, network (iwn/nwn/rwn),
 * and for more information: the OSM relation id, the website of the route and the Wikipedia article.
 */
data class RouteInfo(
    val ref: String?,
    val name: String?,
    val network: String?,
    val osmId: String? = null,
    val website: String? = null,
    val wikipedia: String? = null,
) {
    /** Links to more information, best first: the walking organisation, Wikipedia, Waymarked Trails. */
    fun links(): List<Pair<LinkKind, String>> = buildList {
        website?.takeIf { it.startsWith("http") }?.let { add(LinkKind.Website to it) }
        wikipedia?.let { wikipediaUrl(it) }?.let { add(LinkKind.Wikipedia to it) }
        osmId?.toLongOrNull()?.let { add(LinkKind.WaymarkedTrails to "https://hiking.waymarkedtrails.org/#route?id=$it") }
    }
}

enum class LinkKind { Website, Wikipedia, WaymarkedTrails }

/** OSM "wikipedia" tag ("nl:GR 5" or a full link) to a web address. */
internal fun wikipediaUrl(tag: String): String? {
    if (tag.startsWith("http")) return tag
    val lang = tag.substringBefore(':', "")
    val title = tag.substringAfter(':').trim()
    if (lang.isEmpty() || title.isEmpty()) return null
    return "https://$lang.wikipedia.org/wiki/" + java.net.URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
}
