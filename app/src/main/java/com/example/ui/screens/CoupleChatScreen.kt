package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.data.location.LocationHelper
import com.example.data.location.ResolvedLocation
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.CoupleMessage
import com.example.data.model.CoupleMessageType
import com.example.ui.components.AvatarBadge
import com.example.ui.components.LocationPinCard
import com.example.ui.components.ReactionPicker
import com.example.ui.components.VoiceWaveform
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RosePrimary
import com.example.ui.theme.WallpaperBlushRose
import com.example.ui.theme.WallpaperCandlelight
import com.example.ui.theme.WallpaperSoftCream
import com.example.ui.theme.WallpaperVelvetNight
import com.example.ui.viewmodel.CoupleUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoupleChatScreen(
    state: CoupleUiState,
    onNavigateHome: () -> Unit,
    onOpenEvents: () -> Unit,
    onSendText: (String) -> Unit,
    onSendVoiceNote: (Int) -> Unit,
    onSendImage: (String) -> Unit,
    onSendLocation: (Double, Double, String, String) -> Unit,
    onToggleReaction: (CoupleMessage, String) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onStartCall: (Boolean) -> Unit,
    onOpenCallHistory: () -> Unit,
    onSetReplyingTo: (CoupleMessage?) -> Unit,
    onMarkMessagesRead: () -> Unit,
    onConsumeLocationSheetRequest: () -> Unit,
    bottomBar: @Composable () -> Unit = {}
) {
    BackHandler { onNavigateHome() }

    val couple = state.coupleSpace ?: return
    val myUid = state.currentUserId
    val partnerName = couple.partnerNameFor(myUid)
    val messages = state.messages
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var isRecordingAudio by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var selectedMessageId by remember { mutableStateOf<String?>(null) }

    // GPS Location sharing dialog state
    var showLocationDialog by remember { mutableStateOf(false) }
    var isFetchingGps by remember { mutableStateOf(false) }
    var resolvedLocation by remember { mutableStateOf<ResolvedLocation?>(null) }
    var locationError by remember { mutableStateOf<String?>(null) }
    var locationNote by remember { mutableStateOf("") }

    fun fetchDeviceGps() {
        isFetchingGps = true
        locationError = null
        scope.launch {
            LocationHelper.fetchCurrentLocation(context)
                .onSuccess { loc ->
                    resolvedLocation = loc
                    isFetchingGps = false
                }
                .onFailure { err ->
                    locationError = err.localizedMessage ?: "Unable to read GPS location."
                    isFetchingGps = false
                }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        showLocationDialog = true
        if (granted) {
            fetchDeviceGps()
        } else {
            locationError = "Location permission is needed to attach your live GPS pin."
        }
    }

    fun triggerLocationFlow() {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        locationNote = ""
        if (hasFine || hasCoarse) {
            showLocationDialog = true
            fetchDeviceGps()
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            )
        }
    }

    // Trigger location dialog if opened via Home Quick Action
    LaunchedEffect(state.openLocationSheetRequest) {
        if (state.openLocationSheetRequest) {
            onConsumeLocationSheetRequest()
            triggerLocationFlow()
        }
    }

    // Mark partner messages read whenever list updates while chat is open
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
            onMarkMessagesRead()
        }
    }

    // Voice note timer
    LaunchedEffect(isRecordingAudio) {
        if (isRecordingAudio) {
            recordingSeconds = 0
            while (isRecordingAudio) {
                delay(1000)
                recordingSeconds++
            }
        }
    }

    // Zero-permission Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let { onSendImage(it.toString()) }
    }

    val backdropColor = when (couple.wallpaperTheme) {
        "BlushRose" -> WallpaperBlushRose
        "Candlelight" -> WallpaperCandlelight
        "VelvetNight" -> WallpaperVelvetNight
        else -> WallpaperSoftCream
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateHome,
                        modifier = Modifier.testTag("couple_chat_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Home"
                        )
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AvatarBadge(
                            title = partnerName,
                            avatarColorHex = 0xFFC84B66,
                            isOnline = true,
                            size = 40.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = partnerName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Connected Couple • Private",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenCallHistory,
                        modifier = Modifier.testTag("couple_call_history_button")
                    ) {
                        Icon(Icons.Default.History, contentDescription = stringResource(R.string.call_history))
                    }
                    IconButton(
                        onClick = { onStartCall(false) },
                        modifier = Modifier.testTag("couple_voice_call_button")
                    ) {
                        Icon(Icons.Default.Call, contentDescription = stringResource(R.string.voice_call))
                    }
                    IconButton(
                        onClick = { onStartCall(true) },
                        modifier = Modifier.testTag("couple_video_call_button")
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = stringResource(R.string.video_call))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = bottomBar
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(backdropColor)
                .imePadding()
        ) {
            if (messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = null,
                                tint = RosePrimary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Text(
                            text = "Just You & $partnerName",
                            style = MaterialTheme.typography.titleLarge,
                            color = if (couple.wallpaperTheme == "VelvetNight") Color.White else MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Say hello, drop your live GPS location pin, or share a planned date together.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (couple.wallpaperTheme == "VelvetNight") Color.White.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        CoupleMessageBubble(
                            message = msg,
                            isFromMe = msg.senderUid == myUid,
                            isSelected = selectedMessageId == msg.id,
                            onSelect = {
                                selectedMessageId = if (selectedMessageId == msg.id) null else msg.id
                            },
                            onReply = {
                                onSetReplyingTo(msg)
                                selectedMessageId = null
                            },
                            onDelete = {
                                onDeleteMessage(msg.id)
                                selectedMessageId = null
                            },
                            onToggleReaction = { emoji ->
                                onToggleReaction(msg, emoji)
                                selectedMessageId = null
                            },
                            onOpenLocation = { lat, lng, label ->
                                LocationHelper.openLocationInMaps(context, lat, lng, label)
                            },
                            onOpenEvents = onOpenEvents,
                            onCallBack = onStartCall
                        )
                    }
                }
            }

            // Quote-reply banner
            AnimatedVisibility(
                visible = state.replyingToMessage != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                state.replyingToMessage?.let { target ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(34.dp)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Replying to ${target.senderName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = target.content,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onSetReplyingTo(null) }) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel reply", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // Composer Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRecordingAudio) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Recording voice note • ${recordingSeconds}s",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            IconButton(onClick = { isRecordingAudio = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel recording")
                            }
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .clickable {
                                        val duration = recordingSeconds.coerceAtLeast(1)
                                        isRecordingAudio = false
                                        onSendVoiceNote(duration)
                                    }
                                    .testTag("send_voice_note_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send voice note",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { triggerLocationFlow() },
                            modifier = Modifier.testTag("share_location_chat_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = stringResource(R.string.share_location),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        IconButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("attach_photo_chat_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AttachFile,
                                contentDescription = "Attach photo",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = { Text(stringResource(R.string.type_message_hint), fontSize = 14.sp) },
                            maxLines = 4,
                            shape = RoundedCornerShape(22.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("couple_message_input")
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        if (inputText.isBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .clickable { isRecordingAudio = true }
                                    .testTag("record_voice_note_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = "Record voice note",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .clickable {
                                        val msg = inputText
                                        inputText = ""
                                        onSendText(msg)
                                    }
                                    .testTag("couple_send_message_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send",
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // GPS Location Sharing Confirmation Dialog
    if (showLocationDialog) {
        AlertDialog(
            onDismissRequest = { showLocationDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = null, tint = RosePrimary)
                    Text(stringResource(R.string.share_location))
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when {
                        isFetchingGps -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                Text("Getting your current GPS pin…", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        resolvedLocation != null -> {
                            val loc = resolvedLocation!!
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = loc.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontSize = 14.sp
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = LocationHelper.formatCoords(loc.latitude, loc.longitude),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = locationNote,
                                onValueChange = { locationNote = it.take(180) },
                                label = { Text("Add a note (optional)") },
                                placeholder = { Text("e.g. Waiting outside the café") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("location_note_input")
                            )
                        }
                        else -> {
                            Text(
                                text = locationError ?: "Could not fetch GPS coordinates.",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            OutlinedButton(
                                onClick = { fetchDeviceGps() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Retry GPS Lock")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val loc = resolvedLocation ?: return@Button
                        showLocationDialog = false
                        onSendLocation(loc.latitude, loc.longitude, loc.label, locationNote)
                    },
                    enabled = resolvedLocation != null && !isFetchingGps,
                    modifier = Modifier.testTag("confirm_share_location_button")
                ) {
                    Text("Send Pin")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLocationDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun CoupleMessageBubble(
    message: CoupleMessage,
    isFromMe: Boolean,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onReply: () -> Unit,
    onDelete: () -> Unit,
    onToggleReaction: (String) -> Unit,
    onOpenLocation: (Double, Double, String?) -> Unit,
    onOpenEvents: () -> Unit,
    onCallBack: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isFromMe) Alignment.End else Alignment.Start
    ) {
        if (isSelected) {
            ReactionPicker(visible = true, onSelectEmoji = onToggleReaction)
            Surface(
                shape = RoundedCornerShape(12.dp),
                tonalElevation = 4.dp,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clickable(onClick = onReply)
                            .padding(4.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "Reply", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reply", fontSize = 12.sp)
                    }
                    if (isFromMe) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clickable(onClick = onDelete)
                                .padding(4.dp)
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Delete", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        val bubbleShape = if (isFromMe) {
            RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
        } else {
            RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp)
        }

        val bubbleColor = if (isFromMe) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surface
        }

        val textColor = if (isFromMe) Color.White else MaterialTheme.colorScheme.onSurface

        Surface(
            shape = bubbleShape,
            color = bubbleColor,
            tonalElevation = if (isFromMe) 0.dp else 2.dp,
            shadowElevation = 1.dp,
            modifier = Modifier
                .widthIn(max = 296.dp)
                .clickable(onClick = onSelect)
                .testTag("couple_message_${message.id}")
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (!message.replyToContent.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isFromMe) Color.White.copy(alpha = 0.2f)
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(26.dp)
                                .background(if (isFromMe) Color.White else MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = message.replyToSender ?: "Reply",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isFromMe) Color.White else MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = message.replyToContent,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (isFromMe) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                when (message.parsedType()) {
                    CoupleMessageType.LOCATION -> {
                        val lat = message.latitude
                        val lng = message.longitude
                        if (lat != null && lng != null) {
                            LocationPinCard(
                                latitude = lat,
                                longitude = lng,
                                label = message.locationLabel,
                                note = message.content,
                                isFromMe = isFromMe,
                                onOpenInMaps = { onOpenLocation(lat, lng, message.locationLabel) }
                            )
                        } else {
                            Text(text = message.content, color = textColor, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    CoupleMessageType.EVENT -> {
                        SharedEventBubbleCard(
                            title = message.eventTitle ?: message.content,
                            subtitle = message.content,
                            eventTimeMillis = message.eventTimeMillis ?: 0L,
                            isFromMe = isFromMe,
                            onClick = onOpenEvents
                        )
                    }
                    CoupleMessageType.AUDIO -> {
                        VoiceWaveform(
                            totalDurationSec = (message.audioDurationSeconds ?: 5L).toInt(),
                            isFromMe = isFromMe
                        )
                    }
                    CoupleMessageType.IMAGE -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!message.mediaUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = message.mediaUri,
                                    contentDescription = "Shared photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(220.dp)
                                        .height(170.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                            }
                            if (message.content.isNotBlank() && message.content != "Shared a photo") {
                                Text(text = message.content, color = textColor, fontSize = 14.sp)
                            }
                        }
                    }
                    CoupleMessageType.CALL -> {
                        val isVideoCall = CallType.fromRaw(message.callType) == CallType.VIDEO
                        val status = CallStatus.fromRaw(message.callStatus)
                        CallSummaryBubbleCard(
                            summary = message.content,
                            isVideo = isVideoCall,
                            status = status,
                            isFromMe = isFromMe,
                            onCallBack = { onCallBack(isVideoCall) }
                        )
                    }
                    CoupleMessageType.TEXT -> {
                        Text(
                            text = message.content,
                            color = textColor,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val displayDate = message.createdAt?.toDate() ?: Date()
                    Text(
                        text = SimpleDateFormat("h:mm a", Locale.getDefault()).format(displayDate),
                        fontSize = 11.sp,
                        color = if (isFromMe) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isFromMe) {
                        Icon(
                            imageVector = if (message.readByPartner) Icons.Default.DoneAll else Icons.Default.Check,
                            contentDescription = if (message.readByPartner) "Read" else "Sent",
                            tint = if (message.readByPartner) Color(0xFFFFD8A8) else Color.White.copy(alpha = 0.75f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        if (message.reactions.isNotBlank()) {
            val emojis = message.reactions.split(",").filter { it.isNotBlank() }
            if (emojis.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    tonalElevation = 2.dp,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .padding(top = 2.dp, start = 4.dp, end = 4.dp)
                        .clickable(onClick = onSelect)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        emojis.forEach { emoji -> Text(text = emoji, fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedEventBubbleCard(
    title: String,
    subtitle: String,
    eventTimeMillis: Long,
    isFromMe: Boolean,
    onClick: () -> Unit
) {
    val dateText = remember(eventTimeMillis) {
        if (eventTimeMillis > 0L) {
            SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(eventTimeMillis))
        } else {
            "View in Couple Planner"
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isFromMe) Color.White.copy(alpha = 0.18f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
        modifier = Modifier
            .width(236.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isFromMe) Color.White else RosePrimary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CalendarMonth,
                    contentDescription = "Shared event",
                    tint = if (isFromMe) RosePrimary else Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SHARED PLAN",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isFromMe) Color.White.copy(alpha = 0.85f) else RosePrimary
                )
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = if (isFromMe) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = dateText,
                    fontSize = 12.sp,
                    color = if (isFromMe) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank() && subtitle != title) {
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = if (isFromMe) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CallSummaryBubbleCard(
    summary: String,
    isVideo: Boolean,
    status: CallStatus,
    isFromMe: Boolean,
    onCallBack: () -> Unit
) {
    val isMissedOrDeclined = status == CallStatus.MISSED || status == CallStatus.DECLINED
    val badgeBg = when {
        isFromMe -> Color.White.copy(alpha = 0.22f)
        isMissedOrDeclined -> MaterialTheme.colorScheme.errorContainer
        else -> EmeraldSuccess.copy(alpha = 0.16f)
    }
    val iconTint = when {
        isFromMe -> Color.White
        isMissedOrDeclined -> MaterialTheme.colorScheme.error
        else -> EmeraldSuccess
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isFromMe) Color.White.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = Modifier
            .width(236.dp)
            .clickable(onClick = onCallBack)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        isMissedOrDeclined -> Icons.AutoMirrored.Filled.CallMissed
                        isVideo -> Icons.Default.Videocam
                        else -> Icons.Default.Call
                    },
                    contentDescription = summary,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = summary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = if (isFromMe) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Tap to call back",
                    fontSize = 12.sp,
                    color = if (isFromMe) Color.White.copy(alpha = 0.85f) else RosePrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
