package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.CoupleCall
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RosePrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CallHistoryFilter(val label: String) {
    ALL("All"),
    MISSED("Missed"),
    VIDEO("Video")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallHistorySheet(
    calls: List<CoupleCall>,
    myUid: String,
    partnerName: String,
    onDismiss: () -> Unit,
    onStartCall: (isVideo: Boolean) -> Unit,
    onDeleteCall: (callId: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedFilter by remember { mutableStateOf(CallHistoryFilter.ALL) }

    val pastCalls = remember(calls) {
        calls.filter { !it.isActive() }
    }

    val filteredCalls = remember(pastCalls, selectedFilter) {
        when (selectedFilter) {
            CallHistoryFilter.ALL -> pastCalls
            CallHistoryFilter.MISSED -> pastCalls.filter {
                it.parsedStatus() == CallStatus.MISSED || it.parsedStatus() == CallStatus.DECLINED
            }
            CallHistoryFilter.VIDEO -> pastCalls.filter { it.parsedType() == CallType.VIDEO }
        }
    }

    val totalTalkSeconds = remember(pastCalls) {
        pastCalls.sumOf { it.durationSeconds }
    }
    val missedCount = remember(pastCalls) {
        pastCalls.count { it.parsedStatus() == CallStatus.MISSED || it.parsedStatus() == CallStatus.DECLINED }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.testTag("call_history_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = RosePrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.call_history),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "With $partnerName",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_call_history_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close call history")
                }
            }

            // Summary Stats Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CallStatPill(
                    label = "Total Calls",
                    value = pastCalls.size.toString(),
                    modifier = Modifier.weight(1f)
                )
                CallStatPill(
                    label = "Talk Time",
                    value = formatCallDuration(totalTalkSeconds),
                    modifier = Modifier.weight(1f)
                )
                CallStatPill(
                    label = "Missed",
                    value = missedCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }

            // Filter Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CallHistoryFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("call_history_filter_${filter.name.lowercase()}")
                    )
                }
            }

            if (filteredCalls.isEmpty()) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (pastCalls.isEmpty()) "No calls yet" else "No matching calls",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Start a private voice or video call with $partnerName right now.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onStartCall(false) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("history_empty_voice_call")
                            ) {
                                Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.voice_call))
                            }
                            Button(
                                onClick = { onStartCall(true) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("history_empty_video_call")
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.video_call))
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredCalls, key = { it.id }) { item ->
                        CallHistoryRow(
                            call = item,
                            myUid = myUid,
                            onRedialVoice = { onStartCall(false) },
                            onRedialVideo = { onStartCall(true) },
                            onDelete = { onDeleteCall(item.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallStatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CallHistoryRow(
    call: CoupleCall,
    myUid: String,
    onRedialVoice: () -> Unit,
    onRedialVideo: () -> Unit,
    onDelete: () -> Unit
) {
    val isOutgoing = call.isCaller(myUid)
    val isVideo = call.parsedType() == CallType.VIDEO
    val status = call.parsedStatus()
    val isMissedOrDeclined = status == CallStatus.MISSED || status == CallStatus.DECLINED

    val directionIcon = when {
        isMissedOrDeclined -> Icons.AutoMirrored.Filled.CallMissed
        isOutgoing -> Icons.AutoMirrored.Filled.CallMade
        else -> Icons.AutoMirrored.Filled.CallReceived
    }
    val statusTint = if (isMissedOrDeclined) MaterialTheme.colorScheme.error else EmeraldSuccess

    val dateLabel = remember(call.createdAt) {
        val date = call.createdAt?.toDate() ?: Date()
        SimpleDateFormat("MMM d • h:mm a", Locale.getDefault()).format(date)
    }

    val titleLabel = when {
        status == CallStatus.MISSED && isOutgoing -> "Unanswered ${if (isVideo) "Video" else "Voice"} Call"
        status == CallStatus.MISSED -> "Missed ${if (isVideo) "Video" else "Voice"} Call"
        status == CallStatus.DECLINED -> "Declined ${if (isVideo) "Video" else "Voice"} Call"
        isOutgoing -> "Outgoing ${if (isVideo) "Video" else "Voice"} Call"
        else -> "Incoming ${if (isVideo) "Video" else "Voice"} Call"
    }

    val subtitleLabel = buildString {
        append(dateLabel)
        if (status == CallStatus.ENDED && call.durationSeconds > 0L) {
            append(" • ")
            append(formatCallDuration(call.durationSeconds))
        }
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("call_history_item_${call.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(statusTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = directionIcon,
                    contentDescription = titleLabel,
                    tint = statusTint,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = titleLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 14.sp,
                    color = if (isMissedOrDeclined) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitleLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = if (isVideo) onRedialVideo else onRedialVoice,
                modifier = Modifier.testTag("call_history_redial_${call.id}")
            ) {
                Icon(
                    imageVector = if (isVideo) Icons.Default.Videocam else Icons.Default.Call,
                    contentDescription = stringResource(R.string.call_back),
                    tint = RosePrimary
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("call_history_delete_${call.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Remove call log",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
