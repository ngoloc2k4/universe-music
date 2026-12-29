package vn.lobie.universemusic.ui.screens.home


import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import vn.lobie.universemusic.R
import vn.lobie.universemusic.core.ApiResult
import vn.lobie.universemusic.core.Constants
import vn.lobie.universemusic.core.helpers.LogHelper.printe
import vn.lobie.universemusic.core.managers.PlayerManager
import vn.lobie.universemusic.data.repositories.DatastoreRepository
import vn.lobie.universemusic.data.datasources.SongDataSource
import vn.lobie.universemusic.data.repositories.PlaylistRepository
import vn.lobie.universemusic.models.Playlist
import vn.lobie.universemusic.models.PlaylistDownloadState
import vn.lobie.universemusic.models.PlaylistInfo
import vn.lobie.universemusic.models.UniverseSettings
import vn.lobie.universemusic.models.enums.Privacy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class HomeViewModel(private val application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(HomeState())
    val uiState = _uiState.asStateFlow()

    private val playlistRepository = PlaylistRepository(application)
    private val datastoreRepository = DatastoreRepository(application)
    private val loadGate = HomeShelfLoadGate()
    private var loadJob: Job? = null


    init {
        viewModelScope.launch {
            val playlistDisplay = datastoreRepository.getSettings().playlistDisplay
            _uiState.update { currentState -> currentState.copy(playlistDisplay = playlistDisplay) }
        }
        getPlaylists()
        loadShelves()
    }

    /**
     * Dashboard shelves from localized theme/trending searches
     * (LiteMusic-style mood queries, country from system locale).
     * Each shelf fails independently; the page never blanks.
     */

    // Disk cache of home shelves: show instantly on launch and
    // only refetch once a day, so reload never blanks the list
    // or makes the user wait for shelves again.
    private val shelfCacheFile get() =
        java.io.File(application.filesDir, "home_shelves_cache.json")

    private fun readShelfCache(): Pair<Long, List<HomeShelf>>? =
        runCatching {
            val root = org.json.JSONObject(shelfCacheFile.readText())
            val at = root.optLong("at")
            val arr = root.optJSONArray("shelves") ?: return null
            val shelves = mutableListOf<HomeShelf>()
            for (i in 0 until arr.length()) {
                val shelf = arr.optJSONObject(i) ?: continue
                val songsArr = shelf.optJSONArray("songs") ?: continue
                val songs = mutableListOf<
                    vn.lobie.universemusic.models.Song>()
                for (j in 0 until songsArr.length()) {
                    val s = songsArr.optJSONObject(j) ?: continue
                    songs += vn.lobie.universemusic.models.Song(
                        youtubeId = s.optString("id"),
                        title = s.optString("title"),
                        artists = s.optString("artists"),
                        thumbnailHref = s.optString("thumb"),
                        duration = s.optString("duration")
                    )
                }
                if (songs.isNotEmpty()) {
                    shelves += HomeShelf(shelf.optString("title"), songs)
                }
            }
            if (shelves.isEmpty()) null else at to shelves
        }.getOrNull()

    private fun writeShelfCache(shelves: List<HomeShelf>) {
        runCatching {
            val arr = org.json.JSONArray()
            shelves.forEach { shelf ->
                val songsArr = org.json.JSONArray()
                shelf.songs.take(40).forEach { song ->
                    songsArr.put(org.json.JSONObject()
                        .put("id", song.youtubeId)
                        .put("title", song.title)
                        .put("artists", song.artists)
                        .put("thumb", song.thumbnailHref)
                        .put("duration", song.duration))
                }
                arr.put(org.json.JSONObject()
                    .put("title", shelf.title)
                    .put("songs", songsArr))
            }
            shelfCacheFile.writeText(
                org.json.JSONObject()
                    .put("at", System.currentTimeMillis())
                    .put("shelves", arr).toString()
            )
        }
    }

    fun loadShelves(force: Boolean = false) {
        // A newer load (e.g. pull-to-refresh during the first
        // load) supersedes the old one: cancel it and let the
        // gate drop anything it still tries to publish or cache.
        // The generation counter alone was never checked, so a
        // stale load could overwrite fresher shelves and refill
        // the cache a forced refresh had just cleared.
        val generation = loadGate.begin()
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val cachedDisk = readShelfCache()
            if (cachedDisk != null) {
                _uiState.update {
                    it.copy(shelves = cachedDisk.second,
                        shelvesLoading = false)
                }
                val ageMs = System.currentTimeMillis() - cachedDisk.first
                // Layout refreshes once a day; within the day the
                // cached list stays, even on pull-to-refresh.
                if (ageMs < 24 * 60 * 60 * 1000L) return@launch
            }
            val locale = java.util.Locale.getDefault()
            // Country from timezone when locale has none useful:
            // a phone in Vietnam with English UI still wants VN.
            val tzCountry = when (java.util.TimeZone.getDefault().id) {
                "Asia/Ho_Chi_Minh", "Asia/Saigon" -> "VN"
                else -> ""
            }
            val override = runCatching {
                datastoreRepository.getSettings().contentCountry
            }.getOrNull().orEmpty()
            val countryCode = override.ifBlank {
                tzCountry.ifBlank { locale.country }
            }
            val vi = locale.language == "vi" || countryCode == "VN"
            val country = java.util.Locale("", countryCode)
                .getDisplayCountry(
                    if (vi) java.util.Locale("vi") else locale
                ).ifBlank { countryCode }
            val queries = listOf(
                (if (vi) "Thịnh hành tại $country" else "Trending in $country") to
                    (if (vi) "nhạc thịnh hành $country" else "top hits $country"),
                (if (vi) "Thư giãn" else "Relax") to
                    (if (vi) "nhạc thư giãn" else "relaxing music"),
                (if (vi) "Năng lượng" else "Energy") to
                    (if (vi) "nhạc sôi động" else "energy music"),
                (if (vi) "Tập trung" else "Focus") to
                    (if (vi) "nhạc tập trung học tập" else "focus music"),
                (if (vi) "Lãng mạn" else "Romance") to
                    (if (vi) "nhạc tình yêu lãng mạn" else "romantic songs"),
                (if (vi) "Tiệc tùng" else "Party") to
                    (if (vi) "nhạc party remix" else "party music"),
                (if (vi) "Ngủ ngon" else "Sleep") to
                    (if (vi) "nhạc ru ngủ" else "sleep music"),
                (if (vi) "Tập luyện" else "Workout") to
                    (if (vi) "nhạc tập gym" else "workout music"),
                (if (vi) "Vui vẻ" else "Feel good") to
                    (if (vi) "nhạc vui tươi yêu đời" else "feel good songs"),
                (if (vi) "Đi đường" else "Commute") to
                    (if (vi) "nhạc nghe khi lái xe" else "driving songs"),
                (if (vi) "Buồn" else "Sad") to
                    (if (vi) "nhạc buồn tâm trạng" else "sad songs"),
                (if (vi) "Acoustic" else "Acoustic") to
                    (if (vi) "nhạc acoustic nhẹ nhàng" else "acoustic songs"),
                (if (vi) "Rock" else "Rock") to
                    (if (vi) "nhạc rock hay nhất" else "best rock songs"),
                (if (vi) "Jazz" else "Jazz") to
                    (if (vi) "nhạc jazz thư giãn" else "jazz music"),
                (if (vi) "EDM" else "EDM") to
                    (if (vi) "nhạc edm sôi động" else "edm hits"),
                (if (vi) "Nhạc xưa" else "Classics") to
                    (if (vi) "nhạc xưa bất hủ" else "classic hits"),
                (if (vi) "Mới phát hành" else "New releases") to
                    (if (vi) "nhạc mới phát hành" else "new music releases"),
                (if (vi) "Top nghệ sĩ" else "Top artists") to
                    (if (vi) "ca sĩ nổi tiếng nhất" else "top artists songs"),
                (if (vi) "V-Pop" else "V-Pop") to
                    (if (vi) "nhạc việt hot nhất" else "vietnamese pop hits"),
                (if (vi) "K-Pop" else "K-Pop") to
                    (if (vi) "nhạc kpop hay nhất" else "kpop hits"),
                (if (vi) "US-UK" else "US-UK") to
                    (if (vi) "nhạc âu mỹ hay nhất" else "us uk top hits"),
                (if (vi) "Rap Việt" else "Rap") to
                    (if (vi) "rap việt hay nhất" else "best rap songs"),
                (if (vi) "Indie" else "Indie") to
                    (if (vi) "nhạc indie việt" else "indie music"),
                (if (vi) "Lo-fi" else "Lo-fi") to
                    (if (vi) "nhạc lofi chill" else "lofi chill beats"),
                (if (vi) "Piano" else "Piano") to
                    (if (vi) "nhạc piano không lời" else "piano instrumental"),
                (if (vi) "Bolero" else "Bolero") to
                    (if (vi) "nhạc bolero trữ tình" else "bolero songs"),
                (if (vi) "Remix" else "Remix") to
                    (if (vi) "nhạc remix vinahouse" else "remix hits"),
                (if (vi) "Song ca" else "Duets") to
                    (if (vi) "nhạc song ca hay nhất" else "best duets"),
            )
            // Per-shelf session cache: shelves already loaded show
            // instantly; only missing ones are fetched again, so a
            // flaky first load does not leave gaps all session.
            if (force) synchronized(cachedShelves) { cachedShelves.clear() }
            val cached = synchronized(cachedShelves) { cachedShelves.toMap() }
            // Rotate content every load/refresh so Home is not the
            // same deterministic list every time (SimpMusic-style
            // dynamic home): seed changes per refresh and per day.
            val seed = System.currentTimeMillis() / 1000 +
                java.util.Calendar.getInstance()
                    .get(java.util.Calendar.DAY_OF_YEAR) * 100000L
            // Prefix shelves (listen again + real YouTube Music
            // feed) and topic shelves publish through one merge
            // point. Publishing topic shelves alone while they
            // load used to make the prefix shelves vanish after
            // first appearing, and a full topic cache dropped
            // them for the whole session.
            var prefixShelves: List<HomeShelf> = emptyList()
            var personalShelves: List<HomeShelf> = emptyList()
            var topicShelves: List<HomeShelf> =
                cached.entries.sortedBy { it.key }.map { it.value }
            var topicDone = cached.size >= queries.size
            val publishLock = Any()
            fun publish() {
                if (!loadGate.isCurrent(generation)) return
                synchronized(publishLock) {
                    if (!loadGate.isCurrent(generation)) return
                    val merged = (prefixShelves + personalShelves + topicShelves)
                        .filter { it.songs.isNotEmpty() }
                        .distinctBy { it.title.lowercase() }
                    _uiState.update {
                        it.copy(
                            shelves = merged,
                            shelvesLoading = !topicDone
                        )
                    }
                    if (merged.size >= 3) writeShelfCache(merged)
                }
            }
            if (topicShelves.isNotEmpty()) publish()
            // Listen again from play history: local and fast, so
            // it shows before any network shelf.
            val history = runCatching {
                datastoreRepository.playHistory.first()
            }.getOrDefault(emptyList())
            val historySongs = history.map { row ->
                val id = row.getOrElse(0) { "" }
                vn.lobie.universemusic.models.Song(
                    youtubeId = id,
                    title = row.getOrElse(1) { "" },
                    artists = row.getOrElse(2) { "" },
                    thumbnailHref = row.getOrElse(3) { "" }.ifBlank {
                        "https://i.ytimg.com/vi/$id/hqdefault.jpg"
                    }
                )
            }.filter {
                it.youtubeId.isNotBlank() && it.title.isNotBlank()
            }.distinctBy { it.youtubeId }.take(40)
            val historyShelf = if (historySongs.isNotEmpty()) {
                listOf(HomeShelf("Nghe lại", historySongs))
            } else {
                emptyList()
            }
            synchronized(publishLock) { prefixShelves = historyShelf }
            if (historyShelf.isNotEmpty()) publish()
            // Personalized shelves from play history: top artists
            // by play count (recency-weighted) plus a related mix
            // seeded by recent tracks. History previously only
            // fed Listen again, so recommendations stayed generic
            // no matter how much was played.
            if (historySongs.size >= 3) launch {
                val historyIds = historySongs.map { it.youtubeId }.toSet()
                val artistScores = mutableMapOf<String, Double>()
                historySongs.forEachIndexed { index, song ->
                    val weight = 1.0 / (1.0 + index * 0.05)
                    song.artists.split(",", "&", "feat.", "ft.")
                        .map { it.trim() }
                        .filter { it.length in 2..40 }
                        .forEach { artist ->
                            artistScores[artist] =
                                (artistScores[artist] ?: 0.0) + weight
                        }
                }
                val topArtists = artistScores.entries
                    .sortedByDescending { it.value }
                    .take(3).map { it.key }
                val ds = SongDataSource()
                val shelves = mutableListOf<HomeShelf>()
                // Related mix: search recent titles, keep new songs.
                val seeds = historySongs.take(5)
                // Re-ranking: entity dedupe, variant filter
                // (remix/sped-up/lyric/slowed unless history shows
                // that taste), per-artist cap for diversity.
                val variantWords = listOf(
                    "remix", "sped up", "sped-up", "slowed",
                    "lyric", "nightcore", "8d audio"
                )
                val historyText = historySongs.joinToString(" ") {
                    it.title.lowercase()
                }
                fun rerank(
                    songs: List<vn.lobie.universemusic.models.Song>,
                    artistCap: Int
                ) = songs
                    .filter { it.youtubeId !in historyIds }
                    .filter { song ->
                        val title = song.title.lowercase()
                        variantWords.none { word ->
                            word in title && word !in historyText
                        }
                    }
                    .distinctBy { it.youtubeId }
                    .distinctBy {
                        it.title.lowercase()
                            .replace(Regex("[^\\p{L}\\p{N}]"), "")
                            .ifBlank { it.youtubeId }
                    }
                    .groupBy { it.artists.lowercase().trim() }
                    .values.flatMap { it.take(artistCap) }
                val related = rerank(
                    seeds.flatMap { seedSong ->
                        runCatching {
                            withTimeoutOrNull(8_000) {
                                ds.search(
                                    seedSong.title + " " +
                                        seedSong.artists
                                )
                            }
                        }.getOrNull().orEmpty()
                    },
                    artistCap = 3
                ).shuffled(kotlin.random.Random(seed)).take(40)
                if (related.isNotEmpty()) {
                    shelves += HomeShelf("Gợi ý cho bạn", related)
                }
                topArtists.forEach { artist ->
                    val songs = rerank(
                        runCatching {
                            withTimeoutOrNull(8_000) { ds.search(artist) }
                        }.getOrNull().orEmpty(),
                        artistCap = 40
                    ).take(40)
                    if (songs.isNotEmpty()) {
                        shelves += HomeShelf("Vì bạn nghe $artist", songs)
                    }
                }
                if (shelves.isNotEmpty() &&
                    loadGate.isCurrent(generation)
                ) {
                    synchronized(publishLock) {
                        personalShelves = shelves
                    }
                    publish()
                }
            }
            // Real YouTube Music home feed (SimpMusic-style),
            // fetched in parallel with the topic shelves instead
            // of blocking them, cached for a few minutes so
            // revisiting Home does not refetch it every time,
            // and timed out so a hung request cannot stall Home.
            launch {
                val nowMs = System.currentTimeMillis()
                val cachedFeed = synchronized(feedCacheLock) {
                    cachedFeedShelves.takeIf {
                        !force && it.isNotEmpty() &&
                            nowMs - cachedFeedAtMs < FEED_CACHE_MS
                    }
                }
                val feedShelves = cachedFeed ?: run {
                    val fetched = runCatching {
                        withTimeoutOrNull(8_000) {
                            val settings =
                                datastoreRepository.getSettings()
                            val body = vn.lobie.universemusic
                                .core.youtube.YoutubeApiClient
                                .browse("FEmusic_home", settings)
                            vn.lobie.universemusic.core.youtube
                                .HomeFeed.parse(body)
                        }
                    }.getOrNull().orEmpty()
                    if (fetched.isNotEmpty() &&
                        loadGate.isCurrent(generation)
                    ) {
                        synchronized(feedCacheLock) {
                            cachedFeedShelves = fetched
                            cachedFeedAtMs = System.currentTimeMillis()
                        }
                    }
                    fetched
                }
                if (feedShelves.isNotEmpty() &&
                    loadGate.isCurrent(generation)
                ) {
                    synchronized(publishLock) {
                        prefixShelves = historyShelf + feedShelves
                    }
                    publish()
                }
            }
            if (topicDone) return@launch
            val dataSource = SongDataSource()
            // Load up to 4 shelves in parallel; each shelf appears
            // as soon as it finishes, kept in query order.
            val gate = Semaphore(3)
            val done = cached.toMutableMap()
            queries.mapIndexed { index, (title, query) ->
                async {
                    if (index in cached) return@async
                    gate.withPermit {
                        val variants = listOf(
                            "", " 2026", " hay nhất", " mới nhất",
                            " official", " playlist"
                        )
                        val rotatedQuery = query + variants[
                            ((seed + index) % variants.size).toInt()
                        ]
                        var raw = runCatching {
                            dataSource.search(rotatedQuery)
                        }
                            .getOrNull().orEmpty()
                        ensureActive()
                        if (raw.isEmpty()) {
                            // One retry: a flaky first load must not
                            // leave the homepage empty.
                            raw = runCatching {
                                dataSource.search(query)
                            }
                                .getOrNull().orEmpty()
                            ensureActive()
                        }
                        vn.lobie.universemusic.core.helpers.LogHelper
                            .printd("Home shelf '$title': ${raw.size} songs")
                        val songs = raw
                            .filter { song ->
                                val parts = song.duration.split(":")
                                    .mapNotNull { it.toIntOrNull() }
                                val seconds = when (parts.size) {
                                    2 -> parts[0] * 60 + parts[1]
                                    3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                                    else -> 0
                                }
                                // Unknown duration (blank in some
                                // search results) must not empty the
                                // whole shelf.
                                seconds == 0 || seconds in 60..600
                            }
                            .distinctBy { it.youtubeId }
                                .distinctBy {
                                    val key = it.title.lowercase()
                                        .replace(Regex("[^\\p{L}\\p{N}]"), "")
                                    key.ifBlank { it.youtubeId }
                                }
                                .shuffled(kotlin.random.Random(seed + index))
                                .take(40)
                        if (songs.isNotEmpty() &&
                            loadGate.isCurrent(generation)
                        ) {
                            val updatedTopics = synchronized(done) {
                                done[index] = HomeShelf(title, songs)
                                done.entries.sortedBy { it.key }
                                    .map { it.value }
                            }
                            synchronized(publishLock) {
                                topicShelves = updatedTopics
                            }
                            if (loadGate.isCurrent(generation)) {
                                synchronized(cachedShelves) {
                                    cachedShelves[index] =
                                        HomeShelf(title, songs)
                                }
                            }
                            publish()
                        }
                    }
                }
            }.awaitAll()
            synchronized(publishLock) {
                topicShelves = synchronized(done) {
                    done.entries.sortedBy { it.key }.map { it.value }
                }
                topicDone = true
            }
            publish()
        }
    }

    fun getPlaylists() {
        viewModelScope.launch {
            getPlaylistsSuspend()
        }
    }

    fun refreshPlaylists() {
        // Pull-to-refresh also reloads shelves, at most once a
        // minute so repeated pulls do not hammer the network.
        val now = System.currentTimeMillis()
        if (now - lastShelfRefreshMs >= 60_000) {
            lastShelfRefreshMs = now
            _uiState.update { it.copy(shelvesLoading = true) }
            loadShelves(force = true)
        }
        viewModelScope.launch {
            _uiState.update { currentState ->
                currentState.copy(isRefreshing = true)
            }

            try {
                refreshPlaylistsOnce()
            } catch (ex: Exception) {
                printe(message = ex.toString(), exception = ex)
            } finally {
                _uiState.update { currentState ->
                    currentState.copy(isRefreshing = false)
                }
            }
        }
    }

    private suspend fun refreshPlaylistsOnce() {
        val settings = datastoreRepository.getSettings()

        if (settings.cookies.isEmpty() && !settings.offlineMode) {
            applyPlaylistFiltersAndUpdateState(
                playlists = emptyList(),
                settings = settings
            )
            return
        }

        val apiResult = playlistRepository.retrieveAll(settings)
            .first { result ->
                result is ApiResult.Success || result is ApiResult.Error
            }

        val playlists = when (apiResult) {
            is ApiResult.Success -> apiResult.data.toMutableList()
            is ApiResult.Error -> emptyList()
            ApiResult.Loading -> return
        }

        applyPlaylistFiltersAndUpdateState(
            playlists = playlists,
            settings = settings
        )
    }

    suspend fun getPlaylistsSuspend() {
        try {
            val settings = datastoreRepository.getSettings()

            if (settings.cookies.isEmpty() && !settings.offlineMode) {
                applyPlaylistFiltersAndUpdateState(
                    playlists = emptyList(),
                    settings = settings
                )
                return
            }

            playlistRepository.retrieveAll(settings).collect { apiResult ->
                when (apiResult) {
                    ApiResult.Loading -> {
                        _uiState.update { currentState ->
                            currentState.copy(screenState = ScreenState.Loading)
                        }
                    }

                    is ApiResult.Success -> {
                        val playlists = apiResult.data.toMutableList()
                        applyPlaylistFiltersAndUpdateState(playlists, settings)
                    }

                    is ApiResult.Error -> {
                        printe(
                            message = "Failed to load playlists",
                            exception = apiResult.exception
                        )
                        applyPlaylistFiltersAndUpdateState(
                            playlists = emptyList(),
                            settings = settings
                        )
                    }
                }
            }
        } catch (ex: Exception) {
            printe(message = ex.toString(), exception = ex)
        }
    }

    private suspend fun applyPlaylistFiltersAndUpdateState(
        playlists: List<PlaylistInfo>,
        settings: UniverseSettings
    ) {
        val mutablePlaylists = playlists.toMutableList()
        val downloadedCount = try {
            playlistRepository.getDownloadedSongsCount()
        } catch (ex: Exception) {
            printe(message = ex.toString(), exception = ex)
            0
        }
        val downloadedPlaylist = PlaylistInfo(
            id = Constants.Downloads.DOWNLOADED_PLAYLIST_ID,
            title = application.getString(R.string.downloaded),
            downloadState = PlaylistDownloadState.DOWNLOADED,
        )
        downloadedPlaylist.songCount = downloadedCount

        mutablePlaylists.add(0, downloadedPlaylist)

        _uiState.update { currentState ->
            currentState.copy(
                screenState = ScreenState.LoggedIn(
                    playlistInfos = mutablePlaylists,
                    isLoggedIn = settings.cookies.isNotEmpty()
                )
            )
        }
    }

    fun createPlaylist(title: String, description: String, privacy: Privacy) {
        viewModelScope.launch {
            try {
                val settings = datastoreRepository.getSettings()

                if (settings.cookies.isEmpty()) {
                    return@launch
                }

                playlistRepository.create(title, description, privacy, settings)
                    .collect { apiResult ->
                        if (apiResult !is ApiResult.Success || apiResult.data == null) {
                            return@collect
                        }

                        val currentState = _uiState.value.screenState
                        if (currentState !is ScreenState.LoggedIn) {
                            return@collect
                        }

                        val updatedPlaylists = currentState.playlistInfos
                            .toMutableList()
                            .apply {
                                add(index = 2.coerceAtMost(size), element = apiResult.data)
                            }

                        _uiState.update {
                            it.copy(
                                screenState = currentState.copy(
                                    playlistInfos = updatedPlaylists
                                )
                            )
                        }
                    }
            } catch (ex: Exception) {
                printe(message = ex.toString(), exception = ex)
            }
        }
    }

    fun playPlaylist(playlistInfo: PlaylistInfo, shuffle: Boolean = false) {
        viewModelScope.launch {
            try {
                val settings = datastoreRepository.getSettings()
                val result = playlistRepository.retrieveOne(Playlist(playlistInfo), settings)
                    .first { it is ApiResult.Success || it is ApiResult.Error }

                if (result is ApiResult.Success) {
                    if (shuffle) {
                        PlayerManager.shufflePlaylist(result.data)
                    } else {
                        PlayerManager.playPlaylist(result.data)
                    }
                }
            } catch (ex: Exception) {
                printe(message = ex.toString(), exception = ex)
            }
        }
    }

    fun hidePlaylist(playlistInfo: PlaylistInfo) {
        viewModelScope.launch {
            try {
                playlistRepository.hidePlaylist(playlistInfo).collect { result ->
                    if (result is ApiResult.Success) {
                        removePlaylistsFromList(setOf(playlistInfo.id))
                    }
                }
            } catch (ex: Exception) {
                printe(message = ex.toString(), exception = ex)
            }
        }
    }

    fun deletePlaylist(playlistInfo: PlaylistInfo) {
        viewModelScope.launch {
            try {
                val settings = datastoreRepository.getSettings()
                if (settings.cookies.isEmpty()) {
                    return@launch
                }
                playlistRepository.delete(playlistInfo, settings).collect { result ->
                    if (result is ApiResult.Success) {
                        removePlaylistsFromList(setOf(playlistInfo.id))
                    }
                }
            } catch (ex: Exception) {
                printe(message = ex.toString(), exception = ex)
            }
        }
    }

    fun removeFromLibrary(playlistInfo: PlaylistInfo) {
        viewModelScope.launch {
            try {
                val settings = datastoreRepository.getSettings()
                if (settings.cookies.isEmpty()) {
                    return@launch
                }
                playlistRepository.removeFromLibrary(playlistInfo, settings).collect { result ->
                    if (result is ApiResult.Success) {
                        removePlaylistsFromList(setOf(playlistInfo.id))
                    }
                }
            } catch (ex: Exception) {
                printe(message = ex.toString(), exception = ex)
            }
        }
    }

    fun removePlaylistsFromList(playlistIds: Set<String>) {
        _uiState.update { currentState ->
            val loggedIn = currentState.screenState as? ScreenState.LoggedIn
                ?: return@update currentState

            currentState.copy(
                screenState = loggedIn.copy(
                    playlistInfos = loggedIn.playlistInfos.filterNot { playlist ->
                        playlist.id in playlistIds
                    }
                )
            )
        }
    }

    fun cyclePlaylistDisplay() {
        val nextPlaylistDisplay = _uiState.value.playlistDisplay.next()
        _uiState.update { currentState ->
            currentState.copy(playlistDisplay = nextPlaylistDisplay)
        }

        viewModelScope.launch {
            datastoreRepository.save(
                DatastoreRepository.PreferenceKeys.PLAYLIST_DISPLAY,
                nextPlaylistDisplay.name
            )
        }
    }

    companion object {
        private val cachedShelves = mutableMapOf<Int, HomeShelf>()

        private val feedCacheLock = Any()
        private var cachedFeedShelves: List<HomeShelf> = emptyList()
        private var cachedFeedAtMs = 0L
        private const val FEED_CACHE_MS = 10 * 60_000L

        @Volatile
        private var lastShelfRefreshMs = 0L

        fun Factory(application: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                HomeViewModel(application)
            }
        }
    }
}