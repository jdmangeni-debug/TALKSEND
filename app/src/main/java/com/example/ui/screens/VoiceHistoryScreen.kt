package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.PlaybackState
import com.example.data.model.MessageDeliveryStatus
import com.example.data.model.VoiceMessageRecord
import com.example.ui.FirestoreUiState
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.AcousticCyan
import com.example.ui.theme.DeepPlumSurface
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.ElevatedPlumCard
import com.example.ui.theme.MidnightPlum
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoseError
import com.example.ui.theme.SoftLavender
import com.example.ui.theme.SubtlePlumStroke
import com.example.ui.theme.WarmAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HistoryStatusFilter(val label: String) {
    ALL("All"),
    DISPATCHED("Dispatched"),
    CONFIRMED("Confirmed"),
    DRAFT("Drafts")
}

@Composable
fun VoiceHistoryScreen(
    voiceMessagesState: FirestoreUiState<List<VoiceMessageRecord>>,
    playbackState: PlaybackState,
    onTogglePlayback: (VoiceMessageRecord) -> Unit,
    onSeekFraction: (VoiceMessageRecord, Float) -> Unit,
    onOpenMessagePreview: (VoiceMessageRecord) -> Unit,
    onDeleteMessage: (VoiceMessageRecord) -> Unit,
    onClearAllHistory: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(HistoryStatusFilter.ALL) }
    var confirmClearAll by remember { mutableStateOf(false) }

    val allMessages = (voiceMessagesState as? FirestoreUiState.Success)?.data.orEmpty()
    val filteredMessages = remember(allMessages, searchQuery, activeFilter) {
        val q = searchQuery.trim().lowercase(Locale.US)
        allMessages.filter { record ->
            val matchesFilter = when (activeFilter) {
                HistoryStatusFilter.ALL -> true
                HistoryStatusFilter.DISPATCHED -> record.parsedStatus == MessageDeliveryStatus.DISPATCHED_TO_WHATSAPP
                HistoryStatusFilter.CONFIRMED -> record.parsedStatus == MessageDeliveryStatus.CONFIRMED
                HistoryStatusFilter.DRAFT -> record.parsedStatus == MessageDeliveryStatus.DRAFT
            }
            val matchesQuery = q.isBlank() ||
                record.recipientName.lowercase(Locale.US).contains(q) ||
                record.recipientPhone.lowercase(Locale.US).contains(q) ||
                record.messageText.lowercase(Locale.US).contains(q) ||
                record.voiceLabel.lowercase(Locale.US).contains(q)
            matchesFilter && matchesQuery
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(MidnightPlum, ObsidianVoid)))
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Voice History",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${allMessages.size} saved voice note${if (allMessages.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = AcousticCyan
                        )
                    }
                    if (allMessages.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { confirmClearAll = true },
                            border = BorderStroke(1.dp, RoseError.copy(alpha = 0.55f)),
                            modifier = Modifier.testTag("history_clear_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = null,
                                tint = RoseError,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear All", color = RoseError)
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search recipient, transcript, or voice...") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = SoftLavender)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricViolet,
                        unfocusedBorderColor = SubtlePlumStroke,
                        focusedContainerColor = DeepPlumSurface,
                        unfocusedContainerColor = DeepPlumSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("history_search_input")
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(HistoryStatusFilter.entries) { filter ->
                        val selected = activeFilter == filter
                        FilterChip(
                            selected = selected,
                            onClick = { activeFilter = filter },
                            label = { Text(filter.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricViolet.copy(alpha = 0.25f),
                                selectedLabelColor = AcousticCyan
                            ),
                            modifier = Modifier.testTag("history_filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }

            when (voiceMessagesState) {
                is FirestoreUiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = AcousticCyan)
                        }
                    }
                }
                is FirestoreUiState.Error -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = voiceMessagesState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
                is FirestoreUiState.Success -> {
                    if (filteredMessages.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = DeepPlumSurface,
                                border = BorderStroke(1.dp, SubtlePlumStroke),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(ElectricViolet.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.History,
                                            contentDescription = null,
                                            tint = AcousticCyan,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                    Text(
                                        text = if (allMessages.isEmpty()) {
                                            "No AI voice notes yet"
                                        } else {
                                            "No matching voice notes"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (allMessages.isEmpty()) {
                                            "Generate or dictate a voice note from Home or Contacts. Saved notes will appear here for replay, WhatsApp transfer, or deletion."
                                        } else {
                                            "Try clearing your search query or switching the status filter."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredMessages, key = { it.id }) { msg ->
                            VoiceHistoryCard(
                                record = msg,
                                playbackState = playbackState,
                                onTogglePlayback = { onTogglePlayback(msg) },
                                onSeekFraction = { frac -> onSeekFraction(msg, frac) },
                                onOpenPreview = { onOpenMessagePreview(msg) },
                                onDelete = { onDeleteMessage(msg) }
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("Delete All Voice History?") },
            text = {
                Text(
                    "This permanently deletes all voice note entries from your history and removes their generated audio files from this device."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearAll = false
                        onClearAllHistory()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError, contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_history_clear_all")
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun VoiceHistoryCard(
    record: VoiceMessageRecord,
    playbackState: PlaybackState,
    onTogglePlayback: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onOpenPreview: () -> Unit,
    onDelete: () -> Unit
) {
    val isActiveFile = record.localFileName.isNotBlank() &&
        playbackState.activeFileName == record.localFileName
    val isPlaying = isActiveFile && playbackState.isPlaying
    val effectiveDurationMs = if (isActiveFile && playbackState.durationMs > 0L) {
        playbackState.durationMs
    } else {
        record.durationMs
    }
    val progress = if (isActiveFile && playbackState.durationMs > 0L) {
        (playbackState.currentPositionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val statusColor = when (record.parsedStatus) {
        MessageDeliveryStatus.DISPATCHED_TO_WHATSAPP -> AcousticCyan
        MessageDeliveryStatus.CONFIRMED -> ElectricViolet
        MessageDeliveryStatus.DRAFT -> WarmAmber
    }

    val timestampLabel = remember(record.createdAt) {
        val date = record.createdAt?.toDate()
        if (date != null) {
            SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(date.time))
        } else {
            "Just now"
        }
    }

    val bubbleShape = RoundedCornerShape(
        topStart = 22.dp,
        topEnd = 22.dp,
        bottomStart = 6.dp,
        bottomEnd = 22.dp
    )

    Surface(
        shape = bubbleShape,
        color = DeepPlumSurface,
        border = BorderStroke(1.dp, if (isPlaying) AcousticCyan.copy(alpha = 0.65f) else SubtlePlumStroke),
        modifier = Modifier
            .fillMaxWidth()
            .clip(bubbleShape)
            .clickable(onClick = onOpenPreview)
            .testTag("history_card_${record.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = AcousticCyan.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, AcousticCyan.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = AcousticCyan,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Audio Message • ${formatDurationMs(effectiveDurationMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AcousticCyan
                                )
                            }
                        }
                        Text(
                            text = "To ${record.recipientName}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "${record.recipientPhone} • $timestampLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = record.parsedStatus.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (record.voiceLabel.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = SoftLavender,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = record.voiceLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = SoftLavender
                    )
                }
            }

            Text(
                text = record.messageText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Chat-style Audio Message bubble with sound vibrations
            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = 6.dp,
                    bottomEnd = 18.dp
                ),
                color = ElevatedPlumCard.copy(alpha = 0.85f),
                border = BorderStroke(
                    1.dp,
                    if (isPlaying) AcousticCyan.copy(alpha = 0.5f) else SubtlePlumStroke
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onTogglePlayback,
                        enabled = record.localFileName.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (isPlaying) AcousticCyan else ElectricViolet.copy(alpha = 0.25f))
                            .testTag("history_play_${record.id}")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause audio message" else "Play audio message",
                            tint = if (isPlaying) Color(0xFF032325) else SoftLavender
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    AudioWaveformVisualizer(
                        peaks = record.waveformPeaks,
                        progressFraction = progress,
                        isPlaying = isPlaying,
                        onSeekFraction = onSeekFraction,
                        modifier = Modifier.weight(1f)
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (isActiveFile) {
                                "${formatDurationMs(playbackState.currentPositionMs)} / ${formatDurationMs(effectiveDurationMs)}"
                            } else {
                                formatDurationMs(effectiveDurationMs)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = AcousticCyan
                        )
                    }
                }
            }

            // Action row: Transfer & Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onOpenPreview,
                    border = BorderStroke(1.dp, SubtlePlumStroke),
                    modifier = Modifier.testTag("history_preview_${record.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        tint = AcousticCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Preview & Send", color = SoftLavender)
                }

                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("history_delete_${record.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete voice history entry",
                        tint = RoseError,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Delete", color = RoseError)
                }
            }
        }
    }
}
