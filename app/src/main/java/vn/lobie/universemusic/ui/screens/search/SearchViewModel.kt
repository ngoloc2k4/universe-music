package vn.lobie.universemusic.ui.screens.search


import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import vn.lobie.universemusic.core.ApiResult
import vn.lobie.universemusic.data.repositories.DatastoreRepository
import vn.lobie.universemusic.data.repositories.DownloadRepository
import vn.lobie.universemusic.data.repositories.SongRepository
import vn.lobie.universemusic.models.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SearchViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(SearchState())
    val uiState = _uiState.asStateFlow()

    private var autocompleteJob: Job? = null
    private var searchJob: Job? = null
    private var submittedQuery: String? = null

    private val datastoreRepository = DatastoreRepository(application)
    val songRepository = SongRepository(application)
    private val downloadRepository = DownloadRepository(application)

    init {
        observeLoginState()
        viewModelScope.launch {
            datastoreRepository.searchHistory.collect { history ->
                _uiState.update { it.copy(history = history) }
            }
        }
    }

    fun removeHistory(query: String) {
        viewModelScope.launch { datastoreRepository.removeSearchHistory(query) }
    }

    fun clearHistory() {
        viewModelScope.launch { datastoreRepository.clearSearchHistory() }
    }

    private fun observeLoginState() {
        viewModelScope.launch {
            datastoreRepository.cookies.collect { cookies ->
                _uiState.update { it.copy(isLoggedIn = cookies.isNotEmpty()) }
            }
        }
    }


    fun search() {
        // A submitted search supersedes pending suggestions and any
        // earlier search still in flight; without cancelling, a slow
        // earlier query could overwrite the newer results.
        autocompleteJob?.cancel()
        searchJob?.cancel()
        val query = _uiState.value.search
        submittedQuery = query
        _uiState.update {
            it.copy(suggestions = listOf(), submittedQuery = query)
        }
        searchJob = viewModelScope.launch {
            if (query.isBlank()) {
                _uiState.update {
                    it.copy(screenState = ScreenState.Success(results = listOf()))
                }
                return@launch
            }

            datastoreRepository.addSearchHistory(query)
            songRepository.search(query).collect { apiResult ->
                _uiState.update {
                    it.copy(
                        screenState = when (apiResult) {
                            ApiResult.Loading -> ScreenState.Loading
                            is ApiResult.Error -> ScreenState.Error(apiResult.exception)
                            is ApiResult.Success -> {
                                ScreenState.Success(results = apiResult.data)
                            }
                        }
                    )
                }
            }
        }
    }


    fun setFilter(filter: SearchFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun downloadSong(song: Song) {
        viewModelScope.launch {
            val settings = datastoreRepository.getSettings()
            downloadRepository.downloadSong(song, settings.downloadOnMetered)
        }
    }
    fun deleteSongDownload(song: Song) {
        if (!song.downloaded) {
            return
        }
        viewModelScope.launch {
            downloadRepository.deleteSong(song)
        }
    }


    fun onSearchFieldChange(newValue: String) {
        _uiState.update { it.copy(search = newValue) }
        // Cancel the previous lookup and debounce: one request per
        // keystroke raced, so suggestions for an older, shorter
        // query could land after (and replace) the current ones.
        autocompleteJob?.cancel()
        // Tapping a suggestion/history entry sets the text, which
        // re-fires this via LaunchedEffect after search() started;
        // do not revive autocomplete for the submitted query.
        if (newValue == submittedQuery && searchJob?.isActive == true) {
            _uiState.update { it.copy(suggestions = listOf()) }
            return
        }
        if (newValue.isBlank()) {
            _uiState.update { it.copy(suggestions = listOf()) }
            return
        }
        autocompleteJob = viewModelScope.launch {
            delay(AUTOCOMPLETE_DEBOUNCE_MS)
            songRepository.searchAutocomplete(newValue).collect { apiResult ->
                if (_uiState.value.search != newValue) return@collect
                _uiState.update {
                    it.copy(
                        suggestions = when (apiResult) {
                            is ApiResult.Success -> apiResult.data
                            is ApiResult.Error -> listOf()
                            ApiResult.Loading -> it.suggestions
                        }
                    )
                }
            }
        }
    }


    companion object {
        private const val AUTOCOMPLETE_DEBOUNCE_MS = 250L

        fun Factory(application: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SearchViewModel(application)
            }
        }
    }
}