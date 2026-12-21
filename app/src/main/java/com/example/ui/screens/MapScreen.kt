package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.ActionCategory
import com.example.engine.GestureConfig
import com.example.engine.GestureType
import com.example.engine.HandConnections
import com.example.engine.SyntheticHandPoses
import com.example.engine.SystemAction
import com.example.ui.AirGestureUiState
import com.example.ui.GestureViewModel
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SignalAccent
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.StatusOk
import com.example.ui.theme.StatusWarn
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private data class ActionPresetPack(
    val id: String,
    val label: String,
    val mappings: Map<GestureType, SystemAction>
)

private val ACTION_PRESET_PACKS = listOf(
    ActionPresetPack(
        id = "default",
        label = "Default",
        mappings = GestureConfig.defaultMappings()
    ),
    ActionPresetPack(
        id = "music_dj",
        label = "Music DJ",
        mappings = mapOf(
            GestureType.OPEN_PALM to SystemAction.TOGGLE_PLAY_PAUSE,
            GestureType.PINCH to SystemAction.VOLUME_MAX_SAFE,
            GestureType.OK_SIGN to SystemAction.OPEN_MUSIC_APP,
            GestureType.FIST to SystemAction.TOGGLE_MUTE,
            GestureType.POINT to SystemAction.MEDIA_STOP,
            GestureType.PEACE to SystemAction.NEXT_TRACK,
            GestureType.THREE_FINGERS to SystemAction.PREV_TRACK,
            GestureType.FOUR_FINGERS to SystemAction.OPEN_SOUND_SETTINGS,
            GestureType.VULCAN to SystemAction.OPEN_DISPLAY_SETTINGS,
            GestureType.FINGER_GUN to SystemAction.VOLUME_MAX_SAFE,
            GestureType.THUMB_UP to SystemAction.VOLUME_UP,
            GestureType.THUMB_DOWN to SystemAction.VOLUME_DOWN,
            GestureType.PINKY_UP to SystemAction.MEDIA_STOP,
            GestureType.CALL_ME to SystemAction.OPEN_DIALER,
            GestureType.SPIDERMAN to SystemAction.OPEN_MUSIC_APP,
            GestureType.ROCK_ON to SystemAction.TOGGLE_ARM,
            GestureType.HAND_EXPAND to SystemAction.VOLUME_UP,
            GestureType.HAND_CONTRACT to SystemAction.VOLUME_DOWN,
            GestureType.SWIPE_LEFT to SystemAction.MEDIA_REWIND,
            GestureType.SWIPE_RIGHT to SystemAction.MEDIA_FAST_FORWARD,
            GestureType.SWIPE_UP to SystemAction.VOLUME_UP,
            GestureType.SWIPE_DOWN to SystemAction.VOLUME_DOWN
        )
    ),
    ActionPresetPack(
        id = "night_bed",
        label = "Night / Bed",
        mappings = mapOf(
            GestureType.OPEN_PALM to SystemAction.TOGGLE_PLAY_PAUSE,
            GestureType.PINCH to SystemAction.BRIGHTNESS_DIM,
            GestureType.OK_SIGN to SystemAction.OPEN_CLOCK_ALARMS,
            GestureType.FIST to SystemAction.TOGGLE_MUTE,
            GestureType.POINT to SystemAction.TOGGLE_FLASHLIGHT,
            GestureType.PEACE to SystemAction.NEXT_TRACK,
            GestureType.THREE_FINGERS to SystemAction.BRIGHTNESS_DOWN,
            GestureType.FOUR_FINGERS to SystemAction.BRIGHTNESS_DIM,
            GestureType.VULCAN to SystemAction.OPEN_CLOCK_ALARMS,
            GestureType.FINGER_GUN to SystemAction.TOGGLE_FLASHLIGHT,
            GestureType.THUMB_UP to SystemAction.VOLUME_UP,
            GestureType.THUMB_DOWN to SystemAction.VOLUME_DOWN,
            GestureType.PINKY_UP to SystemAction.TOGGLE_FLASHLIGHT,
            GestureType.CALL_ME to SystemAction.OPEN_DIALER,
            GestureType.SPIDERMAN to SystemAction.OPEN_MUSIC_APP,
            GestureType.ROCK_ON to SystemAction.TOGGLE_ARM,
            GestureType.HAND_EXPAND to SystemAction.BRIGHTNESS_UP,
            GestureType.HAND_CONTRACT to SystemAction.BRIGHTNESS_DIM,
            GestureType.SWIPE_LEFT to SystemAction.PREV_TRACK,
            GestureType.SWIPE_RIGHT to SystemAction.NEXT_TRACK,
            GestureType.SWIPE_UP to SystemAction.BRIGHTNESS_UP,
            GestureType.SWIPE_DOWN to SystemAction.BRIGHTNESS_DIM
        )
    ),
    ActionPresetPack(
        id = "desk_pro",
        label = "Desk Pro",
        mappings = mapOf(
            GestureType.OPEN_PALM to SystemAction.TOGGLE_PLAY_PAUSE,
            GestureType.PINCH to SystemAction.CURSOR_CLICK,
            GestureType.OK_SIGN to SystemAction.OPEN_CALCULATOR,
            GestureType.FIST to SystemAction.TOGGLE_MUTE,
            GestureType.POINT to SystemAction.OPEN_CALENDAR,
            GestureType.PEACE to SystemAction.OPEN_SETTINGS,
            GestureType.THREE_FINGERS to SystemAction.BRIGHTNESS_MAX,
            GestureType.FOUR_FINGERS to SystemAction.OPEN_CAMERA_APP,
            GestureType.VULCAN to SystemAction.OPEN_SETTINGS,
            GestureType.FINGER_GUN to SystemAction.BRIGHTNESS_MAX,
            GestureType.THUMB_UP to SystemAction.VOLUME_UP,
            GestureType.THUMB_DOWN to SystemAction.VOLUME_DOWN,
            GestureType.PINKY_UP to SystemAction.OPEN_DISPLAY_SETTINGS,
            GestureType.CALL_ME to SystemAction.OPEN_DIALER,
            GestureType.SPIDERMAN to SystemAction.OPEN_MUSIC_APP,
            GestureType.ROCK_ON to SystemAction.TOGGLE_ARM,
            GestureType.HAND_EXPAND to SystemAction.VOLUME_UP,
            GestureType.HAND_CONTRACT to SystemAction.VOLUME_DOWN,
            GestureType.SWIPE_LEFT to SystemAction.PREV_TRACK,
            GestureType.SWIPE_RIGHT to SystemAction.NEXT_TRACK,
            GestureType.SWIPE_UP to SystemAction.SCROLL_UP,
            GestureType.SWIPE_DOWN to SystemAction.SCROLL_DOWN
        )
    ),
    ActionPresetPack(
        id = "quick_apps",
        label = "Quick Apps",
        mappings = mapOf(
            GestureType.OPEN_PALM to SystemAction.GO_HOME,
            GestureType.PINCH to SystemAction.OPEN_DIALER,
            GestureType.OK_SIGN to SystemAction.OPEN_MUSIC_APP,
            GestureType.FIST to SystemAction.OPEN_CAMERA_APP,
            GestureType.POINT to SystemAction.OPEN_VIDEO_CAMERA,
            GestureType.PEACE to SystemAction.OPEN_MESSAGES,
            GestureType.THREE_FINGERS to SystemAction.OPEN_CONTACTS,
            GestureType.FOUR_FINGERS to SystemAction.OPEN_CLOCK_ALARMS,
            GestureType.VULCAN to SystemAction.OPEN_SETTINGS,
            GestureType.FINGER_GUN to SystemAction.OPEN_ASSISTANT,
            GestureType.THUMB_UP to SystemAction.OPEN_ASSISTANT,
            GestureType.THUMB_DOWN to SystemAction.OPEN_SOUND_SETTINGS,
            GestureType.PINKY_UP to SystemAction.OPEN_SETTINGS,
            GestureType.CALL_ME to SystemAction.OPEN_DIALER,
            GestureType.SPIDERMAN to SystemAction.OPEN_MUSIC_APP,
            GestureType.ROCK_ON to SystemAction.TOGGLE_ARM,
            GestureType.HAND_EXPAND to SystemAction.VOLUME_UP,
            GestureType.HAND_CONTRACT to SystemAction.VOLUME_DOWN,
            GestureType.SWIPE_LEFT to SystemAction.OPEN_CALCULATOR,
            GestureType.SWIPE_RIGHT to SystemAction.OPEN_CALENDAR,
            GestureType.SWIPE_UP to SystemAction.OPEN_DISPLAY_SETTINGS,
            GestureType.SWIPE_DOWN to SystemAction.TOGGLE_FLASHLIGHT
        )
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    uiState: AirGestureUiState,
    viewModel: GestureViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var editingGesture by remember { mutableStateOf<GestureType?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var copiedNotice by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp),
            contentPadding = PaddingValues(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Action Map",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "${SystemAction.entries.size} offline actions · ${GestureType.mappableGestures.size} gestures & preset packs",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Row {
                        IconButton(
                            onClick = { showExportDialog = true },
                            modifier = Modifier.testTag("map_export_button")
                        ) {
                            Icon(Icons.Rounded.Share, stringResource(R.string.cd_export), tint = TextPrimary, modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = {
                                importText = ""
                                importError = null
                                showImportDialog = true
                            },
                            modifier = Modifier.testTag("map_import_button")
                        ) {
                            Icon(Icons.Rounded.Download, stringResource(R.string.cd_import), tint = TextSecondary, modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = viewModel::resetConfigToDefaults,
                            modifier = Modifier.testTag("map_reset_button")
                        ) {
                            Icon(Icons.Rounded.RestartAlt, stringResource(R.string.cd_reset), tint = TextSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            item {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(ACTION_PRESET_PACKS, key = { it.id }) { preset ->
                        val isActive = uiState.config.mappings == preset.mappings
                        Surface(
                            onClick = { viewModel.updateConfig { it.copy(mappings = preset.mappings) } },
                            color = if (isActive) SignalAccent.copy(alpha = 0.18f) else SlateSurface,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isActive) SignalAccent else HairlineBorder
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("map_preset_${preset.id}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isActive) TextPrimary else TextSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Single unified 1dp hairline table
            itemsIndexed(GestureType.mappableGestures, key = { _, g -> g.name }) { index, gesture ->
                val isFirst = index == 0
                val isLast = index == GestureType.mappableGestures.lastIndex
                val assigned = uiState.config.mappings[gesture] ?: SystemAction.NONE
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(
                            when {
                                isFirst -> RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)
                                isLast -> RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp)
                                else -> RoundedCornerShape(0.dp)
                            }
                        )
                        .background(SlateSurface)
                ) {
                    if (isFirst) {
                        HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
                    }
                    GestureMappingRow(
                        gesture = gesture,
                        action = assigned,
                        onEditAction = { editingGesture = gesture },
                        onTestFire = { viewModel.triggerQuickTestAction(gesture) }
                    )
                    HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
                }
            }
        }
    }

    val selectedGesture = editingGesture
    if (selectedGesture != null) {
        val currentAction = uiState.config.mappings[selectedGesture] ?: SystemAction.NONE
        var selectedCategory by remember(selectedGesture) { mutableStateOf<ActionCategory?>(null) }
        var searchQuery by remember(selectedGesture) { mutableStateOf("") }
        val filteredActions = remember(selectedCategory, searchQuery) {
            val q = searchQuery.trim().lowercase()
            SystemAction.entries.filter { action ->
                val catOk = selectedCategory == null || action.category == selectedCategory
                val queryOk = q.isEmpty() ||
                    action.displayName.lowercase().contains(q) ||
                    action.shortCode.lowercase().contains(q) ||
                    action.category.label.lowercase().contains(q)
                catOk && queryOk
            }
        }
        ModalBottomSheet(
            onDismissRequest = { editingGesture = null },
            containerColor = SlateSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedGesture.displayName,
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "Detection rule · ${selectedGesture.ruleSummary}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    Text(
                        text = "${filteredActions.size} / ${SystemAction.entries.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    placeholder = { Text("Search music, call, alarm, brightness…", color = TextMuted) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Search actions", tint = TextMuted) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Clear search", tint = TextSecondary)
                            }
                        }
                    },
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("map_action_search")
                )

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        val allSelected = selectedCategory == null
                        Surface(
                            onClick = { selectedCategory = null },
                            color = if (allSelected) TextPrimary else ObsidianBg,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, if (allSelected) TextPrimary else HairlineBorder),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("map_cat_all")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    text = "ALL",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (allSelected) ObsidianBg else TextSecondary
                                )
                            }
                        }
                    }
                    items(ActionCategory.entries) { cat ->
                        val catSelected = selectedCategory == cat
                        Surface(
                            onClick = { selectedCategory = cat },
                            color = if (catSelected) SignalAccent else ObsidianBg,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, if (catSelected) SignalAccent else HairlineBorder),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("map_cat_${cat.name.lowercase()}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    text = cat.label.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (catSelected) Color.White else TextSecondary
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = HairlineBorder)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (filteredActions.isEmpty()) {
                        item {
                            Text(
                                text = "No matching actions found.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                modifier = Modifier.padding(vertical = 20.dp, horizontal = 8.dp)
                            )
                        }
                    } else {
                        items(filteredActions, key = { it.name }) { action ->
                            val isSelected = action == currentAction
                            Surface(
                                onClick = {
                                    viewModel.updateMapping(selectedGesture, action)
                                    editingGesture = null
                                },
                                color = if (isSelected) SurfaceElevated else Color.Transparent,
                                shape = RoundedCornerShape(6.dp),
                                border = if (isSelected) BorderStroke(1.dp, SignalAccent.copy(alpha = 0.45f)) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("map_pick_${action.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = action.displayName,
                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal
                                            ),
                                            color = if (isSelected) TextPrimary else TextSecondary
                                        )
                                        Text(
                                            text = action.category.label.uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = when (action.category) {
                                                ActionCategory.MEDIA -> StatusOk
                                                ActionCategory.AUDIO -> StatusWarn
                                                ActionCategory.DISPLAY -> SignalAccent
                                                else -> TextMuted
                                            }
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = SignalAccent, modifier = Modifier.size(18.dp))
                                    } else {
                                        Text(action.shortCode, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = TextMuted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExportDialog) {
        val jsonPayload = remember(uiState.config) { viewModel.exportProfileJson() }
        AlertDialog(
            onDismissRequest = {
                copiedNotice = false
                showExportDialog = false
            },
            containerColor = SlateSurface,
            shape = RoundedCornerShape(10.dp),
            title = { Text("Export Profile JSON", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = jsonPayload,
                        onValueChange = {},
                        readOnly = true,
                        maxLines = 8,
                        textStyle = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (copiedNotice) {
                        Text("Copied to clipboard.", style = MaterialTheme.typography.labelSmall, color = StatusOk)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("AirGesture Profile", jsonPayload))
                        copiedNotice = true
                    },
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SignalAccent, contentColor = Color.White)
                ) {
                    Text("Copy")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    copiedNotice = false
                    showExportDialog = false
                }) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = SlateSurface,
            shape = RoundedCornerShape(10.dp),
            title = { Text("Import Profile JSON", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = importText,
                        onValueChange = {
                            importText = it
                            importError = null
                        },
                        placeholder = { Text("Paste JSON profile…") },
                        maxLines = 8,
                        textStyle = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (importError != null) {
                        Text(importError.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.importProfileJson(importText)
                            .onSuccess { showImportDialog = false }
                            .onFailure { importError = "Invalid profile JSON." }
                    },
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SignalAccent, contentColor = Color.White)
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun GestureMappingRow(
    gesture: GestureType,
    action: SystemAction,
    onEditAction: () -> Unit,
    onTestFire: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("map_row_${gesture.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GestureThumbnail(gesture = gesture, modifier = Modifier.size(44.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = gesture.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = if (action == SystemAction.NONE) {
                    "Unassigned · ${gesture.ruleSummary}"
                } else {
                    "${action.displayName} · ${action.category.label.uppercase()}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (action == SystemAction.NONE) TextMuted else TextSecondary
            )
        }

        OutlinedButton(
            onClick = onEditAction,
            shape = RoundedCornerShape(4.dp),
            contentPadding = PaddingValues(horizontal = 10.dp),
            border = BorderStroke(1.dp, if (action == SystemAction.NONE) HairlineBorder else TextSecondary.copy(alpha = 0.5f)),
            modifier = Modifier.height(48.dp)
        ) {
            Text(
                text = action.shortCode,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (action == SystemAction.NONE) TextMuted else TextPrimary
            )
        }

        IconButton(
            onClick = onTestFire,
            modifier = Modifier.testTag("map_test_${gesture.name.lowercase()}")
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Test ${gesture.displayName} action",
                tint = TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun GestureThumbnail(
    gesture: GestureType,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(ObsidianBg)
            .border(1.dp, HairlineBorder, RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (gesture.isDirectionalSwipe) {
            val icon = when (gesture) {
                GestureType.SWIPE_LEFT -> Icons.AutoMirrored.Rounded.ArrowBack
                GestureType.SWIPE_RIGHT -> Icons.AutoMirrored.Rounded.ArrowForward
                GestureType.SWIPE_UP -> Icons.Rounded.ArrowUpward
                else -> Icons.Rounded.ArrowDownward
            }
            Icon(icon, contentDescription = gesture.displayName, tint = TextSecondary, modifier = Modifier.size(20.dp))
        } else {
            val landmarks = remember(gesture) { SyntheticHandPoses.poseFor(gesture) }
            Canvas(modifier = Modifier.fillMaxSize().padding(5.dp)) {
                val w = size.width
                val h = size.height
                val pts = landmarks.map { Offset(it.x * w, it.y * h) }
                for ((_, edges) in HandConnections.BONE_GROUPS) {
                    for ((a, b) in edges) {
                        drawLine(TextPrimary.copy(alpha = 0.85f), pts[a], pts[b], strokeWidth = 1.9f, cap = StrokeCap.Round)
                    }
                }
                for (i in pts.indices) {
                    val isTip = i in HandConnections.ALL_FINGERTIP_INDICES
                    drawCircle(
                        color = if (isTip) SignalAccent else TextPrimary,
                        radius = if (isTip) 2.2f else 1.2f,
                        center = pts[i]
                    )
                }
            }
        }
    }
}
