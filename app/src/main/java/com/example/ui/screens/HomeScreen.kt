package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.CoupleEvent
import com.example.data.model.CoupleSpace
import com.example.ui.components.AvatarBadge
import com.example.ui.theme.RoseDark
import com.example.ui.theme.RosePrimary
import com.example.ui.theme.TerracottaSecondary
import com.example.ui.viewmodel.CoupleTab
import com.example.ui.viewmodel.CoupleUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: CoupleUiState,
    onOpenMessages: () -> Unit,
    onStartCall: (isVideo: Boolean) -> Unit,
    onOpenCallHistory: () -> Unit,
    onShareLocationQuick: () -> Unit,
    onPlanEventQuick: () -> Unit,
    onOpenEvents: () -> Unit,
    onOpenSpace: () -> Unit,
    bottomBar: @Composable () -> Unit = {}
) {
    val couple = state.coupleSpace ?: return
    val myUid = state.currentUserId
    val myName = couple.myNameFor(myUid, state.userProfile?.displayName ?: "You")
    val partnerName = couple.partnerNameFor(myUid)

    val nextEvent = remember(state.events) {
        state.events.firstOrNull { !it.completed }
    }

    val daysTogether = remember(couple.anniversaryDateMillis) {
        if (couple.anniversaryDateMillis > 0L) {
            val diff = (System.currentTimeMillis() - couple.anniversaryDateMillis).coerceAtLeast(0L)
            TimeUnit.MILLISECONDS.toDays(diff) + 1
        } else {
            null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = null,
                                tint = RosePrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "$myName & $partnerName",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (daysTogether != null) {
                                    "Together $daysTogether days • Private Space"
                                } else {
                                    "Connected Couple • Private Space"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = bottomBar
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Couple Connection Banner with Overlapping Avatars
                item {
                    CoupleConnectionHeader(
                        myName = myName,
                        partnerName = partnerName,
                        daysTogether = daysTogether,
                        onClick = onOpenSpace
                    )
                }

                // Prominent Messages Option Hero Card
                item {
                    CoupleMessagesHeroCard(
                        partnerName = partnerName,
                        unreadCount = state.unreadCount,
                        lastMessagePreview = couple.lastMessagePreview,
                        onClick = onOpenMessages
                    )
                }

                // Quick Call Partner & Call History Card
                item {
                    CoupleCallingQuickSection(
                        partnerName = partnerName,
                        totalCalls = state.calls.count { !it.isActive() },
                        missedCalls = state.missedCallCount,
                        onStartVoiceCall = { onStartCall(false) },
                        onStartVideoCall = { onStartCall(true) },
                        onOpenCallHistory = onOpenCallHistory
                    )
                }

                // Quick Actions: Share Location & Plan Event
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "COUPLE ACTIONS",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CoupleQuickTile(
                                title = stringResource(R.string.share_location),
                                subtitle = "Drop live GPS pin",
                                icon = Icons.Default.LocationOn,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                onClick = onShareLocationQuick,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_share_location_button")
                            )
                            CoupleQuickTile(
                                title = stringResource(R.string.plan_event),
                                subtitle = "Create a date plan",
                                icon = Icons.Default.CalendarMonth,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                onClick = onPlanEventQuick,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_plan_event_button")
                            )
                        }
                    }
                }

                // Next Upcoming Event Card or Empty Prompt
                item {
                    NextEventHomeSection(
                        nextEvent = nextEvent,
                        totalUpcoming = state.events.count { !it.completed },
                        onOpenEvents = onOpenEvents,
                        onPlanEventQuick = onPlanEventQuick
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun CoupleConnectionHeader(
    myName: String,
    partnerName: String,
    daysTogether: Long?,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_couple_header_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.width(86.dp).height(52.dp)) {
                    AvatarBadge(
                        title = myName,
                        avatarColorHex = 0xFFC84B66,
                        isOnline = false,
                        size = 48.dp,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )
                    AvatarBadge(
                        title = partnerName,
                        avatarColorHex = 0xFFE07A5F,
                        isOnline = true,
                        size = 48.dp,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .align(Alignment.BottomCenter)
                            .offset(y = 2.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = "Connected",
                            tint = RosePrimary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Connected with $partnerName",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (daysTogether != null) {
                            "Day $daysTogether of your story"
                        } else {
                            "Tap to set your anniversary date"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CoupleMessagesHeroCard(
    partnerName: String,
    unreadCount: Int,
    lastMessagePreview: String,
    onClick: () -> Unit
) {
    val gradient = Brush.linearGradient(
        colors = listOf(RosePrimary, RoseDark, TerracottaSecondary)
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(gradient)
            .clickable(onClick = onClick)
            .padding(22.dp)
            .testTag("home_messages_option")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = stringResource(R.string.messages),
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.24f)
                ) {
                    Text(
                        text = if (unreadCount > 0) "$unreadCount new" else "Private Chat",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.messages),
                    style = MaterialTheme.typography.headlineLarge,
                    color = Color.White
                )
                Text(
                    text = lastMessagePreview.ifBlank {
                        "Send $partnerName a sweet note, voice memo, or live location pin"
                    },
                    color = Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.open_messages),
                    color = RosePrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = RosePrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun CoupleQuickTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(containerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 15.sp
                )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

@Composable
private fun CoupleCallingQuickSection(
    partnerName: String,
    totalCalls: Int,
    missedCalls: Int,
    onStartVoiceCall: () -> Unit,
    onStartVideoCall: () -> Unit,
    onOpenCallHistory: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CALL $partnerName".uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onOpenCallHistory,
                modifier = Modifier.testTag("home_call_history_button")
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = when {
                        missedCalls > 0 -> "History ($missedCalls missed)"
                        totalCalls > 0 -> "History ($totalCalls)"
                        else -> stringResource(R.string.call_history)
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CoupleQuickTile(
                title = stringResource(R.string.voice_call),
                subtitle = "Ring $partnerName live",
                icon = Icons.Default.Call,
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                onClick = onStartVoiceCall,
                modifier = Modifier
                    .weight(1f)
                    .testTag("home_voice_call_button")
            )
            CoupleQuickTile(
                title = stringResource(R.string.video_call),
                subtitle = "Live camera & hearts",
                icon = Icons.Default.Videocam,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = onStartVideoCall,
                modifier = Modifier
                    .weight(1f)
                    .testTag("home_video_call_button")
            )
        }
    }
}

@Composable
private fun NextEventHomeSection(
    nextEvent: CoupleEvent?,
    totalUpcoming: Int,
    onOpenEvents: () -> Unit,
    onPlanEventQuick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "NEXT SHARED PLAN",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onOpenEvents,
                modifier = Modifier.testTag("home_view_all_events_button")
            ) {
                Text(
                    text = if (totalUpcoming > 0) "All plans ($totalUpcoming)" else "Open Planner",
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (nextEvent != null) {
            val formattedDate = remember(nextEvent.eventTimeMillis) {
                SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault())
                    .format(Date(nextEvent.eventTimeMillis))
            }
            val countdownLabel = remember(nextEvent.eventTimeMillis) {
                val diffMillis = nextEvent.eventTimeMillis - System.currentTimeMillis()
                val days = TimeUnit.MILLISECONDS.toDays(diffMillis)
                when {
                    diffMillis < 0 -> "Happening / Today"
                    days == 0L -> "Today"
                    days == 1L -> "Tomorrow"
                    else -> "In $days days"
                }
            }

            Card(
                onClick = onOpenEvents,
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_next_event_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.EventAvailable,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = countdownLabel,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = nextEvent.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(formattedDate)
                                if (nextEvent.venueName.isNotBlank()) {
                                    append(" • ")
                                    append(nextEvent.venueName)
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Open Events",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        } else {
            Card(
                onClick = onPlanEventQuick,
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_empty_event_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_couple_hero),
                        contentDescription = "Plan your next date",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(92.dp, 68.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Plan your next date",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Add a dinner, movie night, or weekend trip with shared checklists",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Plan Event",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
