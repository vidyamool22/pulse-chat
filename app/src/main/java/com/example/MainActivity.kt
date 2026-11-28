package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.repository.CoupleRepository
import com.example.ui.auth.authStateFlow
import com.example.ui.auth.signOutUser
import com.example.ui.components.CallDialog
import com.example.ui.components.CallHistorySheet
import com.example.ui.components.PulseBottomNavigationBar
import com.example.ui.components.PulseNavigationRail
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CoupleChatScreen
import com.example.ui.screens.CoupleSpaceScreen
import com.example.ui.screens.EventsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PairingScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.CoupleTab
import com.example.ui.viewmodel.CoupleUiState
import com.example.ui.viewmodel.CoupleViewModel
import com.example.ui.viewmodel.StreamState
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                CoupleAppRoot()
            }
        }
    }
}

@Composable
private fun CoupleAppRoot() {
    val authUser by Firebase.auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    val context = LocalContext.current
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val appScope = rememberCoroutineScope()

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        val currentUser = authUser
        if (currentUser == null) {
            AuthScreen(onAuthSuccess = {})
        } else {
            key(currentUser.uid) {
                val viewModel: CoupleViewModel = viewModel(
                    key = currentUser.uid,
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY])
                            val db = FirebaseFirestore.getInstance(
                                app.getString(R.string.firestore_database_id)
                            )
                            CoupleViewModel(
                                repository = CoupleRepository(db),
                                currentUserId = currentUser.uid,
                                defaultDisplayName = currentUser.displayName
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "Partner"
                            )
                        }
                    }
                )

                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val activeCallCandidates by viewModel.activeCallCandidates.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(state.snackbarMessage) {
                    val message = state.snackbarMessage
                    if (!message.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(message)
                        viewModel.clearSnackbar()
                    }
                }

                val handleSignOut: () -> Unit = {
                    signOutUser(
                        credentialManager = credentialManager,
                        scope = appScope
                    )
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    val profileState = state.profileState
                    val coupleState = state.coupleState

                    when {
                        profileState is StreamState.Loading || coupleState is StreamState.Loading -> {
                            LoadingCoupleState()
                        }
                        profileState is StreamState.Error -> {
                            ErrorCoupleState(
                                message = profileState.message,
                                onSignOut = handleSignOut
                            )
                        }
                        coupleState is StreamState.Error -> {
                            ErrorCoupleState(
                                message = coupleState.message,
                                onSignOut = handleSignOut
                            )
                        }
                        else -> {
                            val couple = state.coupleSpace
                            if (couple == null || couple.status != "CONNECTED") {
                                PairingScreen(
                                    myDisplayName = state.userProfile?.displayName
                                        ?.ifBlank { currentUser.displayName ?: "Partner" }
                                        ?: (currentUser.displayName ?: "Partner"),
                                    coupleSpace = couple,
                                    isBusy = state.isActionBusy,
                                    onCreateSpace = { viewModel.createCoupleSpace() },
                                    onJoinWithCode = { code -> viewModel.joinCoupleByCode(code) },
                                    onCancelPendingSpace = { viewModel.cancelPendingSpace() },
                                    onAcknowledgeDisconnected = { viewModel.acknowledgeDisconnectedSpace() },
                                    onCopyFeedback = { msg -> viewModel.showMessage(msg) },
                                    onSignOut = handleSignOut
                                )
                            } else {
                                ConnectedCoupleShell(
                                    state = state,
                                    viewModel = viewModel,
                                    onSignOut = handleSignOut
                                )
                            }
                        }
                    }

                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 84.dp, start = 16.dp, end = 16.dp)
                    )
                }

                if (state.showCallHistorySheet) {
                    val partnerName = state.coupleSpace?.partnerNameFor(state.currentUserId) ?: "My Partner"
                    CallHistorySheet(
                        calls = state.calls,
                        myUid = state.currentUserId,
                        partnerName = partnerName,
                        onDismiss = { viewModel.closeCallHistory() },
                        onStartCall = { isVideo -> viewModel.startCall(isVideo) },
                        onDeleteCall = { callId -> viewModel.deleteCallHistoryItem(callId) }
                    )
                }

                state.activeCall?.let { call ->
                    CallDialog(
                        call = call,
                        myUid = state.currentUserId,
                        iceCandidates = activeCallCandidates,
                        onAccept = { viewModel.acceptIncomingCall() },
                        onDecline = { viewModel.declineIncomingCall() },
                        onEndOrCancel = { elapsed -> viewModel.endOrCancelActiveCall(elapsed) },
                        onToggleMute = { viewModel.toggleCallMute() },
                        onToggleVideo = { viewModel.toggleCallVideo() },
                        onSendReaction = { emoji -> viewModel.sendCallReaction(emoji) },
                        onPublishOffer = { sdp -> viewModel.publishWebRtcOffer(call.id, sdp) },
                        onPublishAnswer = { sdp -> viewModel.publishWebRtcAnswer(call.id, sdp) },
                        onSendIceCandidate = { sdpMid, sdpMLineIndex, candidate ->
                            viewModel.sendWebRtcIceCandidate(call, sdpMid, sdpMLineIndex, candidate)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectedCoupleShell(
    state: CoupleUiState,
    viewModel: CoupleViewModel,
    onSignOut: () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        val bottomBarSlot: @Composable () -> Unit = {
            if (!useRail) {
                PulseBottomNavigationBar(
                    currentTab = state.currentTab,
                    unreadCount = state.unreadCount,
                    onSelectTab = { viewModel.selectTab(it) }
                )
            }
        }

        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail) {
                PulseNavigationRail(
                    currentTab = state.currentTab,
                    unreadCount = state.unreadCount,
                    onSelectTab = { viewModel.selectTab(it) }
                )
            }

            Box(modifier = Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = state.currentTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "coupleTabTransition"
                ) { tab ->
                    when (tab) {
                        CoupleTab.HOME -> HomeScreen(
                            state = state,
                            onOpenMessages = { viewModel.selectTab(CoupleTab.MESSAGES) },
                            onStartCall = { isVideo -> viewModel.startCall(isVideo) },
                            onOpenCallHistory = { viewModel.openCallHistory() },
                            onShareLocationQuick = { viewModel.openMessagesAndShareLocation() },
                            onPlanEventQuick = { viewModel.openEventsAndPlanNew() },
                            onOpenEvents = { viewModel.selectTab(CoupleTab.EVENTS) },
                            onOpenSpace = { viewModel.selectTab(CoupleTab.SPACE) },
                            bottomBar = bottomBarSlot
                        )
                        CoupleTab.MESSAGES -> CoupleChatScreen(
                            state = state,
                            onNavigateHome = { viewModel.selectTab(CoupleTab.HOME) },
                            onOpenEvents = { viewModel.selectTab(CoupleTab.EVENTS) },
                            onSendText = { viewModel.sendTextMessage(it) },
                            onSendVoiceNote = { viewModel.sendVoiceNote(it) },
                            onSendImage = { viewModel.sendImageMessage(it) },
                            onSendLocation = { lat, lng, label, note ->
                                viewModel.sendLocationMessage(lat, lng, label, note)
                            },
                            onToggleReaction = { msg, emoji -> viewModel.toggleReaction(msg, emoji) },
                            onDeleteMessage = { viewModel.deleteMessage(it) },
                            onStartCall = { isVideo -> viewModel.startCall(isVideo) },
                            onOpenCallHistory = { viewModel.openCallHistory() },
                            onSetReplyingTo = { viewModel.setReplyingTo(it) },
                            onMarkMessagesRead = { viewModel.markVisibleMessagesRead() },
                            onConsumeLocationSheetRequest = { viewModel.consumeLocationSheetRequest() },
                            bottomBar = bottomBarSlot
                        )
                        CoupleTab.EVENTS -> EventsScreen(
                            state = state,
                            onNavigateHome = { viewModel.selectTab(CoupleTab.HOME) },
                            onCreateEvent = { title, category, millis, venue, lat, lng, notes, checklist, share ->
                                viewModel.createEvent(
                                    title = title,
                                    category = category,
                                    eventTimeMillis = millis,
                                    venueName = venue,
                                    latitude = lat,
                                    longitude = lng,
                                    notes = notes,
                                    checklistItems = checklist,
                                    alsoShareToChat = share
                                )
                            },
                            onToggleChecklistItem = { event, index ->
                                viewModel.toggleEventChecklistItem(event, index)
                            },
                            onToggleRsvp = { event -> viewModel.toggleEventRsvp(event) },
                            onToggleCompleted = { event -> viewModel.toggleEventCompleted(event) },
                            onShareToChat = { event -> viewModel.shareEventToChat(event) },
                            onDeleteEvent = { eventId -> viewModel.deleteEvent(eventId) },
                            onConsumePlanEventRequest = { viewModel.consumePlanEventRequest() },
                            bottomBar = bottomBarSlot
                        )
                        CoupleTab.SPACE -> CoupleSpaceScreen(
                            state = state,
                            onNavigateHome = { viewModel.selectTab(CoupleTab.HOME) },
                            onUpdateProfile = { name, bio -> viewModel.updateProfile(name, bio) },
                            onUpdateWallpaperTheme = { theme -> viewModel.updateWallpaperTheme(theme) },
                            onUpdateAnniversaryDate = { millis -> viewModel.updateAnniversaryDate(millis) },
                            onDisconnectSpace = { viewModel.disconnectCoupleSpace() },
                            onSignOut = onSignOut,
                            bottomBar = bottomBarSlot
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingCoupleState() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = "Opening your private couple space…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ErrorCoupleState(
    message: String,
    onSignOut: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.widthIn(max = 420.dp)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(42.dp)
                )
                Text(
                    text = "Unable to Connect",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("error_sign_out_button")
                ) {
                    Text("Sign Out & Try Again")
                }
            }
        }
    }
}
