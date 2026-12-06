package be.jellepauwels.wtracker.places

import be.jellepauwels.wtracker.data.PlaceWithTags
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The chosen tag filter for saved places, shared by the list and the map. Null = all places. */
object PlaceFilter {
    private val _tag = MutableStateFlow<String?>(null)
    val tag: StateFlow<String?> = _tag.asStateFlow()

    fun set(tag: String?) {
        _tag.value = tag
    }

    fun apply(places: List<PlaceWithTags>, tag: String?): List<PlaceWithTags> =
        if (tag == null) places else places.filter { tag in it.tags }

    /** All tags of these places, the most used first. */
    fun tagsOf(places: List<PlaceWithTags>): List<String> =
        places.flatMap { it.tags }.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }
}

/** A place picked in the list: the map moves there and shows its details. */
object PlaceFocus {
    private val _request = MutableStateFlow<Long?>(null)
    val request: StateFlow<Long?> = _request.asStateFlow()

    fun show(id: Long) {
        _request.value = id
    }

    fun consume() {
        _request.value = null
    }
}
