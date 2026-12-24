package vn.lobie.universemusic.ui.screens.search

import vn.lobie.universemusic.models.Song


enum class SearchFilter { ALL, MUSIC, YOUTUBE }

data class SearchState(
    val search: String = String(),
    val filter: SearchFilter = SearchFilter.ALL,
    val history: List<String> = listOf(),
    val suggestions: List<String> = listOf(),
    val screenState: ScreenState = ScreenState.Success(),
    val isLoggedIn: Boolean = false,
    // Query of the last submitted search; null before the first one.
    // Lets the UI tell "still typing, not searched yet" apart from
    // "searched and found nothing".
    val submittedQuery: String? = null
)

enum class EmptySearchContent { HISTORY, NO_RESULTS, BLANK }

/**
 * What to show when the (filtered) result list is empty.
 *
 * Typing a first query used to show "no results" before any search
 * was submitted, because the initial result list is empty and the
 * field is not blank. Only a submitted query that came back empty
 * (or a filter that hides every result) is really "no results".
 * While typing, suggestions are the content, so the area below
 * stays blank; history shows only with an empty field.
 */
fun emptySearchContent(
    currentQuery: String,
    submittedQuery: String?,
    resultCount: Int,
    hasHistory: Boolean
): EmptySearchContent = when {
    resultCount > 0 -> EmptySearchContent.NO_RESULTS
    !submittedQuery.isNullOrBlank() && currentQuery == submittedQuery ->
        EmptySearchContent.NO_RESULTS
    currentQuery.isBlank() && hasHistory -> EmptySearchContent.HISTORY
    else -> EmptySearchContent.BLANK
}


sealed class ScreenState {
    data class Success(
        val results: List<Song> = listOf()
    ) : ScreenState()

    data object Loading : ScreenState()
    data class Error(val exception: Exception) : ScreenState()
}