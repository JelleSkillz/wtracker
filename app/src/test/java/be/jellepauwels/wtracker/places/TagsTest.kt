package be.jellepauwels.wtracker.places

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TagsTest {
    @Test
    fun normalizeTrimsAndLowercases() {
        assertEquals("oude kapel", Tags.normalize("  Oude   Kapel "))
        assertNull(Tags.normalize("   "))
    }

    private val used = listOf("uitzicht", "kapel", "paddenstoel", "kasteel", "steen")

    @Test
    fun emptyTypingShowsMostUsedFirst() {
        assertEquals(listOf("uitzicht", "kapel"), Tags.suggestions(used, emptySet(), emptyList(), "", max = 2))
    }

    @Test
    fun hiddenAndChosenTagsAreNotSuggested() {
        val result = Tags.suggestions(used, hidden = setOf("kapel"), chosen = listOf("uitzicht"), typed = "")
        assertEquals(listOf("paddenstoel", "kasteel", "steen"), result)
    }

    @Test
    fun startsWithComesBeforeContains() {
        assertEquals(listOf("steen", "paddenstoel", "kasteel"), Tags.suggestions(used, emptySet(), emptyList(), "St"))
    }
}
