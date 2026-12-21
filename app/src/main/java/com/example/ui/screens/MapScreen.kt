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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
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
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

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
                            text = "Assign gestures to music, dialer, torch, camera & more",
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
        ModalBottomSheet(
            onDismissRequest = { editingGesture = null },
            containerColor = SlateSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
                HorizontalDivider(thickness = 1.dp, color = HairlineBorder, modifier = Modifier.padding(vertical = 4.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(SystemAction.entries) { action ->
                        val isSelected = action == currentAction
                        Surface(
                            onClick = {
                                viewModel.updateMapping(selectedGesture, action)
                                editingGesture = null
                            },
                            color = if (isSelected) SurfaceElevated else Color.Transparent,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = action.displayName,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal
                                    ),
                                    color = if (isSelected) TextPrimary else TextSecondary
                                )
                                if (isSelected) {
                                    Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = SignalAccent, modifier = Modifier.size(18.dp))
                                } else {
                                    Text(action.shortCode, style = MaterialTheme.typography.labelSmall, color = TextMuted)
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
                text = gesture.ruleSummary,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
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
