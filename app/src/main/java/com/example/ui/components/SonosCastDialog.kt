package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.VolumeOff
import androidx.compose.material.icons.automirrored.sharp.VolumeUp
import androidx.compose.material.icons.sharp.Add
import androidx.compose.material.icons.sharp.Check
import androidx.compose.material.icons.sharp.Close
import androidx.compose.material.icons.sharp.DeleteOutline
import androidx.compose.material.icons.sharp.Hub
import androidx.compose.material.icons.sharp.Refresh
import androidx.compose.material.icons.sharp.Smartphone
import androidx.compose.material.icons.sharp.Speaker
import androidx.compose.material.icons.sharp.SpeakerGroup
import androidx.compose.material.icons.sharp.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.sonos.SonosGeneration
import com.example.sonos.SonosSpeaker
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.viewmodel.PlayerUiState
import kotlin.math.roundToInt

@Composable
fun SonosCastDialog(
    uiState: PlayerUiState,
    onDismiss: () -> Unit,
    onRescan: () -> Unit,
    onSelectPhoneOutput: () -> Unit,
    onToggleSpeaker: (String) -> Unit,
    onSelectAllSpeakers: () -> Unit,
    onSpeakerVolumeChange: (String, Int) -> Unit,
    onToggleSpeakerMute: (String) -> Unit,
    onSyncOffsetChange: (Int) -> Unit,
    onResyncHybridNow: () -> Unit,
    onAddManualIp: (String) -> Unit,
    onRemoveManualIp: (String) -> Unit
) {
    var showManualIpRow by remember { mutableStateOf(false) }
    var manualIpInput by remember { mutableStateOf("") }

    val primary = MaterialTheme.colorScheme.primary
    val hasS1 = uiState.sonosSpeakers.any { it.generation == SonosGeneration.S1 }
    val hasS2 = uiState.sonosSpeakers.any { it.generation == SonosGeneration.S2 }
    val allSelected = uiState.sonosSpeakers.isNotEmpty() &&
        uiState.selectedSonosSpeakerIds.size == uiState.sonosSpeakers.size

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 520.dp)
                .testTag("sonos_cast_dialog"),
            shape = RoundedCornerShape(4.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.72f)),
            shadowElevation = 18.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Top accent hairline matching MilioP3 studio chrome
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(primary.copy(alpha = 0.85f))
                )

                // Dialog Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.sonos_dialog_kicker),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                letterSpacing = 1.4.sp
                            ),
                            color = primary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.sonos_dialog_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    IconButton(
                        onClick = onRescan,
                        enabled = !uiState.isScanningSonos,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sonos_rescan_button")
                    ) {
                        if (uiState.isScanningSonos) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Sharp.Refresh,
                                contentDescription = stringResource(R.string.cd_sonos_rescan),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sonos_dialog_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. This Device (Phone) Output Selector
                    val isPhoneActive = !uiState.isSonosOutputActive
                    Surface(
                        onClick = onSelectPhoneOutput,
                        shape = RoundedCornerShape(4.dp),
                        color = if (isPhoneActive) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            width = if (isPhoneActive) 1.dp else 0.75.dp,
                            color = if (isPhoneActive) {
                                primary.copy(alpha = 0.78f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sonos_output_phone_row")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Sharp.Smartphone,
                                contentDescription = null,
                                tint = if (isPhoneActive) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.sonos_this_device),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (isPhoneActive) "Active local playback" else "Tap to hand back from Sonos",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isPhoneActive) {
                                Icon(
                                    imageVector = Icons.Sharp.Check,
                                    contentDescription = null,
                                    tint = primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // 2. Hybrid S1 + S2 Active Status Strip
                    AnimatedVisibility(
                        visible = uiState.isHybridSonosBridgeActive,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = primary.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, primary.copy(alpha = 0.62f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sonos_hybrid_bridge_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.Hub,
                                    contentDescription = null,
                                    tint = primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.sonos_hybrid_active),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.9.sp
                                        ),
                                        color = primary
                                    )
                                    val s1Count = uiState.selectedSonosSpeakers.count { it.generation == SonosGeneration.S1 }
                                    val s2Count = uiState.selectedSonosSpeakers.count { it.generation == SonosGeneration.S2 }
                                    Text(
                                        text = "Streaming synchronized to $s1Count S1 + $s2Count S2",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    onClick = onResyncHybridNow,
                                    shape = RoundedCornerShape(3.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(0.75.dp, primary.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("sonos_resync_now_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Sharp.Sync,
                                            contentDescription = null,
                                            tint = primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Re-Sync",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 3. Sonos Speakers Section Header + Group All Button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (uiState.sonosSpeakers.isEmpty()) {
                                "SONOS SPEAKERS"
                            } else {
                                "SONOS SPEAKERS (${uiState.sonosSpeakers.size})"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                letterSpacing = 1.2.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (uiState.sonosSpeakers.size >= 2 && !allSelected) {
                            Surface(
                                onClick = onSelectAllSpeakers,
                                shape = RoundedCornerShape(3.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(0.75.dp, primary.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("sonos_group_all_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Sharp.SpeakerGroup,
                                        contentDescription = null,
                                        tint = primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (hasS1 && hasS2) "Group All (S1+S2)" else "Group All",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    // 4. Discovered Speaker List or Scanning / Empty State
                    if (uiState.isScanningSonos && uiState.sonosSpeakers.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = primary
                                )
                                Column {
                                    Text(
                                        text = "Scanning Wi-Fi for Sonos S1 & S2...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Listening for ZonePlayer households via UPnP",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else if (uiState.sonosSpeakers.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sonos_empty_state")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.sonos_no_speakers_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = uiState.sonosScanError
                                        ?: stringResource(R.string.sonos_no_speakers_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            uiState.sonosSpeakers.forEach { speaker ->
                                val isSelected = speaker.id in uiState.selectedSonosSpeakerIds
                                SonosSpeakerCard(
                                    speaker = speaker,
                                    isSelected = isSelected && uiState.isSonosOutputActive,
                                    onToggleSelect = { onToggleSpeaker(speaker.id) },
                                    onVolumeChange = { vol -> onSpeakerVolumeChange(speaker.id, vol) },
                                    onToggleMute = { onToggleSpeakerMute(speaker.id) },
                                    onRemoveManual = if (speaker.isManual) {
                                        { onRemoveManualIp(speaker.ip) }
                                    } else {
                                        null
                                    }
                                )
                            }
                        }
                    }

                    // 5. S1 <-> S2 Sync Offset Calibration (visible when both S1 and S2 are grouped)
                    AnimatedVisibility(
                        visible = uiState.hasS1AndS2Selected,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sonos_sync_offset_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.sonos_sync_offset_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val offsetLabel = when {
                                        uiState.sonosHybridSyncOffsetMs > 0 -> "+${uiState.sonosHybridSyncOffsetMs} ms"
                                        uiState.sonosHybridSyncOffsetMs < 0 -> "${uiState.sonosHybridSyncOffsetMs} ms"
                                        else -> "0 ms"
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = offsetLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = primary
                                        )
                                        if (uiState.sonosHybridSyncOffsetMs != 0) {
                                            Text(
                                                text = "Reset",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .clickable { onSyncOffsetChange(0) }
                                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                                    .testTag("sonos_reset_offset_button")
                                            )
                                        }
                                    }
                                }

                                Slider(
                                    value = uiState.sonosHybridSyncOffsetMs.toFloat(),
                                    onValueChange = { raw ->
                                        val snapped = (raw / 25f).roundToInt() * 25
                                        onSyncOffsetChange(snapped)
                                    },
                                    valueRange = -500f..500f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = primary,
                                        activeTrackColor = primary,
                                        inactiveTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("sonos_sync_offset_slider")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "S1 earlier (-500ms)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "S2 earlier (+500ms)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // 6. Add Manual Speaker IP Fallback
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showManualIpRow = !showManualIpRow }
                                    .padding(horizontal = 12.dp, vertical = 12.dp)
                                    .testTag("sonos_toggle_manual_ip_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.Add,
                                    contentDescription = stringResource(R.string.cd_sonos_add_ip),
                                    tint = primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Add Sonos speaker by IP address",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            AnimatedVisibility(visible = showManualIpRow) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = manualIpInput,
                                        onValueChange = { manualIpInput = it },
                                        placeholder = { Text("192.168.1.50") },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Uri,
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onDone = {
                                                if (manualIpInput.isNotBlank()) {
                                                    onAddManualIp(manualIpInput)
                                                    manualIpInput = ""
                                                }
                                            }
                                        ),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = primary,
                                            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("sonos_manual_ip_input")
                                    )

                                    Surface(
                                        onClick = {
                                            if (manualIpInput.isNotBlank()) {
                                                onAddManualIp(manualIpInput)
                                                manualIpInput = ""
                                            }
                                        },
                                        shape = RoundedCornerShape(4.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, primary.copy(alpha = 0.7f)),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("sonos_add_ip_submit_button")
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Add",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (uiState.sonosScanError != null && uiState.sonosSpeakers.isNotEmpty()) {
                        Text(
                            text = uiState.sonosScanError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SonosSpeakerCard(
    speaker: SonosSpeaker,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onRemoveManual: (() -> Unit)?
) {
    val primary = MaterialTheme.colorScheme.primary
    val genBadgeBg = if (speaker.generation == SonosGeneration.S1) {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f)
    } else {
        primary.copy(alpha = 0.18f)
    }
    val genBadgeBorder = if (speaker.generation == SonosGeneration.S1) {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)
    } else {
        primary.copy(alpha = 0.72f)
    }
    val genBadgeText = if (speaker.generation == SonosGeneration.S1) {
        MaterialTheme.colorScheme.tertiary
    } else {
        primary
    }

    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (isSelected) 1.dp else 0.75.dp,
            color = if (isSelected) {
                primary.copy(alpha = 0.78f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sonos_speaker_card_${speaker.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleSelect)
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Sharp.Speaker,
                    contentDescription = null,
                    tint = if (isSelected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            text = speaker.roomName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(2.dp),
                            color = genBadgeBg,
                            border = BorderStroke(0.75.dp, genBadgeBorder)
                        ) {
                            Text(
                                text = speaker.generation.badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                color = genBadgeText,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = "${speaker.modelName} · ${speaker.ip}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (onRemoveManual != null) {
                    IconButton(
                        onClick = onRemoveManual,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.DeleteOutline,
                            contentDescription = "Remove manual speaker",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Squared selection checkbox indicator
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .background(
                            color = if (isSelected) primary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(3.dp)
                        )
                        .let { mod ->
                            mod
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = if (isSelected) primary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) primary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.size(22.dp)
                    ) {
                        if (isSelected) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Sharp.Check,
                                    contentDescription = null,
                                    tint = primary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Per-room volume slider when this speaker is selected
            AnimatedVisibility(
                visible = isSelected,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = if (speaker.isMuted || speaker.volumePercent == 0) {
                                Icons.AutoMirrored.Sharp.VolumeOff
                            } else {
                                Icons.AutoMirrored.Sharp.VolumeUp
                            },
                            contentDescription = stringResource(R.string.cd_mute),
                            tint = if (speaker.isMuted || speaker.volumePercent == 0) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Slider(
                        value = speaker.volumePercent.toFloat(),
                        onValueChange = { onVolumeChange(it.toInt()) },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = primary,
                            activeTrackColor = primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    Text(
                        text = "${speaker.volumePercent}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(34.dp)
                    )
                }
            }
        }
    }
}
