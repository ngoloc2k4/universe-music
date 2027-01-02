package vn.lobie.universemusic.ui.screens.settings

import android.app.Application
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Row
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import vn.lobie.universemusic.BuildConfig
import vn.lobie.universemusic.R
import vn.lobie.universemusic.core.Constants
import vn.lobie.universemusic.core.DiagnosticLog
import vn.lobie.universemusic.core.DiagnosticLogServer
import vn.lobie.universemusic.ui.components.dialog.LogServerQrDialog
import vn.lobie.universemusic.core.helpers.UniverseHelper.usedFraction
import vn.lobie.universemusic.core.managers.VersionManager
import vn.lobie.universemusic.data.repositories.DatastoreRepository.PreferenceKeys
import vn.lobie.universemusic.extensions.folderDisplayPath
import vn.lobie.universemusic.models.enums.ThemeMode
import vn.lobie.universemusic.ui.components.ErrorMessage
import vn.lobie.universemusic.ui.components.LoadingAnimation
import vn.lobie.universemusic.ui.components.ScreenHeader
import vn.lobie.universemusic.ui.components.bottomsheet.CacheSizeInputBottomSheet
import vn.lobie.universemusic.ui.components.bottomsheet.DiagnosticsLogBottomSheet
import vn.lobie.universemusic.ui.components.bottomsheet.HiddenPlaylistsBottomSheet
import vn.lobie.universemusic.ui.components.bottomsheet.ThemeSelectorBottomSheet
import vn.lobie.universemusic.ui.components.bottomsheet.UpdateChannelBottomSheet
import vn.lobie.universemusic.ui.components.dialog.ConfirmDialog
import vn.lobie.universemusic.ui.components.dialog.DownloadLocationDialog
import vn.lobie.universemusic.ui.icons.autorenew
import vn.lobie.universemusic.ui.icons.brightness_auto
import vn.lobie.universemusic.ui.icons.cloud_download
import vn.lobie.universemusic.ui.icons.cloud_off
import vn.lobie.universemusic.ui.icons.dark_mode
import vn.lobie.universemusic.ui.icons.delete
import vn.lobie.universemusic.ui.icons.discord
import vn.lobie.universemusic.ui.icons.folder
import vn.lobie.universemusic.ui.icons.github
import vn.lobie.universemusic.ui.icons.history
import vn.lobie.universemusic.ui.icons.image
import vn.lobie.universemusic.ui.icons.info
import vn.lobie.universemusic.ui.icons.light_mode
import vn.lobie.universemusic.ui.icons.login
import vn.lobie.universemusic.ui.icons.logout
import vn.lobie.universemusic.ui.icons.memory
import vn.lobie.universemusic.ui.icons.sensors
import vn.lobie.universemusic.ui.icons.mobile
import vn.lobie.universemusic.ui.icons.system_update
import vn.lobie.universemusic.ui.icons.text_snippet
import vn.lobie.universemusic.ui.icons.update
import vn.lobie.universemusic.ui.icons.visibility
import vn.lobie.universemusic.ui.navigation.viewmodels.SharedViewModel
import vn.lobie.universemusic.ui.screens.settings.components.BooleanSettingItem
import vn.lobie.universemusic.ui.screens.settings.components.SettingSpacer
import vn.lobie.universemusic.ui.screens.settings.components.SettingsItem
import vn.lobie.universemusic.ui.screens.settings.components.SettingsSection


@Composable
fun SettingsScreen(
    openAuthScreen: () -> Unit,
    onBack: () -> Unit,
    application: Application,
    sharedViewModel: SharedViewModel,
    settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(sharedViewModel, application)
    )
) {
    val uiState = settingsViewModel.uiState.collectAsStateWithLifecycle().value

    // Refresh when returning to the screen
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                settingsViewModel.getSettings()
                settingsViewModel.getHiddenPlaylists()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val uriHandler = LocalUriHandler.current
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> settingsViewModel.onDownloadFolderPicked(uri) }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    ScreenHeader(
                        title = stringResource(R.string.settings),
                        onBack = onBack
                    )
                },
                scrollBehavior = scrollBehavior
            )
        },
        contentWindowInsets = WindowInsets(0.dp)
    ) { paddingValues ->
        when (val screenState = uiState.screenState) {
            ScreenState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    LoadingAnimation()
                }
            }

            is ScreenState.Error -> {
                ErrorMessage(
                    ex = screenState.exception,
                    onRetry = settingsViewModel::getSettings
                )
            }

            is ScreenState.Success -> {
                var settingsPage by androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf<String?>(null)
                }
                androidx.activity.compose.BackHandler(
                    enabled = settingsPage != null
                ) { settingsPage = null }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        // Tablet: cap and center content instead of
                        // stretching rows across the whole screen.
                        .widthIn(max = 720.dp)
                        .wrapContentWidth(androidx.compose.ui.Alignment.CenterHorizontally)
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = paddingValues.calculateTopPadding() + 8.dp,
                            bottom = Constants.Ui.SCROLLABLE_BOTTOM_PADDING + paddingValues.calculateBottomPadding()
                        ),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (settingsPage == null) {
                        SettingsItem(
                            title = stringResource(R.string.general),
                            subtitle = "",
                            leadingIcon = info,
                            onClick = { settingsPage = "general" }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.account),
                            subtitle = "",
                            leadingIcon = info,
                            onClick = { settingsPage = "account" }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.account_and_region),
                            subtitle = "",
                            leadingIcon = info,
                            onClick = { settingsPage = "region" }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.playback),
                            subtitle = "",
                            leadingIcon = info,
                            onClick = { settingsPage = "playback" }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.data_and_storage),
                            subtitle = "",
                            leadingIcon = info,
                            onClick = { settingsPage = "data" }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.cache_management),
                            subtitle = "",
                            leadingIcon = info,
                            onClick = { settingsPage = "cache" }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.updates),
                            subtitle = "",
                            leadingIcon = info,
                            onClick = { settingsPage = "updates" }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.app_info),
                            subtitle = "",
                            leadingIcon = info,
                            onClick = { settingsPage = "app_info" }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.diagnostics),
                            subtitle = "",
                            leadingIcon = info,
                            onClick = { settingsPage = "diagnostics" }
                        )
                        SettingSpacer()
                    } else {
                        SettingsItem(
                            title = "← " + stringResource(R.string.settings),
                            subtitle = "",
                            leadingIcon = info,
                            onClick = { settingsPage = null }
                        )
                        SettingSpacer()
                    }
                    if (settingsPage == "general") {
                    SettingsSection(
                        title = stringResource(R.string.general)
                    ) {
                        SettingsItem(
                            title = stringResource(R.string.theme),
                            subtitle = stringResource(
                                when (screenState.settings.themeMode) {
                                    ThemeMode.DARK -> R.string.theme_dark
                                    ThemeMode.LIGHT -> R.string.theme_light
                                    ThemeMode.SYSTEM -> R.string.theme_system
                                }
                            ),
                            leadingIcon = when (screenState.settings.themeMode) {
                                ThemeMode.DARK -> dark_mode
                                ThemeMode.LIGHT -> light_mode
                                ThemeMode.SYSTEM -> brightness_auto
                            },
                            onClick = {
                                settingsViewModel.updateShowThemeSelectorSheet(true)
                            }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.show_hidden_playlists_title),
                            subtitle = stringResource(R.string.show_hidden_playlists_description),
                            leadingIcon = visibility,
                            onClick = {
                                settingsViewModel.updateShowHiddenPlaylistsSheet(true)
                            }
                        )
                        SettingSpacer()
                        BooleanSettingItem(
                            title = stringResource(R.string.keep_screen_on_title),
                            subtitle = stringResource(R.string.keep_screen_on_title_description),
                            leadingIcon = mobile,
                            value = screenState.settings.keepScreenOn,
                            onToggle = settingsViewModel::updateKeepScreenOnSetting
                        )
                        SettingSpacer()
                        BooleanSettingItem(
                            title = stringResource(R.string.send_playback_data_title),
                            subtitle = stringResource(R.string.send_playback_data_description),
                            leadingIcon = history,
                            value = screenState.settings.sendPlaybackData,
                            onToggle = {
                                settingsViewModel.updateSetting(
                                    PreferenceKeys.SEND_PLAYBACK_DATA,
                                    it
                                )
                            }
                        )
                    }
                    }

                    SettingsSection(
                        title = stringResource(R.string.account)
                    ) {
                        if (settingsViewModel.isLoggedIn()) {
                            SettingsItem(
                                title = stringResource(R.string.log_out),
                                subtitle = stringResource(R.string.logged_in_message),
                                leadingIcon = logout,
                                onClick = settingsViewModel::logOut
                            )
                        } else {
                            SettingsItem(
                                title = stringResource(R.string.log_in),
                                subtitle = stringResource(R.string.logged_out_message),
                                leadingIcon = login,
                                onClick = openAuthScreen
                            )
                        }
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.clear_login_info),
                            subtitle = stringResource(R.string.clear_login_message),
                            leadingIcon = delete,
                            onClick = {
                                settingsViewModel.updateShowLoginClearConfirm(true)
                            }
                        )
                    }

                    if (settingsPage == "region") {
                    if (settingsPage == "account") {
                    SettingsSection(
                        title = stringResource(R.string.account_and_region)
                    ) {
                        val context = LocalContext.current
                        var showLanguageDialog by androidx.compose.runtime.remember {
                            androidx.compose.runtime.mutableStateOf(false)
                        }
                        SettingsItem(
                            title = stringResource(R.string.app_language),
                            subtitle = screenState.settings.appLanguage
                                .ifBlank { stringResource(R.string.system_default) },
                            leadingIcon = info,
                            onClick = { showLanguageDialog = true }
                        )
                        if (showLanguageDialog) {
                            val languages = listOf(
                                "" to stringResource(R.string.system_default),
                                "en" to "English", "vi" to "Tiếng Việt",
                                "zh" to "中文", "hi" to "हिन्दी",
                                "es" to "Español", "fr" to "Français",
                                "ar" to "العربية", "bn" to "বাংলা",
                                "pt" to "Português", "ru" to "Русский",
                                "ur" to "اردو", "id" to "Bahasa Indonesia",
                                "de" to "Deutsch", "ja" to "日本語",
                                "ko" to "한국어"
                            )
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { showLanguageDialog = false },
                                title = { Text(stringResource(R.string.app_language)) },
                                text = {
                                    Column(
                                        modifier = Modifier.verticalScroll(
                                            rememberScrollState()
                                        )
                                    ) {
                                        languages.forEach { (code, name) ->
                                            SettingsItem(
                                                title = name,
                                                subtitle = code,
                                                leadingIcon = info,
                                                onClick = {
                                                    settingsViewModel.updateSetting(
                                                        PreferenceKeys.APP_LANGUAGE, code
                                                    )
                                                    application.getSharedPreferences(
                                                        "app_locale",
                                                        android.content.Context.MODE_PRIVATE
                                                    ).edit()
                                                        .putString("language", code)
                                                        .apply()
                                                    showLanguageDialog = false
                                                    (context as? android.app.Activity)
                                                        ?.recreate()
                                                }
                                            )
                                        }
                                    }
                                },
                                confirmButton = {}
                            )
                        }
                        SettingSpacer()
                        var showCountryDialog by androidx.compose.runtime.remember {
                            androidx.compose.runtime.mutableStateOf(false)
                        }
                        SettingsItem(
                            title = stringResource(R.string.content_country),
                            subtitle = screenState.settings.contentCountry
                                .ifBlank { stringResource(R.string.system_default) },
                            leadingIcon = info,
                            onClick = { showCountryDialog = true }
                        )
                        if (showCountryDialog) {
                            val countries = listOf(
                                "", "VN", "US", "GB", "JP", "KR", "CN",
                                "IN", "ID", "TH", "PH", "MY", "SG", "AU",
                                "CA", "DE", "FR", "ES", "IT", "BR", "MX",
                                "RU", "TR", "AE", "SA", "EG", "NG", "ZA",
                                "AR", "CL", "CO", "PL", "NL", "SE", "NO",
                                "DK", "FI", "UA", "PK", "BD", "LK", "NP",
                                "MM", "KH", "LA", "TW", "HK"
                            )
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { showCountryDialog = false },
                                title = { Text(stringResource(R.string.content_country)) },
                                text = {
                                    Column(
                                        modifier = Modifier.verticalScroll(
                                            rememberScrollState()
                                        )
                                    ) {
                                        countries.forEach { code ->
                                            SettingsItem(
                                                title = if (code.isBlank())
                                                    stringResource(R.string.system_default)
                                                else java.util.Locale("", code)
                                                    .getDisplayCountry(),
                                                subtitle = code,
                                                leadingIcon = info,
                                                onClick = {
                                                    settingsViewModel.updateSetting(
                                                        PreferenceKeys.CONTENT_COUNTRY, code
                                                    )
                                                    showCountryDialog = false
                                                }
                                            )
                                        }
                                    }
                                },
                                confirmButton = {}
                            )
                        }
                    }
                    }
                    }

                    if (settingsPage == "playback") {
                    SettingsSection(
                        title = stringResource(R.string.playback)
                    ) {
                        BooleanSettingItem(
                            title = stringResource(R.string.enable_audio_offload),
                            subtitle = stringResource(R.string.audio_offload_subtitle),
                            leadingIcon = memory,
                            value = screenState.settings.useAudioOffload,
                            onToggle = settingsViewModel::updateAudioOffloadSetting
                        )
                        SettingSpacer()
                        BooleanSettingItem(
                            title = stringResource(R.string.normalize_audio),
                            subtitle = stringResource(R.string.normalize_audio_subtitle),
                            leadingIcon = memory,
                            value = screenState.settings.normalizeAudio,
                            onToggle = {
                                settingsViewModel.updateSetting(
                                    PreferenceKeys.NORMALIZE_AUDIO, it
                                )
                                vn.lobie.universemusic.core.managers.PlayerManager
                                    .applyAudioSettings(
                                        it, screenState.settings.volumeDb
                                    )
                            }
                        )
                        SettingSpacer()
                        BooleanSettingItem(
                            title = stringResource(R.string.infinite_play),
                            subtitle = stringResource(R.string.infinite_play_subtitle),
                            leadingIcon = memory,
                            value = screenState.settings.infinitePlay,
                            onToggle = {
                                settingsViewModel.updateSetting(
                                    PreferenceKeys.INFINITE_PLAY, it
                                )
                            }
                        )
                        SettingSpacer()
                        SettingsItem(
                            leadingIcon = info,
                            onClick = {},
                            title = stringResource(R.string.crossfade),
                            subtitle = if (
                                screenState.settings.crossfadeSeconds == 0
                            ) {
                                stringResource(R.string.crossfade_off)
                            } else {
                                "${screenState.settings.crossfadeSeconds}s"
                            }
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement =
                                Arrangement.SpaceEvenly
                        ) {
                            listOf(0, 5, 6, 7, 8, 9, 10).forEach { sec ->
                                androidx.compose.material3.FilterChip(
                                    selected = screenState.settings
                                        .crossfadeSeconds == sec,
                                    onClick = {
                                        settingsViewModel.updateSetting(
                                            PreferenceKeys.CROSSFADE_SECONDS,
                                            sec
                                        )
                                    },
                                    label = {
                                        Text(
                                            if (sec == 0) "Off"
                                            else "${sec}s"
                                        )
                                    }
                                )
                            }
                        }
                        SettingSpacer()
                        var sourcesExpanded by remember {
                            mutableStateOf(false)
                        }
                        SettingsItem(
                            title = stringResource(R.string.sources),
                            subtitle = stringResource(R.string.sources_subtitle),
                            leadingIcon = sensors,
                            onClick = { sourcesExpanded = !sourcesExpanded }
                        )
                        if (sourcesExpanded) {
                            androidx.compose.ui.window.Dialog(
                                onDismissRequest = { sourcesExpanded = false }
                            ) {
                                androidx.compose.material3.Surface(
                                    shape = androidx.compose.foundation.shape
                                        .RoundedCornerShape(24.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 640.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .verticalScroll(rememberScrollState())
                                            .padding(vertical = 12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp),
                                            horizontalArrangement =
                                                Arrangement.SpaceBetween,
                                            verticalAlignment =
                                                Alignment.CenterVertically
                                        ) {
                                            Text(
                                                stringResource(R.string.sources),
                                                style = MaterialTheme.typography
                                                    .titleLarge
                                            )
                                            TextButton(
                                                onClick = {
                                                    sourcesExpanded = false
                                                }
                                            ) {
                                                Text(stringResource(R.string.close))
                                            }
                                        }
                        val sourceRows = listOf(
                            Triple("youtube_music", R.string.source_youtube_music, screenState.settings.sourceYoutubeMusic to PreferenceKeys.SOURCE_YOUTUBE_MUSIC),
                            Triple("youtube", R.string.source_youtube, screenState.settings.sourceYoutube to PreferenceKeys.SOURCE_YOUTUBE),
                            Triple("invidious", R.string.source_invidious, screenState.settings.sourceInvidious to PreferenceKeys.SOURCE_INVIDIOUS),
                            Triple("lrclib", R.string.lyrics_lrclib, screenState.settings.lyricsLrclib to PreferenceKeys.LYRICS_LRCLIB),
                            Triple("better", R.string.lyrics_better, screenState.settings.lyricsBetterLyrics to PreferenceKeys.LYRICS_BETTER),
                            Triple("captions", R.string.lyrics_captions, screenState.settings.lyricsYoutubeCaptions to PreferenceKeys.LYRICS_CAPTIONS),
                            Triple("ovh", R.string.lyrics_ovh, screenState.settings.lyricsOvh to PreferenceKeys.LYRICS_OVH),
                            Triple("genius", R.string.lyrics_genius, screenState.settings.lyricsGenius to PreferenceKeys.LYRICS_GENIUS),
                            Triple("piped", R.string.source_piped, screenState.settings.sourcePiped to PreferenceKeys.SOURCE_PIPED),
                            Triple("sponsorblock", R.string.source_sponsorblock, screenState.settings.sourceSponsorBlock to PreferenceKeys.SOURCE_SPONSORBLOCK),
                        )
                        val order = vn.lobie.universemusic.core
                            .SourceOrderLogic.completeOrder(
                                screenState.settings.sourceOrder
                                    .split(",").map { it.trim() },
                                sourceRows.map { it.first },
                            )
                        var checkResults by remember {
                            mutableStateOf<Map<String, String>>(emptyMap())
                        }
                        val checkScope = rememberCoroutineScope()
                        SettingsItem(
                            title = stringResource(R.string.check_sources),
                            subtitle = stringResource(R.string.check_sources_subtitle),
                            leadingIcon = sensors,
                            onClick = {
                                checkResults = order.associateWith { "…" }
                                checkScope.launch {
                                    checkResults = order.associateWith { key ->
                                        val started = System.currentTimeMillis()
                                        val ok = runCatching {
                                            kotlinx.coroutines.withContext(
                                                kotlinx.coroutines.Dispatchers.IO
                                            ) {
                                                val request = okhttp3.Request.Builder()
                                                    .url(
                                                vn.lobie.universemusic.core
                                                    .SourceOrderLogic
                                                    .checkUrl(key) ?: ""
                                            )
                                                    .header("User-Agent", "UniverseMusic")
                                                    .build()
                                                vn.lobie.universemusic.core
                                                    .UniverseHttpClient.client
                                                    .newCall(request).execute()
                                                    .use { it.code < 500 }
                                            }
                                        }.getOrDefault(false)
                                        if (ok) {
                                            "✓ ${System.currentTimeMillis() - started}ms"
                                        } else {
                                            "✗"
                                        }
                                    }
                                }
                            }
                        )
                        order.forEachIndexed { index, key ->
                            val row = sourceRows.first { it.first == key }
                            BooleanSettingItem(
                                title = "${index + 1}. " +
                                    stringResource(row.second) +
                                    (checkResults[key]?.let { "  $it" } ?: ""),
                                subtitle = stringResource(R.string.source_priority_hint),
                                leadingIcon = memory,
                                value = row.third.first,
                                onToggle = {
                                    settingsViewModel.updateSetting(
                                        row.third.second, it
                                    )
                                }
                            )
                            Row(
                                modifier = Modifier.padding(
                                    start = 16.dp, end = 16.dp
                                )
                            ) {
                                TextButton(
                                    onClick = {
                                        if (index > 0) {
                                            val newOrder = order.toMutableList()
                                            newOrder[index] = order[index - 1]
                                            newOrder[index - 1] = key
                                            settingsViewModel.updateSetting(
                                                PreferenceKeys.SOURCE_ORDER,
                                                newOrder.joinToString(",")
                                            )
                                        }
                                    }
                                ) { Text("↑") }
                                TextButton(
                                    onClick = {
                                        if (index < order.lastIndex) {
                                            val newOrder = order.toMutableList()
                                            newOrder[index] = order[index + 1]
                                            newOrder[index + 1] = key
                                            settingsViewModel.updateSetting(
                                                PreferenceKeys.SOURCE_ORDER,
                                                newOrder.joinToString(",")
                                            )
                                        }
                                    }
                                ) { Text("↓") }
                            }
                        }
                                    }
                                }
                            }
                        }
                        if (screenState.settings.normalizeAudio) {
                        SettingSpacer()
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            Text(
                                stringResource(
                                    R.string.volume_db,
                                    screenState.settings.volumeDb
                                )
                            )
                            androidx.compose.material3.Slider(
                                value = screenState.settings.volumeDb.toFloat(),
                                onValueChange = { value ->
                                    val db = value.toInt()
                                    settingsViewModel.updateSetting(
                                        PreferenceKeys.VOLUME_DB, db
                                    )
                                    vn.lobie.universemusic.core.managers.PlayerManager
                                        .applyAudioSettings(
                                            screenState.settings.normalizeAudio, db
                                        )
                                },
                                valueRange = -12f..12f,
                                steps = 23
                            )
                        }
                        }
                    }
                    }

                    if (settingsPage == "data") {
                    SettingsSection(
                        title = stringResource(R.string.data_and_storage)
                    ) {
                        BooleanSettingItem(
                            title = stringResource(R.string.offline_mode_title),
                            subtitle = stringResource(R.string.offline_mode_description),
                            leadingIcon = cloud_off,
                            value = screenState.settings.offlineMode,
                            onToggle = settingsViewModel::updateOfflineModeSetting
                        )
                        SettingSpacer()
                        BooleanSettingItem(
                            title = stringResource(R.string.download_on_metered_title),
                            subtitle = stringResource(R.string.download_on_metered_description),
                            leadingIcon = cloud_download,
                            value = screenState.settings.downloadOnMetered,
                            onToggle = {
                                settingsViewModel.updateSetting(
                                    PreferenceKeys.DOWNLOAD_ON_METERED,
                                    it
                                )
                            }
                        )
                        SettingSpacer()
                        val downloadLocation =
                            runCatching { screenState.settings.downloadLocation?.folderDisplayPath() }.getOrNull()
                                ?: stringResource(R.string.internal)
                        SettingsItem(
                            title = stringResource(R.string.change_download_location),
                            subtitle = stringResource(
                                R.string.current_location,
                                downloadLocation
                            ),
                            leadingIcon = folder,
                            onClick = {
                                settingsViewModel.updateShowDownloadLocationDialog(true)
                            }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.delete_downloads),
                            subtitle = stringResource(
                                R.string.downloads_audio_used,
                                Formatter.formatShortFileSize(
                                    application,
                                    uiState.downloadsUsage.audioBytes
                                )
                            ) + " ${stringResource(R.string.dot)} " + stringResource(
                                R.string.downloads_images_used,
                                Formatter.formatShortFileSize(
                                    application,
                                    uiState.downloadsUsage.imageBytes
                                )
                            ),
                            leadingIcon = delete,
                            onClick = {
                                settingsViewModel.updateShowDownloadDeleteConfirm(true)
                            }
                        )
                    }
                    }

                    if (settingsPage == "cache") {
                    SettingsSection(
                        title = stringResource(R.string.cache_management)
                    ) {
                        SettingsItem(
                            title = stringResource(R.string.exoplayer_cache_title),
                            subtitle = stringResource(
                                R.string.cache_used_state,
                                Formatter.formatShortFileSize(
                                    application,
                                    uiState.audioCacheUsed
                                ),
                                screenState.settings.exoPlayerCacheSizeMB
                            ),
                            leadingIcon = memory,
                            progress = usedFraction(
                                usedBytes = uiState.audioCacheUsed,
                                limitMB = screenState.settings.exoPlayerCacheSizeMB
                            ),
                            onClick = {
                                settingsViewModel.updateShowCacheSizeInputSheet(
                                    true,
                                    CacheType.AUDIO
                                )
                            }
                        )
                        SettingSpacer()

                        SettingsItem(
                            title = stringResource(R.string.thumbnail_cache_title),
                            subtitle = stringResource(
                                R.string.cache_used_state,
                                Formatter.formatShortFileSize(
                                    application,
                                    uiState.thumbnailCacheUsed
                                ),
                                screenState.settings.thumbnailCacheSizeMB
                            ),
                            leadingIcon = image,
                            progress = usedFraction(
                                usedBytes = uiState.thumbnailCacheUsed,
                                limitMB = screenState.settings.thumbnailCacheSizeMB
                            ),
                            onClick = {
                                settingsViewModel.updateShowCacheSizeInputSheet(
                                    true,
                                    CacheType.THUMBNAIL
                                )
                            }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.clear_cache),
                            subtitle = stringResource(R.string.clear_cache_message),
                            leadingIcon = delete,
                            onClick = {
                                settingsViewModel.updateShowCacheClearConfirm(true)
                            }
                        )
                    }
                    }

                    if (BuildConfig.UPDATER_ENABLED) {
                    if (settingsPage == "updates") {
                        SettingsSection(
                            title = stringResource(R.string.updates)
                        ) {
                            SettingsItem(
                                title = stringResource(R.string.check_for_updates),
                                subtitle = stringResource(R.string.check_update_setting_description),
                                leadingIcon = update,
                                onClick = settingsViewModel::checkForUpdates
                            )
                            SettingSpacer()
                            BooleanSettingItem(
                                title = stringResource(R.string.auto_update_title),
                                subtitle = stringResource(R.string.auto_update_subtitle),
                                leadingIcon = autorenew,
                                value = screenState.settings.updateChecking,
                                onToggle = {
                                    settingsViewModel.updateSetting(
                                        PreferenceKeys.AUTO_UPDATE,
                                        it
                                    )
                                }
                            )
                            SettingSpacer()

                            SettingsItem(
                                title = stringResource(R.string.change_update_channel),
                                subtitle = stringResource(
                                    R.string.current_update_channel_body,
                                    screenState.settings.updateChannel
                                ),
                                leadingIcon = system_update,
                                onClick = {
                                    settingsViewModel.updateShowUpdateChannelSheet(true)
                                }
                            )
                        }
                    }
                    }

                    if (settingsPage == "app_info") {
                    SettingsSection(
                        title = stringResource(R.string.app_info)
                    ) {
                        SettingsItem(
                            title = stringResource(R.string.current_version),
                            subtitle = VersionManager.getVersionName(),
                            leadingIcon = info,
                            onClick = { }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.github_setting_item_title),
                            subtitle = stringResource(R.string.github_setting_item_subtitle),
                            leadingIcon = github,
                            onClick = { runCatching { uriHandler.openUri(Constants.Url.Github.REPO) } }
                        )
                        SettingSpacer()
                        SettingsItem(
                            title = stringResource(R.string.discord_setting_item_title),
                            subtitle = stringResource(R.string.discord_setting_item_subtitle),
                            leadingIcon = discord,
                            onClick = { runCatching { uriHandler.openUri(Constants.Url.DISCORD_INVITE) } }
                        )
                    }
                    }

                    run {
                    if (settingsPage == "diagnostics") {
                        SettingsSection(
                            title = stringResource(R.string.diagnostics)
                        ) {
                            SettingsItem(
                                title = stringResource(R.string.show_logs),
                                subtitle = stringResource(R.string.view_the_recorded_diagnostics_logs),
                                leadingIcon = text_snippet,
                                onClick = {
                                    settingsViewModel.updateShowDiagnosticsLogsSheet(true)
                                }
                            )
                            SettingSpacer()
                            val logServerUrl by DiagnosticLogServer.url
                                .collectAsStateWithLifecycle()
                            val logPublicUrl by DiagnosticLogServer.publicUrl
                                .collectAsStateWithLifecycle()
                            val logDisplayUrl = logPublicUrl ?: logServerUrl
                            var showLogQr by androidx.compose.runtime.remember {
                                androidx.compose.runtime.mutableStateOf(false)
                            }
                            var qrLogUrl by androidx.compose.runtime.remember {
                                androidx.compose.runtime.mutableStateOf<String?>(null)
                            }
                            val clipboard = androidx.compose.ui.platform
                                .LocalClipboardManager.current
                            BooleanSettingItem(
                                title = stringResource(R.string.live_log_server),
                                subtitle = logDisplayUrl
                                    ?: stringResource(R.string.live_log_server_subtitle),
                                leadingIcon = text_snippet,
                                value = logServerUrl != null,
                                onToggle = { enabled ->
                                    DiagnosticLogServer.setEnabled(application, enabled)
                                }
                            )
                            listOfNotNull(
                                logServerUrl?.let {
                                    stringResource(R.string.copy_log_address_local) to it
                                },
                                logPublicUrl?.let {
                                    stringResource(R.string.copy_log_address_online) to it
                                }
                            ).forEach { (label, url) ->
                                SettingSpacer()
                                SettingsItem(
                                    title = label,
                                    subtitle = url,
                                    leadingIcon = text_snippet,
                                    onClick = {
                                        clipboard.setText(
                                            androidx.compose.ui.text.AnnotatedString(url)
                                        )
                                        android.widget.Toast.makeText(
                                            application,
                                            R.string.log_address_copied,
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                )
                                SettingSpacer()
                                SettingsItem(
                                    title = stringResource(R.string.show_log_qr),
                                    subtitle = url,
                                    leadingIcon = text_snippet,
                                    onClick = {
                                        qrLogUrl = url
                                        showLogQr = true
                                    }
                                )
                            }
                            if (showLogQr && qrLogUrl != null) {
                                LogServerQrDialog(
                                    url = qrLogUrl!!,
                                    onDismiss = { showLogQr = false }
                                )
                            }
                        }
                    }
                    }

                    if (uiState.showThemeSelectorSheet) {
                        ThemeSelectorBottomSheet(
                            selectedOption = screenState.settings.themeMode,
                            onChange = {
                                settingsViewModel.updateSetting(
                                    PreferenceKeys.THEME_MODE,
                                    it.name
                                )
                            },
                            onClose = {
                                settingsViewModel.updateShowThemeSelectorSheet(false)
                            }
                        )
                    } else if (uiState.showUpdateChannelSheet) {
                        UpdateChannelBottomSheet(
                            selectedOption = screenState.settings.updateChannel,
                            onChange = {
                                settingsViewModel.updateSetting(
                                    PreferenceKeys.UPDATE_CHANNEL,
                                    it.toString()
                                )
                            },
                            onClose = {
                                settingsViewModel.updateShowUpdateChannelSheet(false)
                            }
                        )
                    } else if (uiState.showDownloadDeleteConfirm) {
                        ConfirmDialog(
                            title = stringResource(R.string.download_clear_confirm_title),
                            text = stringResource(R.string.download_clear_confirm_text),
                            onConfirm = {
                                settingsViewModel.clearDownloads()
                                settingsViewModel.updateShowDownloadDeleteConfirm(false)
                            },
                            onDismiss = {
                                settingsViewModel.updateShowDownloadDeleteConfirm(false)
                            }
                        )
                    } else if (uiState.showCacheSizeInputSheet) {
                        val initialSize = when (uiState.cacheTypeForInput) {
                            CacheType.AUDIO -> screenState.settings.exoPlayerCacheSizeMB
                            CacheType.THUMBNAIL -> screenState.settings.thumbnailCacheSizeMB
                        }
                        CacheSizeInputBottomSheet(
                            cacheType = uiState.cacheTypeForInput,
                            initialSizeMB = initialSize,
                            onConfirm = { sizeMB ->
                                settingsViewModel.saveCacheSize(
                                    sizeMB,
                                    uiState.cacheTypeForInput
                                )
                            }
                        )
                    } else if (uiState.showCacheClearConfirm) {
                        ConfirmDialog(
                            title = stringResource(R.string.clear_cache),
                            text = stringResource(R.string.clear_cache_message),
                            onConfirm = {
                                settingsViewModel.clearCache()
                                settingsViewModel.updateShowCacheClearConfirm(false)
                            },
                            onDismiss = {
                                settingsViewModel.updateShowCacheClearConfirm(false)
                            }
                        )
                    } else if (uiState.showLoginClearConfirm) {
                        ConfirmDialog(
                            title = stringResource(R.string.clear_login_info),
                            text = stringResource(R.string.clear_login_confirm_message),
                            onConfirm = {
                                settingsViewModel.clearLogins()
                                settingsViewModel.updateShowLoginClearConfirm(false)
                            },
                            onDismiss = {
                                settingsViewModel.updateShowLoginClearConfirm(false)
                            }
                        )
                    } else if (uiState.showHiddenPlaylistsSheet) {
                        HiddenPlaylistsBottomSheet(
                            playlists = uiState.hiddenPlaylists,
                            onUnhidePlaylist = { settingsViewModel.unhidePlaylist(it) },
                            onDismiss = { settingsViewModel.updateShowHiddenPlaylistsSheet(false) }
                        )
                    } else if (uiState.showDiagnosticsLogsSheet) {
                        DiagnosticsLogBottomSheet(
                            onExport = { DiagnosticLog.share(application) },
                            onClear = { DiagnosticLog.clear() },
                            onDismiss = {
                                settingsViewModel.updateShowDiagnosticsLogsSheet(false)
                            }
                        )
                    } else if (uiState.showDownloadLocationDialog) {
                        DownloadLocationDialog(
                            onConfirm = {
                                folderPicker.launch(screenState.settings.downloadLocation)
                                settingsViewModel.updateShowDownloadLocationDialog(false)
                            },
                            onReset = {
                                settingsViewModel.resetDownloadLocation()
                                settingsViewModel.updateShowDownloadLocationDialog(false)
                            },
                            onDismiss = {
                                settingsViewModel.updateShowDownloadLocationDialog(false)
                            }
                        )
                    }
                }
            }
        }
    }


}
