package vn.lobie.universemusic

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.lobie.universemusic.ui.screens.search.EmptySearchContent
import vn.lobie.universemusic.ui.screens.search.emptySearchContent

class EmptySearchContentTest {

    @Test
    fun `typing first query is not no-results`() {
        assertEquals(
            EmptySearchContent.BLANK,
            emptySearchContent("tru mua", null, 0, hasHistory = true)
        )
    }

    @Test
    fun `submitted query with empty results is no-results`() {
        assertEquals(
            EmptySearchContent.NO_RESULTS,
            emptySearchContent("tru mua remix", "tru mua remix", 0, true)
        )
    }

    @Test
    fun `editing after an empty search clears no-results`() {
        assertEquals(
            EmptySearchContent.BLANK,
            emptySearchContent("tru mua remixx", "tru mua remix", 0, true)
        )
    }

    @Test
    fun `filter hiding every result is no-results`() {
        assertEquals(
            EmptySearchContent.NO_RESULTS,
            emptySearchContent("son tung", "son tung", 5, true)
        )
    }

    @Test
    fun `empty field shows history, blank without history`() {
        assertEquals(
            EmptySearchContent.HISTORY,
            emptySearchContent("", "son tung", 0, hasHistory = true)
        )
        assertEquals(
            EmptySearchContent.BLANK,
            emptySearchContent("", null, 0, hasHistory = false)
        )
    }
}
