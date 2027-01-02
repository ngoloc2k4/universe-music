package vn.lobie.universemusic.ui.screens.home

import android.app.Application
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed as rowItemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import vn.lobie.universemusic.R
import vn.lobie.universemusic.core.Constants
import vn.lobie.universemusic.core.helpers.ComposeHelper
import vn.lobie.universemusic.core.managers.PlayerManager
import vn.lobie.universemusic.models.PlaylistInfo
import vn.lobie.universemusic.models.enums.PlaylistDisplay
import vn.lobie.universemusic.ui.components.ErrorMessage
import vn.lobie.universemusic.ui.components.LoadingAnimation
import vn.lobie.universemusic.ui.components.ScreenHeader
import vn.lobie.universemusic.ui.components.bottomsheet.PlaylistCreationBottomSheet
import vn.lobie.universemusic.ui.components.materialu.MaterialUButton
import vn.lobie.universemusic.ui.components.playlist.PlaylistCard
import vn.lobie.universemusic.ui.components.playlist.PlaylistListItem
import vn.lobie.universemusic.ui.icons.add
import vn.lobie.universemusic.ui.icons.format_list_bulleted
import vn.lobie.universemusic.ui.icons.grid_view
import vn.lobie.universemusic.ui.icons.settings
import vn.lobie.universemusic.ui.navigation.viewmodels.SharedViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    sharedViewModel: SharedViewModel,
    onPlaylistPressed: (playlistInfo: PlaylistInfo) -> Unit,
    onLoginPressed: () -> Unit,
    openSettings: () -> Unit,
    miniPlayerBottomPadding: Dp,
    application: Application,
    homeViewModel: HomeViewModel = viewModel(
        factory =
            HomeViewModel.Factory(application = application)
    )

) {
    val uiState = homeViewModel.uiState.collectAsStateWithLifecycle().value

    var createPlaylistOpen by remember { mutableStateOf(false) }

    val deletedPlaylistIds by sharedViewModel.deletedPlaylistIds.collectAsState()
    val playlistRefreshNeeded by sharedViewModel.playlistRefreshNeeded.collectAsState()

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val currentSongId by PlayerManager.currentSongId.collectAsStateWithLifecycle()
    val fabBottomPadding by animateDpAsState(
        targetValue = miniPlayerBottomPadding + if (currentSongId != null) {
            Constants.Ui.MiniPlayer.HEIGHT
        } else {
            0.dp
        },
        animationSpec = tween(Constants.Animation.NAVIGATION_DURATION)
    )

    LaunchedEffect(deletedPlaylistIds, playlistRefreshNeeded) {
        when {
            playlistRefreshNeeded -> {
                homeViewModel.refreshPlaylists()
                sharedViewModel.consumePlaylistRefresh()
                sharedViewModel.consumeDeletedPlaylists()
            }

            deletedPlaylistIds.isNotEmpty() -> {
                homeViewModel.removePlaylistsFromList(deletedPlaylistIds)
                sharedViewModel.consumeDeletedPlaylists()
            }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    ScreenHeader(
                        title = stringResource(R.string.home),
                        showBackButton = false
                    )
                },
                actions = {
                    val selectedView = uiState.playlistDisplay
                    Row {
                        FilledIconButton(
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            shapes = IconButtonDefaults.shapes(),
                            onClick = homeViewModel::cyclePlaylistDisplay
                        ) {

                            Icon(
                                imageVector = when (selectedView) {
                                    PlaylistDisplay.CARD -> format_list_bulleted
                                    PlaylistDisplay.LIST -> grid_view
                                },
                                contentDescription = null
                            )
                        }


                        var showHistory by androidx.compose.runtime.remember {
                            androidx.compose.runtime.mutableStateOf(false)
                        }
                        FilledIconButton(
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            shapes = IconButtonDefaults.shapes(),
                            onClick = { showHistory = true }
                        ) {
                            Text("◷")
                        }
                        if (showHistory) {
                            val historyContext =
                                androidx.compose.ui.platform.LocalContext.current
                            val history by androidx.compose.runtime.remember {
                                vn.lobie.universemusic.data.repositories
                                    .DatastoreRepository(historyContext)
                                    .playHistory
                            }.collectAsStateWithLifecycle(initialValue = emptyList())
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { showHistory = false },
                                title = {
                                    Text(stringResource(R.string.play_history))
                                },
                                text = {
                                    Column(
                                        modifier = Modifier.verticalScroll(
                                            androidx.compose.foundation.rememberScrollState()
                                        )
                                    ) {
                                        if (history.isEmpty()) {
                                            Text(stringResource(R.string.no_play_history))
                                        }
                                        history.forEach { entry ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        showHistory = false
                                                        PlayerManager.requestPlayerOpen()
                                                        PlayerManager.playMix(
                                                            vn.lobie.universemusic.models.Song(
                                                                youtubeId = entry[0],
                                                                title = entry.getOrElse(1) { "" },
                                                                artists = entry.getOrElse(2) { "" },
                                                                thumbnailHref = entry.getOrElse(3) { "" }
                                                            )
                                                        )
                                                    }
                                                    .padding(vertical = 8.dp),
                                                verticalAlignment =
                                                    androidx.compose.ui.Alignment.CenterVertically
                                            ) {
                                                AsyncImage(
                                                    model = entry.getOrElse(3) { "" },
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .width(48.dp)
                                                        .height(48.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                )
                                                Column(
                                                    modifier = Modifier.padding(start = 12.dp)
                                                ) {
                                                    Text(
                                                        entry.getOrElse(1) { "" },
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        entry.getOrElse(2) { "" },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                },
                                confirmButton = {}
                            )
                        }

                        FilledIconButton(
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            shapes = IconButtonDefaults.shapes(),
                            onClick = openSettings
                        ) {
                            Icon(
                                imageVector = settings,
                                contentDescription = null
                            )
                        }
                    }

                },
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButton = {
            val loggedIn = uiState.screenState as? ScreenState.LoggedIn
            if (loggedIn?.isLoggedIn == true) {
                MaterialUButton(
                    modifier = Modifier.padding(bottom = fabBottomPadding),
                    onClick = {
                        createPlaylistOpen = true
                    },
                    icon = add,
                    text = stringResource(R.string.create_playlist)
                )
            }
        },
        contentWindowInsets = WindowInsets(0.dp),
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            when (uiState.screenState) {
                is ScreenState.LoggedIn -> {
                    val loggedIn = uiState.screenState
                    val playlists = loggedIn.playlistInfos.filter { !it.hidden }
                    val pullToRefreshState = rememberPullToRefreshState()


                    if (playlists.isEmpty()) {
                        Text(
                            stringResource(R.string.no_playlists),
                            textAlign = TextAlign.Center
                        )
                    } else {
                        PullToRefreshBox(
                            isRefreshing = uiState.isRefreshing,
                            state = pullToRefreshState,
                            indicator = {
                                PullToRefreshDefaults.LoadingIndicator(
                                    state = pullToRefreshState,
                                    isRefreshing = uiState.isRefreshing,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .offset(y = paddingValues.calculateTopPadding())
                                )
                            },
                            onRefresh = homeViewModel::refreshPlaylists
                        ) {
                            val topbar: @Composable () -> Unit = {
                                Column {
                                    DashboardShelves(
                                        shelves = uiState.shelves,
                                        loading = uiState.shelvesLoading
                                    )
                                    Text(
                                        stringResource(R.string.your_playlists),
                                        style = MaterialTheme.typography.titleLarge,
                                        modifier = Modifier.padding(
                                            start = 16.dp, end = 16.dp,
                                            top = 8.dp, bottom = 4.dp
                                        )
                                    )
                                }
                            }
                            if (uiState.playlistDisplay == PlaylistDisplay.CARD) {
                                GridPlaylistView(
                                    paddingValues = paddingValues,
                                    playlists = playlists,
                                    onPlaylistPressed = onPlaylistPressed,
                                    homeViewModel = homeViewModel,
                                    topbar = topbar
                                )
                            } else if (uiState.playlistDisplay == PlaylistDisplay.LIST) {
                                ListPlaylistView(
                                    paddingValues = paddingValues,
                                    playlists = playlists,
                                    onPlaylistPressed = onPlaylistPressed,
                                    topbar = topbar
                                )
                            }
                        }
                    }
                }

                ScreenState.Loading -> LoadingAnimation()
                is ScreenState.Error -> ErrorMessage(
                    ex = uiState.screenState.exception,
                    onRetry = homeViewModel::getPlaylists
                )

            }
            if (createPlaylistOpen) {
                PlaylistCreationBottomSheet(
                    onClose = { createPlaylistOpen = false },
                    onConfirm = { title, description, privacy ->
                        homeViewModel.createPlaylist(title, description, privacy)
                        createPlaylistOpen = false
                    })

            }
        }
    }

}

@Composable
fun GridPlaylistView(
    paddingValues: PaddingValues,
    playlists: List<PlaylistInfo>,
    onPlaylistPressed: (PlaylistInfo) -> Unit,
    homeViewModel: HomeViewModel,
    topbar: @Composable (() -> Unit),
) {
    LazyVerticalGrid(
        modifier = Modifier.fillMaxSize(),
        columns = GridCells.Adaptive(minSize = 150.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(
            top = paddingValues.calculateTopPadding() + 8.dp,
            bottom = Constants.Ui.SCROLLABLE_BOTTOM_PADDING,
            end = 8.dp,
            start = 8.dp
        )

    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            topbar()
        }
        itemsIndexed(
            items = playlists,
            key = { index, playlist ->
                ComposeHelper.getLazyKey(
                    playlist,
                    playlist.id,
                    index
                )
            }
        ) { _, playlist ->
            PlaylistCard(
                playlistInfo = playlist,
                onClicked = { onPlaylistPressed(playlist) },
                onPlay = {
                    homeViewModel.playPlaylist(
                        playlist,
                        shuffle = false
                    )
                },
                onShuffle = {
                    homeViewModel.playPlaylist(
                        playlist,
                        shuffle = true
                    )
                },
                onHide = { homeViewModel.hidePlaylist(playlist) },
                onDelete = { homeViewModel.deletePlaylist(playlist) },
                onRemoveFromLibrary = {
                    homeViewModel.removeFromLibrary(playlist)
                }
            )
        }
    }
}


@Composable
fun ListPlaylistView(
    paddingValues: PaddingValues,
    playlists: List<PlaylistInfo>,
    onPlaylistPressed: (PlaylistInfo) -> Unit,
    topbar: @Composable (() -> Unit),
) {
    LazyVerticalGrid(
        modifier = Modifier.fillMaxSize(),
        columns = GridCells.Adaptive(minSize = 300.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(
            top = paddingValues.calculateTopPadding() + 8.dp,
            bottom = Constants.Ui.SCROLLABLE_BOTTOM_PADDING,
            end = 8.dp,
            start = 8.dp
        )

    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            topbar()
        }
        itemsIndexed(
            items = playlists,
            key = { index, playlist ->
                ComposeHelper.getLazyKey(
                    playlist,
                    playlist.id,
                    index
                )
            }
        ) { _, playlist ->
            PlaylistListItem(
                playlistInfo = playlist,
                onClick = { onPlaylistPressed(playlist) },
            )
        }
    }

}



@Composable
fun DashboardShelves(
    shelves: List<HomeShelf>,
    loading: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        val hour = java.util.Calendar.getInstance()
            .get(java.util.Calendar.HOUR_OF_DAY)
        Text(
            text = stringResource(
                when (hour) {
                    in 5..11 -> R.string.good_morning
                    in 12..17 -> R.string.good_afternoon
                    else -> R.string.good_evening
                }
            ),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        if (loading && shelves.isEmpty()) {
            Text(
                stringResource(R.string.loading_recommendations),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        var selectedMood by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf<String?>(null)
        }
        // Fixed tag cards: always present, no cache/load needed
        // (slow on Android 7). Tapping a tag loads every song
        // related to it in one full list.
        val fixedTags = listOf(
            "K-Pop" to "kpop hits", "US-UK" to "us uk top hits",
            "V-Pop" to "vpop hits", "Nhạc trẻ" to "nhạc trẻ việt nam",
            "Ballad" to "ballad việt", "EDM" to "edm hits",
            "Remix" to "nhạc remix việt", "Lo-fi" to "lofi chill",
            "Acoustic" to "acoustic việt", "Rap Việt" to "rap việt",
            "Hip-hop" to "hip hop hits", "R&B" to "rnb hits",
            "Rock" to "rock hits", "Indie" to "indie việt",
            "Nhạc phim" to "nhạc phim việt", "Bolero" to "bolero",
            "Nhạc vàng" to "nhạc vàng", "Dân ca" to "dân ca việt",
            "J-Pop" to "jpop hits", "C-Pop" to "cpop hits",
            "Latin" to "latin hits", "Jazz" to "jazz",
            "Piano" to "piano không lời", "Workout" to "workout music",
            "Thư giãn" to "nhạc thư giãn", "Tập trung" to "focus music"
        )
        var tagSongs by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf<List<vn.lobie.universemusic.models.Song>>(emptyList())
        }
        var tagLoading by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf(false)
        }
        androidx.compose.runtime.LaunchedEffect(selectedMood) {
            val tag = fixedTags.firstOrNull { it.first == selectedMood }
            if (tag == null) {
                tagSongs = emptyList()
                return@LaunchedEffect
            }
            tagLoading = true
            tagSongs = runCatching {
                vn.lobie.universemusic.data.datasources.SongDataSource()
                    .search(tag.second)
            }.onFailure {
                vn.lobie.universemusic.core.helpers.LogHelper.printe(
                    "Tag search failed: ${it.message}"
                )
            }.getOrDefault(emptyList()).ifEmpty {
                runCatching {
                    vn.lobie.universemusic.core.youtube.YoutubeDataExtractor
                        .extractSearchResults(
                            vn.lobie.universemusic.core.youtube
                                .YoutubeApiClient.search(tag.second)
                        )
                }.getOrDefault(emptyList())
            }.ifEmpty {
                // Search returned nothing: fall back to songs
                // already on the homepage shelves.
                shelves.flatMap { it.songs }
                    .distinctBy { it.youtubeId }
            }
            tagLoading = false
        }
        run {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    androidx.compose.material3.FilterChip(
                        selected = selectedMood == null,
                        onClick = { selectedMood = null },
                        label = { Text(stringResource(R.string.all)) }
                    )
                }
                rowItemsIndexed(
                    items = fixedTags,
                    key = { _, tag -> tag.first }
                ) { _, tag ->
                    androidx.compose.material3.FilterChip(
                        selected = selectedMood == tag.first,
                        onClick = {
                            selectedMood =
                                if (selectedMood == tag.first) null
                                else tag.first
                        },
                        label = { Text(tag.first) }
                    )
                }
            }
        }
        if (selectedMood != null) {
            Text(
                selectedMood!!,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(
                    start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp
                )
            )
            if (tagLoading) {
                Text(
                    stringResource(R.string.loading_recommendations),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            tagSongs.forEach { song ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            PlayerManager.requestPlayerOpen()
                            PlayerManager.playMix(song)
                        }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = song.thumbnailHref,
                        contentDescription = song.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(56.dp)
                            .height(56.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Column(modifier = Modifier.padding(start = 12.dp)) {
                        Text(song.title, maxLines = 1)
                        Text(
                            song.artists,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        val visibleShelves = if (selectedMood == null) shelves
            else emptyList()
        visibleShelves.forEachIndexed { shelfIndex, shelf ->
            Text(
                shelf.title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(
                    start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp
                )
            )
            val personalShelf = shelf.title == "Nghe lại" ||
                shelf.title.startsWith("Gợi ý") ||
                shelf.title.startsWith("Vì bạn nghe")
            if (!personalShelf && shelfIndex % 3 == 1) {
                shelf.songs.take(4).forEach { song ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                PlayerManager.requestPlayerOpen()
                                PlayerManager.playMix(song)
                            }
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = song.thumbnailHref,
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(56.dp)
                                .height(56.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Column(
                            modifier = Modifier.padding(start = 12.dp)
                        ) {
                            Text(
                                song.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                song.artists,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rowItemsIndexed(
                    items = shelf.songs,
                    key = { index, song -> "$index-${song.youtubeId}" }
                ) { index, song ->
                    Card(
                        modifier = Modifier
                            .width(
                                if (!personalShelf &&
                                    shelfIndex % 3 == 2
                                ) 240.dp else 160.dp
                            )
                            .clickable {
                                PlayerManager.requestPlayerOpen()
                                PlayerManager.playQueue(
                                    mediaItems = shelf.songs.map { it.mediaItem },
                                    startIndex = index
                                )
                            }
                    ) {
                        Column {
                            AsyncImage(
                                model = song.thumbnailHref,
                                contentDescription = song.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(
                                        if (!personalShelf &&
                                            shelfIndex % 3 == 2
                                        ) 160.dp else 120.dp
                                    )
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Text(
                                song.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(
                                    start = 10.dp, end = 10.dp, top = 8.dp
                                )
                            )
                            Text(
                                song.artists,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(
                                    start = 10.dp, end = 10.dp, bottom = 10.dp
                                )
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
