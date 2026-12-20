package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.FavoritesSnapshot
import com.example.model.TransportState
import com.example.ui.components.AboutAppDialog
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.NasRepositoryDialog
import com.example.ui.components.SonosCastDialog
import com.example.ui.components.isIronMaidenArtist
import com.example.ui.components.prewarmBlurredBackdrop
import com.example.ui.components.resolveArtistLogoPath
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.LibrarySettingsScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.theme.SonoCastTheme
import com.example.viewmodel.PlayerViewModel
import com.example.widget.MilioP3WidgetProvider

class MainActivity : ComponentActivity() {
    private var widgetOpenNowPlayingSignal by mutableStateOf(0)
    private var widgetAutoTogglePlaySignal by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleWidgetLaunchIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            MilioP3PlayerApp(
                widgetOpenNowPlayingSignal = widgetOpenNowPlayingSignal,
                widgetAutoTogglePlaySignal = widgetAutoTogglePlaySignal
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetLaunchIntent(intent)
    }

    private fun handleWidgetLaunchIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(MilioP3WidgetProvider.EXTRA_WIDGET_OPEN_NOW_PLAYING, false)) {
            intent.removeExtra(MilioP3WidgetProvider.EXTRA_WIDGET_OPEN_NOW_PLAYING)
            widgetOpenNowPlayingSignal++
        }
        if (intent.getBooleanExtra(MilioP3WidgetProvider.EXTRA_WIDGET_AUTO_TOGGLE_PLAY, false)) {
            intent.removeExtra(MilioP3WidgetProvider.EXTRA_WIDGET_AUTO_TOGGLE_PLAY)
            widgetAutoTogglePlaySignal++
        }
    }
}

@Composable
private fun MilioP3PlayerApp(
    widgetOpenNowPlayingSignal: Int = 0,
    widgetAutoTogglePlaySignal: Int = 0,
    viewModel: PlayerViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var lastHandledOpenSignal by remember { mutableStateOf(0) }
    var lastHandledPlaySignal by remember { mutableStateOf(0) }

    LaunchedEffect(widgetOpenNowPlayingSignal, uiState.currentTrack) {
        if (widgetOpenNowPlayingSignal > lastHandledOpenSignal && uiState.currentTrack != null) {
            lastHandledOpenSignal = widgetOpenNowPlayingSignal
            viewModel.setNowPlayingExpanded(true)
        }
    }

    LaunchedEffect(widgetAutoTogglePlaySignal, uiState.currentTrack) {
        if (widgetAutoTogglePlaySignal > lastHandledPlaySignal && uiState.currentTrack != null) {
            lastHandledPlaySignal = widgetAutoTogglePlaySignal
            viewModel.togglePlayPause()
        }
    }
    val isIronMaidenThemeActive = isIronMaidenArtist(uiState.currentTrack?.artist) ||
        isIronMaidenArtist(uiState.selectedArtistFilter)
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var askedNotificationPermission by remember { mutableStateOf(false) }
    var showOnboardingNasDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    val backgroundBlurRadius by animateDpAsState(
        targetValue = if (showAboutDialog || uiState.isSonosSheetVisible) 14.dp else 0.dp,
        animationSpec = tween(durationMillis = 220),
        label = "dialog_background_blur"
    )

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.onMusicFolderSelected(treeUri)
        }
    }

    val audioFilesPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.onAudioFilesSelected(uris)
        }
    }

    val exportFavoritesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportAndLinkFavoritesBackup(uri)
        }
    }

    val importFavoritesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importFavoritesBackup(uri)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Background playback works even if notification permission is declined
    }

    // Request POST_NOTIFICATIONS gracefully on Android 13+ once playback begins
    LaunchedEffect(uiState.transportState) {
        val started = uiState.transportState == TransportState.PLAYING ||
            uiState.transportState == TransportState.TRANSITIONING
        if (started && !askedNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askedNotificationPermission = true
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPassedInitialStart by remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                if (hasPassedInitialStart) {
                    viewModel.syncLibraryInBackgroundIfIdle()
                } else {
                    hasPassedInitialStart = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.statusMessage) {
        val message = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.dismissStatusMessage()
    }

    LaunchedEffect(uiState.currentTrack?.albumArtPath) {
        if (uiState.currentTrack != null) {
            prewarmBlurredBackdrop(context, uiState.currentTrack?.albumArtPath)
        }
    }

    if (
        !uiState.isNowPlayingExpanded &&
        !uiState.isQueueVisible &&
        !uiState.isSettingsVisible &&
        (uiState.selectedArtistFilter != null ||
            uiState.selectedAlbumFilter != null ||
            uiState.selectedPlaylistId != null)
    ) {
        BackHandler {
            viewModel.navigateBackLibraryFilter()
        }
    }

    SonoCastTheme(
        isIronMaidenMode = isIronMaidenThemeActive,
        highlightColor = Color(uiState.highlightColorArgb)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
        Scaffold(
            modifier = if (backgroundBlurRadius > 0.dp) {
                Modifier.blur(
                    radius = backgroundBlurRadius,
                    edgeTreatment = BlurredEdgeTreatment.Rectangle
                )
            } else {
                Modifier
            },
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                uiState.currentTrack?.let { currentTrack ->
                    MiniPlayerBar(
                        track = currentTrack,
                        artistLogoPath = resolveArtistLogoPath(currentTrack.artist, uiState.artistLogoPaths),
                        transportState = uiState.transportState,
                        positionMs = uiState.positionMs,
                        durationMs = if (uiState.durationMs > 0L) uiState.durationMs else currentTrack.durationMs,
                        onExpand = { viewModel.setNowPlayingExpanded(true) },
                        onOpenQueue = { viewModel.setQueueVisible(true) },
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onSkipNext = { viewModel.skipNext() },
                        modifier = Modifier.navigationBarsPadding()
                    )
                }
            }
        ) { innerPadding ->
            LibraryScreen(
                uiState = uiState,
                onConnectFolder = { folderPickerLauncher.launch(null) },
                onConnectNas = { showOnboardingNasDialog = true },
                onImportFiles = {
                    audioFilesPickerLauncher.launch(arrayOf("audio/mpeg", "audio/*"))
                },
                onOpenSettings = { viewModel.setSettingsVisible(true) },
                onOpenAbout = { showAboutDialog = true },
                onOpenSonosCast = { viewModel.setSonosSheetVisible(true) },
                onSearchChange = viewModel::updateSearchQuery,
                onSortOrderChange = viewModel::setSortOrder,
                onArtistSortOrderChange = viewModel::setArtistSortOrder,
                onDisplayModeChange = viewModel::setDisplayMode,
                onFilterTabChange = viewModel::setFilterTab,
                onSelectArtist = viewModel::selectArtistFilter,
                onSelectAlbum = viewModel::selectAlbumFilter,
                onSelectPlaylist = viewModel::selectPlaylist,
                onPlaylistSortOrderChange = viewModel::setPlaylistSortOrder,
                onPlaylistTrackSortOrderChange = viewModel::setPlaylistTrackSortOrder,
                onCreatePlaylist = viewModel::createPlaylist,
                onUpdatePlaylist = viewModel::updatePlaylistDetails,
                onDeletePlaylist = viewModel::deletePlaylist,
                onAddTracksToPlaylist = viewModel::addTracksToPlaylist,
                onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
                onMoveTrackInPlaylist = viewModel::moveTrackInPlaylist,
                onToggleFavoritesFilter = viewModel::toggleFavoritesFilter,
                onToggleFavoriteArtist = viewModel::toggleFavoriteArtist,
                onToggleFavoriteAlbum = viewModel::toggleFavoriteAlbum,
                onToggleFavoriteTrack = viewModel::toggleFavoriteTrack,
                onPlayTrack = viewModel::playTrackFromList,
                onAddToQueue = viewModel::addToQueue,
                onPlayIronMaidenChronological = viewModel::playIronMaidenChronological,
                onPlayIronMaidenEncoreSetlist = viewModel::playIronMaidenEncoreSetlist,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }

        // Library & Settings Overlay
        AnimatedVisibility(
            visible = uiState.isSettingsVisible,
            enter = slideInVertically(animationSpec = spring(stiffness = 380f)) { it / 3 } + fadeIn(),
            exit = slideOutVertically(animationSpec = spring(stiffness = 420f)) { it / 3 } + fadeOut()
        ) {
            LibrarySettingsScreen(
                uiState = uiState,
                onClose = { viewModel.setSettingsVisible(false) },
                onConnectFolder = { folderPickerLauncher.launch(null) },
                onRemoveFolder = viewModel::removeMusicFolder,
                onImportFiles = {
                    audioFilesPickerLauncher.launch(arrayOf("audio/mpeg", "audio/*"))
                },
                onTestNasConnection = viewModel::testNasConnection,
                onSaveNasRepository = viewModel::saveNasRepository,
                onRemoveNasRepository = viewModel::removeNasRepository,
                onRescanAndRefreshCovers = viewModel::rescanLibraryAndCovers,
                onRefreshArtistLogos = viewModel::refreshArtistLogos,
                onHighlightColorChange = viewModel::setHighlightColorArgb,
                onResetHighlightColor = viewModel::resetHighlightColor,
                onExportFavoritesBackup = {
                    exportFavoritesLauncher.launch(FavoritesSnapshot.BACKUP_FILE_NAME)
                },
                onImportFavoritesBackup = {
                    importFavoritesLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                onUnlinkFavoritesBackup = viewModel::unlinkFavoritesBackup,
                onClearLibrary = viewModel::disconnectAllSources
            )
        }

        val isNowPlayingVisible = uiState.isNowPlayingExpanded && uiState.currentTrack != null
        val sheetEaseOut = remember { CubicBezierEasing(0.18f, 0.92f, 0.28f, 1.0f) }

        // Subtle background scrim that deepens smoothly behind the rising Now Playing deck
        AnimatedVisibility(
            visible = isNowPlayingVisible,
            enter = fadeIn(animationSpec = tween(durationMillis = 240)),
            exit = fadeOut(animationSpec = tween(durationMillis = 200))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f))
            )
        }

        // Full-screen Now Playing Deck Overlay — clean opaque glide without alpha ghosting
        AnimatedVisibility(
            visible = isNowPlayingVisible,
            enter = slideInVertically(
                animationSpec = tween(durationMillis = 320, easing = sheetEaseOut),
                initialOffsetY = { it }
            ),
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = 250, easing = sheetEaseOut),
                targetOffsetY = { it }
            )
        ) {
            NowPlayingScreen(
                uiState = uiState,
                onCollapse = { viewModel.setNowPlayingExpanded(false) },
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipPrevious = viewModel::skipPrevious,
                onSkipNext = { viewModel.skipNext() },
                onSeekTo = viewModel::seekTo,
                onStopPlayback = { viewModel.stopPlayback() },
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onVolumeChange = viewModel::setDeviceVolume,
                onToggleMute = viewModel::toggleDeviceMute,
                onPlayQueueIndex = viewModel::playFromQueueIndex,
                onRemoveFromQueue = viewModel::removeFromQueue,
                onClearQueue = viewModel::clearQueue,
                onExploreArtist = viewModel::exploreArtist,
                onExploreAlbum = viewModel::exploreAlbum,
                onToggleFavoriteTrack = viewModel::toggleFavoriteTrack,
                onToggleFavoriteArtist = viewModel::toggleFavoriteArtist,
                onToggleFavoriteAlbum = viewModel::toggleFavoriteAlbum,
                onOpenSonosCast = { viewModel.setSonosSheetVisible(true) }
            )
        }

        // Queue Overlay (only available when a track is loaded/playing)
        AnimatedVisibility(
            visible = uiState.isQueueVisible && uiState.currentTrack != null,
            enter = slideInVertically(animationSpec = spring(stiffness = 380f)) { it } + fadeIn(),
            exit = slideOutVertically(animationSpec = spring(stiffness = 420f)) { it } + fadeOut()
        ) {
            QueueScreen(
                uiState = uiState,
                onClose = { viewModel.setQueueVisible(false) },
                onPlayQueueIndex = viewModel::playFromQueueIndex,
                onRemoveFromQueue = viewModel::removeFromQueue,
                onClearQueue = viewModel::clearQueue,
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onStopPlayback = {
                    viewModel.stopPlayback()
                    viewModel.setQueueVisible(false)
                }
            )
        }
        if (showOnboardingNasDialog) {
            NasRepositoryDialog(
                initialConfig = null,
                onDismiss = { showOnboardingNasDialog = false },
                onTestConnection = viewModel::testNasConnection,
                onSave = viewModel::saveNasRepository
            )
        }
        if (showAboutDialog) {
            AboutAppDialog(
                onDismiss = { showAboutDialog = false }
            )
        }
        if (uiState.isSonosSheetVisible) {
            SonosCastDialog(
                uiState = uiState,
                onDismiss = { viewModel.setSonosSheetVisible(false) },
                onRescan = viewModel::scanSonosSpeakers,
                onSelectPhoneOutput = viewModel::selectPhoneOutput,
                onToggleSpeaker = viewModel::toggleSonosSpeakerSelection,
                onSelectAllSpeakers = viewModel::selectAllSonosSpeakers,
                onSpeakerVolumeChange = viewModel::setSonosSpeakerVolume,
                onToggleSpeakerMute = viewModel::toggleSonosSpeakerMute,
                onSyncOffsetChange = viewModel::setSonosHybridSyncOffsetMs,
                onResyncHybridNow = viewModel::resyncHybridSonosNow,
                onAddManualIp = viewModel::addManualSonosIp,
                onRemoveManualIp = viewModel::removeManualSonosIp
            )
        }
        }
    }
}
