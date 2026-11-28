package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.location.LocationHelper
import com.example.data.model.CoupleEvent
import com.example.data.model.EventCategory
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RosePrimary
import com.example.ui.viewmodel.CoupleUiState
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventsScreen(
    state: CoupleUiState,
    onNavigateHome: () -> Unit,
    onCreateEvent: (
        title: String,
        category: EventCategory,
        eventTimeMillis: Long,
        venueName: String,
        latitude: Double?,
        longitude: Double?,
        notes: String,
        checklistItems: List<String>,
        alsoShareToChat: Boolean
    ) -> Unit,
    onToggleChecklistItem: (CoupleEvent, Int) -> Unit,
    onToggleRsvp: (CoupleEvent) -> Unit,
    onToggleCompleted: (CoupleEvent) -> Unit,
    onShareToChat: (CoupleEvent) -> Unit,
    onDeleteEvent: (String) -> Unit,
    onConsumePlanEventRequest: () -> Unit,
    bottomBar: @Composable () -> Unit = {}
) {
    BackHandler { onNavigateHome() }

    val context = LocalContext.current
    val myUid = state.currentUserId
    val partnerName = state.coupleSpace?.partnerNameFor(myUid) ?: "Partner"

    var showCompletedTab by remember { mutableStateOf(false) }
    var showPlanDialog by remember { mutableStateOf(false) }
    var eventPendingDelete by remember { mutableStateOf<CoupleEvent?>(null) }

    LaunchedEffect(state.openPlanEventRequest) {
        if (state.openPlanEventRequest) {
            onConsumePlanEventRequest()
            showPlanDialog = true
        }
    }

    val upcomingEvents = remember(state.events) {
        state.events.filter { !it.completed }
    }
    val completedEvents = remember(state.events) {
        state.events.filter { it.completed }.reversed()
    }
    val displayedEvents = if (showCompletedTab) completedEvents else upcomingEvents

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Couple Plans",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "${upcomingEvents.size} upcoming • ${completedEvents.size} memories with $partnerName",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showPlanDialog = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.plan_event), fontWeight = FontWeight.SemiBold) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("plan_event_fab")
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilterChip(
                        selected = !showCompletedTab,
                        onClick = { showCompletedTab = false },
                        label = {
                            Text("${stringResource(R.string.upcoming_events)} (${upcomingEvents.size})")
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.EventAvailable,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag("filter_upcoming_events")
                    )
                    FilterChip(
                        selected = showCompletedTab,
                        onClick = { showCompletedTab = true },
                        label = {
                            Text("${stringResource(R.string.completed_events)} (${completedEvents.size})")
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag("filter_completed_events")
                    )
                }

                if (displayedEvents.isEmpty()) {
                    EmptyEventsState(
                        isMemoriesTab = showCompletedTab,
                        partnerName = partnerName,
                        onPlanClick = { showPlanDialog = true }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = 92.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(displayedEvents, key = { it.id }) { event ->
                            CoupleEventCard(
                                event = event,
                                myUid = myUid,
                                partnerName = partnerName,
                                onToggleChecklist = { idx -> onToggleChecklistItem(event, idx) },
                                onToggleRsvp = { onToggleRsvp(event) },
                                onShareToChat = { onShareToChat(event) },
                                onAddToCalendar = {
                                    LocationHelper.openAddToCalendar(
                                        context = context,
                                        title = event.title,
                                        venue = event.venueName,
                                        notes = event.notes,
                                        startTimeMillis = event.eventTimeMillis
                                    )
                                },
                                onOpenInMaps = {
                                    val lat = event.latitude
                                    val lng = event.longitude
                                    if (lat != null && lng != null) {
                                        LocationHelper.openLocationInMaps(
                                            context = context,
                                            lat = lat,
                                            lng = lng,
                                            label = event.venueName.ifBlank { event.title }
                                        )
                                    }
                                },
                                onToggleCompleted = { onToggleCompleted(event) },
                                onRequestDelete = { eventPendingDelete = event }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPlanDialog) {
        PlanEventDialog(
            isBusy = state.isActionBusy,
            onDismiss = { showPlanDialog = false },
            onSave = { title, category, millis, venue, lat, lng, notes, checklist, shareToChat ->
                showPlanDialog = false
                onCreateEvent(title, category, millis, venue, lat, lng, notes, checklist, shareToChat)
            }
        )
    }

    eventPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { eventPendingDelete = null },
            title = { Text("Remove this plan?") },
            text = {
                Text("\"${target.title}\" will be deleted for both you and $partnerName.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteEvent(target.id)
                        eventPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_event_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { eventPendingDelete = null }) {
                    Text("Keep")
                }
            }
        )
    }
}

@Composable
private fun EmptyEventsState(
    isMemoriesTab: Boolean,
    partnerName: String,
    onPlanClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_couple_hero),
                    contentDescription = "Shared couple plans",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(144.dp)
                        .clip(RoundedCornerShape(18.dp))
                )
                Text(
                    text = if (isMemoriesTab) "No saved memories yet" else "No upcoming plans yet",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = if (isMemoriesTab) {
                        "Completed dates and trips with $partnerName will be treasured right here."
                    } else {
                        "Plan a cozy dinner, movie night, or weekend getaway with shared checklists and map pins."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!isMemoriesTab) {
                    Button(
                        onClick = onPlanClick,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("empty_plan_event_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Create Your First Plan", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CoupleEventCard(
    event: CoupleEvent,
    myUid: String,
    partnerName: String,
    onToggleChecklist: (Int) -> Unit,
    onToggleRsvp: () -> Unit,
    onShareToChat: () -> Unit,
    onAddToCalendar: () -> Unit,
    onOpenInMaps: () -> Unit,
    onToggleCompleted: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val category = event.parsedCategory()
    val checklist = remember(event.checklist) { event.parsedChecklist() }
    val iConfirmed = myUid in event.confirmedUids
    val bothConfirmed = event.confirmedUids.size >= 2

    val formattedDate = remember(event.eventTimeMillis) {
        if (event.eventTimeMillis > 0L) {
            SimpleDateFormat("EEE, MMM d, yyyy • h:mm a", Locale.getDefault())
                .format(Date(event.eventTimeMillis))
        } else {
            "Date TBD"
        }
    }

    val countdownText = remember(event.eventTimeMillis, event.completed) {
        if (event.completed) {
            "Completed"
        } else {
            val diff = event.eventTimeMillis - System.currentTimeMillis()
            val days = TimeUnit.MILLISECONDS.toDays(diff)
            when {
                diff < 0 -> "Today / Past"
                days == 0L -> "Today"
                days == 1L -> "Tomorrow"
                else -> "In $days days"
            }
        }
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("event_card_${event.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top badges & quick icons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = category.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (event.completed) {
                            EmeraldSuccess.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        }
                    ) {
                        Text(
                            text = countdownText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (event.completed) EmeraldSuccess else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onToggleCompleted,
                        modifier = Modifier.testTag("toggle_complete_event_${event.id}")
                    ) {
                        Icon(
                            imageVector = if (event.completed) Icons.Default.Restore else Icons.Outlined.CheckCircle,
                            contentDescription = if (event.completed) "Move to upcoming" else "Mark completed",
                            tint = if (event.completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onRequestDelete,
                        modifier = Modifier.testTag("delete_event_${event.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete event",
                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                        )
                    }
                }
            }

            // Title & Time
            Text(
                text = event.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = RosePrimary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Venue + Maps pin
            if (event.venueName.isNotBlank() || (event.latitude != null && event.longitude != null)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = RosePrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = event.venueName.ifBlank { "Pinned GPS location" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (event.latitude != null && event.longitude != null) {
                        TextButton(
                            onClick = onOpenInMaps,
                            modifier = Modifier.testTag("event_open_maps_${event.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Maps", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Notes
            if (event.notes.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = event.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Shared Checklist
            if (checklist.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val doneCount = checklist.count { it.done }
                    Text(
                        text = "SHARED CHECKLIST ($doneCount/${checklist.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    checklist.forEachIndexed { index, entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleChecklist(index) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = entry.done,
                                onCheckedChange = { onToggleChecklist(index) }
                            )
                            Text(
                                text = entry.text,
                                style = MaterialTheme.typography.bodyMedium,
                                textDecoration = if (entry.done) TextDecoration.LineThrough else TextDecoration.None,
                                color = if (entry.done) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))

            // RSVP + Share + Calendar actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onToggleRsvp,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = when {
                            bothConfirmed -> EmeraldSuccess
                            iConfirmed -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.primary
                        },
                        contentColor = when {
                            bothConfirmed -> Color.White
                            iConfirmed -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> Color.White
                        }
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("event_rsvp_${event.id}")
                ) {
                    Icon(
                        imageVector = when {
                            bothConfirmed -> Icons.Default.CheckCircle
                            iConfirmed -> Icons.Default.Favorite
                            else -> Icons.Outlined.FavoriteBorder
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            bothConfirmed -> stringResource(R.string.confirmed)
                            iConfirmed -> "You're In • Waiting $partnerName"
                            else -> stringResource(R.string.im_in)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onShareToChat,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("event_share_chat_${event.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.share_to_chat),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Chat", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                IconButton(
                    onClick = onAddToCalendar,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .testTag("event_calendar_${event.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = stringResource(R.string.add_to_calendar),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanEventDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        category: EventCategory,
        eventTimeMillis: Long,
        venueName: String,
        latitude: Double?,
        longitude: Double?,
        notes: String,
        checklistItems: List<String>,
        alsoShareToChat: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(EventCategory.DATE_NIGHT) }
    var venueName by remember { mutableStateOf("") }
    var pinnedLat by remember { mutableStateOf<Double?>(null) }
    var pinnedLng by remember { mutableStateOf<Double?>(null) }
    var isFetchingGps by remember { mutableStateOf(false) }
    var gpsError by remember { mutableStateOf<String?>(null) }
    var notes by remember { mutableStateOf("") }
    var checklistInput by remember { mutableStateOf("") }
    val checklistItems = remember { mutableStateListOf<String>() }
    var alsoShareToChat by remember { mutableStateOf(true) }

    // Default event date: tomorrow at 7:00 PM
    val initialCal = remember {
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 19)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }
    var selectedDateUtcMillis by remember { mutableLongStateOf(initialCal.timeInMillis) }
    var selectedHour by remember { mutableIntStateOf(19) }
    var selectedMinute by remember { mutableIntStateOf(0) }
    var showDatePicker by remember { mutableStateOf(false) }

    val combinedMillis = remember(selectedDateUtcMillis, selectedHour, selectedMinute) {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = selectedDateUtcMillis
        }
        Calendar.getInstance().apply {
            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, selectedHour)
            set(Calendar.MINUTE, selectedMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val formattedDateLabel = remember(combinedMillis) {
        SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()).format(Date(combinedMillis))
    }
    val formattedTimeLabel = remember(combinedMillis) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(combinedMillis))
    }

    fun fetchVenueGps() {
        isFetchingGps = true
        gpsError = null
        scope.launch {
            LocationHelper.fetchCurrentLocation(context)
                .onSuccess { loc ->
                    pinnedLat = loc.latitude
                    pinnedLng = loc.longitude
                    if (venueName.isBlank()) {
                        venueName = loc.label.take(160)
                    }
                    isFetchingGps = false
                }
                .onFailure { err ->
                    gpsError = err.localizedMessage ?: "Unable to fetch GPS pin."
                    isFetchingGps = false
                }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchVenueGps()
        } else {
            gpsError = "Location permission is required to attach your GPS pin."
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 540.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.plan_event),
                        style = MaterialTheme.typography.headlineMedium
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text("Event Title") },
                    placeholder = { Text("e.g. Sunset Rooftop Dinner") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("event_title_input")
                )

                // Category Chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "CATEGORY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EventCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                }

                // Date & Time selection
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "DATE & TIME",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showDatePicker = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("event_pick_date_button")
                        ) {
                            Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(formattedDateLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = formattedTimeLabel,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    // Quick time presets
                    val presets = listOf(
                        "12:00 PM" to (12 to 0),
                        "5:30 PM" to (17 to 30),
                        "7:00 PM" to (19 to 0),
                        "8:30 PM" to (20 to 30)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presets.forEach { (label, hm) ->
                            FilterChip(
                                selected = selectedHour == hm.first && selectedMinute == hm.second,
                                onClick = {
                                    selectedHour = hm.first
                                    selectedMinute = hm.second
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                // Venue + GPS attach
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = venueName,
                        onValueChange = { venueName = it.take(160) },
                        label = { Text("Venue / Place (optional)") },
                        placeholder = { Text("e.g. La Bella Bistro or Beach Pier") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("event_venue_input")
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val hasFine = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_FINE_LOCATION
                                ) == PackageManager.PERMISSION_GRANTED
                                val hasCoarse = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasFine || hasCoarse) {
                                    fetchVenueGps()
                                } else {
                                    locationPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                            Manifest.permission.ACCESS_FINE_LOCATION
                                        )
                                    )
                                }
                            },
                            enabled = !isFetchingGps,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("event_attach_gps_button")
                        ) {
                            if (isFetchingGps) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Locating…")
                            } else {
                                Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (pinnedLat != null) "GPS Pinned" else "Attach My GPS")
                            }
                        }

                        if (pinnedLat != null && pinnedLng != null) {
                            TextButton(
                                onClick = {
                                    pinnedLat = null
                                    pinnedLng = null
                                }
                            ) {
                                Text("Clear Pin", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    gpsError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                // Notes
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(500) },
                    label = { Text("Notes / Details (optional)") },
                    placeholder = { Text("Dress code, reservation details, surprises…") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("event_notes_input")
                )

                // Checklist Builder
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "SHARED CHECKLIST (${checklistItems.size}/20)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = checklistInput,
                            onValueChange = { checklistInput = it.take(100) },
                            placeholder = { Text("e.g. Book table, Bring camera") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("event_checklist_input")
                        )
                        IconButton(
                            onClick = {
                                val clean = checklistInput.trim()
                                if (clean.isNotEmpty() && checklistItems.size < 20) {
                                    checklistItems.add(clean)
                                    checklistInput = ""
                                }
                            },
                            enabled = checklistInput.isNotBlank() && checklistItems.size < 20,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .testTag("event_add_checklist_item_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add checklist item",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    checklistItems.forEachIndexed { idx, item ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = item,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { checklistItems.removeAt(idx) }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Remove item",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Share to chat toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Share invite card to chat",
                            style = MaterialTheme.typography.titleMedium,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Posts a lovely event card in your private conversation",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = alsoShareToChat,
                        onCheckedChange = { alsoShareToChat = it },
                        modifier = Modifier.testTag("event_share_chat_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onSave(
                                title.trim(),
                                selectedCategory,
                                combinedMillis,
                                venueName.trim(),
                                pinnedLat,
                                pinnedLng,
                                notes.trim(),
                                checklistItems.toList(),
                                alsoShareToChat
                            )
                        },
                        enabled = title.isNotBlank() && !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("save_event_button")
                    ) {
                        Text("Save Plan", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = selectedDateUtcMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { selectedDateUtcMillis = it }
                        showDatePicker = false
                    }
                ) {
                    Text("Done")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
