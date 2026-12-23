package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.ArrowBack
import androidx.compose.material.icons.sharp.AudioFile
import androidx.compose.material.icons.sharp.Close
import androidx.compose.material.icons.sharp.CreateNewFolder
import androidx.compose.material.icons.sharp.DeleteSweep
import androidx.compose.material.icons.sharp.Dns
import androidx.compose.material.icons.sharp.Edit
import androidx.compose.material.icons.sharp.FileDownload
import androidx.compose.material.icons.sharp.FileUpload
import androidx.compose.material.icons.sharp.Folder
import androidx.compose.material.icons.sharp.ImageSearch
import androidx.compose.material.icons.sharp.LinkOff
import androidx.compose.material.icons.sharp.Palette
import androidx.compose.material.icons.sharp.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.NasConnectionTestResult
import com.example.model.NasProtocol
import com.example.model.NasRepositoryConfig
import com.example.ui.components.HighlightColorWheelPicker
import com.example.ui.components.MetalHornsIcon
import com.example.ui.components.NasRepositoryDialog
import com.example.ui.components.formatColorHex
import com.example.ui.components.resolveAccentPresetName
import com.example.viewmodel.PlayerUiState

@Composable
fun LibrarySettingsScreen(
    uiState: PlayerUiState,
    onClose: () -> Unit,
    onConnectFolder: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onImportFiles: () -> Unit,
    onTestNasConnection: suspend (
        serverUrl: String,
        remotePath: String,
        username: String,
        password: String,
        protocol: NasProtocol,
        existingRepoId: String?
    ) -> NasConnectionTestResult,
    onSaveNasRepository: (
        existingRepoId: String?,
        name: String,
        serverUrl: String,
        remotePath: String,
        username: String,
        password: String,
        protocol: NasProtocol
    ) -> Unit,
    onRemoveNasRepository: (String) -> Unit,
    onRescanAndRefreshCovers: () -> Unit,
    onRefreshArtistLogos: () -> Unit,
    onHighlightColorChange: (Int) -> Unit,
    onResetHighlightColor: () -> Unit,
    onExportFavoritesBackup: () -> Unit,
    onImportFavoritesBackup: () -> Unit,
    onUnlinkFavoritesBackup: () -> Unit,
    onClearLibrary: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var isColorWheelExpanded by remember { mutableStateOf(false) }
    var showNasDialog by remember { mutableStateOf(false) }
    var editingNasConfig by remember { mutableStateOf<NasRepositoryConfig?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Sharp.ArrowBack,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Library & Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.app_name).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (uiState.isDiscoveringInBackground) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_scanning_banner")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = uiState.scanStatusText ?: "Scanning library in background…",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${uiState.tracks.size} found",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(1.dp)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                            }
                        }
                    }
                }

                // Library Overview Stats
                item {
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "LIBRARY OVERVIEW",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                StatColumn(
                                    value = uiState.tracks.size.toString(),
                                    label = "Tracks"
                                )
                                StatColumn(
                                    value = uiState.connectedFolderUris.size.toString(),
                                    label = "Folders"
                                )
                                StatColumn(
                                    value = uiState.nasRepositories.size.toString(),
                                    label = "NAS"
                                )
                                StatColumn(
                                    value = uiState.artworkLoadedCount.toString(),
                                    label = "Covers"
                                )
                            }
                        }
                    }
                }

                // Appearance: Highlight Color Wheel
                item {
                    val activeHighlight = Color(uiState.highlightColorArgb)
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = if (isColorWheelExpanded) {
                                activeHighlight.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(2.dp))
                                    .clickable { isColorWheelExpanded = !isColorWheelExpanded }
                                    .padding(vertical = 2.dp)
                                    .testTag("settings_highlight_color_toggle"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(activeHighlight)
                                            .border(
                                                width = 1.5.dp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                                shape = RoundedCornerShape(3.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Sharp.Palette,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    val presetLabel = resolveAccentPresetName(uiState.highlightColorArgb)
                                    Column {
                                        Text(
                                            text = "ACCENT STYLE",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = presetLabel?.let {
                                                "$it · ${formatColorHex(uiState.highlightColorArgb)}"
                                            } ?: formatColorHex(uiState.highlightColorArgb),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(3.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = if (isColorWheelExpanded) "Done" else "Customize",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            AnimatedVisibility(visible = isColorWheelExpanded) {
                                HighlightColorWheelPicker(
                                    selectedColorArgb = uiState.highlightColorArgb,
                                    onColorChange = onHighlightColorChange,
                                    onResetDefault = onResetHighlightColor,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Favourites Persistence & Auto-Sync Backup
                item {
                    val hasBackupLink = !uiState.favoritesBackupFileUri.isNullOrBlank()
                    val artistFavCount = uiState.favoriteArtistKeys.size
                    val albumFavCount = uiState.favoriteAlbumKeys.size
                    val trackFavCount = uiState.favoriteTrackCount
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = if (hasBackupLink) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_favorites_backup_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    MetalHornsIcon(
                                        filled = true,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.width(30.dp).height(18.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "FAVOURITES & PLAYLISTS VAULT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "$artistFavCount artists · $albumFavCount albums · $trackFavCount tracks · ${uiState.playlists.size} playlists",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Text(
                                text = if (hasBackupLink) {
                                    "Auto-sync active (${formatFolderDisplayName(uiState.favoritesBackupFileUri!!)}). Every favourite and playlist change is mirrored automatically across app updates, reinstalls, and new phones."
                                } else {
                                    "Favourites and playlists are stored in a dual on-device vault with Android Auto Backup and portable track matching. Export once to enable live auto-sync to an external file that survives clean reinstalls."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            OutlinedButton(
                                onClick = onExportFavoritesBackup,
                                shape = RoundedCornerShape(3.dp),
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minWidth = 1.dp, minHeight = 48.dp)
                                    .testTag("settings_export_favorites_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.FileUpload,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (hasBackupLink) {
                                        "Change Auto-Sync Backup File"
                                    } else {
                                        "Export & Enable Auto-Sync Backup"
                                    },
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            OutlinedButton(
                                onClick = onImportFavoritesBackup,
                                shape = RoundedCornerShape(3.dp),
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minWidth = 1.dp, minHeight = 48.dp)
                                    .testTag("settings_import_favorites_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.FileDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Restore / Merge from Backup",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            if (hasBackupLink) {
                                TextButton(
                                    onClick = onUnlinkFavoritesBackup,
                                    shape = RoundedCornerShape(3.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_unlink_favorites_backup_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Sharp.LinkOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Unlink Auto-Sync File",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }

                // Music Sources Actions
                item {
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "MUSIC SOURCES",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Connect local folders, import audio files, or link a Synology NAS over dynamic DNS / WebDAV. Album art, logos, and ID3 tags are indexed automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Button(
                                onClick = onConnectFolder,
                                shape = RoundedCornerShape(3.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minWidth = 1.dp, minHeight = 44.dp)
                                    .testTag("settings_connect_folder_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.CreateNewFolder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.action_connect_folder),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    editingNasConfig = null
                                    showNasDialog = true
                                },
                                shape = RoundedCornerShape(3.dp),
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minWidth = 1.dp, minHeight = 48.dp)
                                    .testTag("settings_connect_nas_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.Dns,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.action_connect_nas),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            OutlinedButton(
                                onClick = onImportFiles,
                                shape = RoundedCornerShape(3.dp),
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minWidth = 1.dp, minHeight = 48.dp)
                                    .testTag("settings_import_files_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.AudioFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.action_import_files),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }

                // Connected Folders List
                if (uiState.connectedFolderUris.isNotEmpty()) {
                    item {
                        Text(
                            text = "CONNECTED FOLDERS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                        )
                    }
                    items(
                        items = uiState.connectedFolderUris.toList().sorted(),
                        key = { it }
                    ) { folderUri ->
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = formatFolderDisplayName(folderUri),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onRemoveFolder(folderUri) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("remove_folder_${folderUri.hashCode()}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Sharp.Close,
                                        contentDescription = "Remove folder",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Connected NAS Repositories
                if (uiState.nasRepositories.isNotEmpty()) {
                    item {
                        Text(
                            text = "CONNECTED NAS REPOSITORIES",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                        )
                    }
                    items(
                        items = uiState.nasRepositories,
                        key = { "nas_${it.id}" }
                    ) { repo ->
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.Dns,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = repo.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${repo.serverUrl}${repo.remotePath} · ${repo.protocol.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        editingNasConfig = repo
                                        showNasDialog = true
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("edit_nas_${repo.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Sharp.Edit,
                                        contentDescription = "Edit NAS repository",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveNasRepository(repo.id) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("remove_nas_${repo.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Sharp.Close,
                                        contentDescription = "Remove NAS repository",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Indexing & Artwork Maintenance
                if (uiState.hasAnyMusicSources) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "LIBRARY INDEX & ARTWORK",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = {
                                        onRescanAndRefreshCovers()
                                        onClose()
                                    },
                                    shape = RoundedCornerShape(3.dp),
                                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minWidth = 1.dp, minHeight = 48.dp)
                                        .testTag("settings_rescan_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Sharp.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Rescan Library & Reload Covers",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        onRefreshArtistLogos()
                                        onClose()
                                    },
                                    shape = RoundedCornerShape(3.dp),
                                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minWidth = 1.dp, minHeight = 48.dp)
                                        .testTag("settings_fetch_artist_logos_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Sharp.ImageSearch,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Fetch Artist Logos",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }

                                TextButton(
                                    onClick = { showClearConfirmDialog = true },
                                    shape = RoundedCornerShape(3.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_clear_library_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Sharp.DeleteSweep,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Clear All Library Sources",
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text("Clear library sources?") },
            text = {
                Text("This removes all connected folders, NAS repositories, and imported files from M.P3 Player. Your actual audio files on your device or NAS will not be deleted.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearLibrary()
                        onClose()
                    },
                    shape = RoundedCornerShape(3.dp)
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirmDialog = false },
                    shape = RoundedCornerShape(3.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showNasDialog) {
        NasRepositoryDialog(
            initialConfig = editingNasConfig,
            onDismiss = {
                showNasDialog = false
                editingNasConfig = null
            },
            onTestConnection = onTestNasConnection,
            onSave = { existingRepoId, name, serverUrl, remotePath, username, password, protocol ->
                onSaveNasRepository(
                    existingRepoId,
                    name,
                    serverUrl,
                    remotePath,
                    username,
                    password,
                    protocol
                )
                onClose()
            }
        )
    }
}

@Composable
private fun StatColumn(
    value: String,
    label: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatFolderDisplayName(uriString: String): String {
    val decoded = runCatching { Uri.decode(uriString) }.getOrDefault(uriString)
    val afterColon = decoded.substringAfterLast(":", missingDelimiterValue = "")
    if (afterColon.isNotBlank()) return afterColon
    return decoded.substringAfterLast("/").ifBlank { "Music Folder" }
}
