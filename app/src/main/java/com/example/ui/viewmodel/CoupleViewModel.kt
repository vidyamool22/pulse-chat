package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.CallIceCandidate
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.CoupleCall
import com.example.data.model.CoupleEvent
import com.example.data.model.CoupleMessage
import com.example.data.model.CoupleMessageType
import com.example.data.model.CoupleSpace
import com.example.data.model.EventCategory
import com.example.data.model.UserProfile
import com.example.data.repository.CoupleRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CoupleTab {
    HOME,
    MESSAGES,
    EVENTS,
    SPACE
}

sealed interface StreamState<out T> {
    data object Loading : StreamState<Nothing>
    data class Success<T>(val data: T) : StreamState<T>
    data class Error(val message: String) : StreamState<Nothing>
}

data class CoupleUiState(
    val currentUserId: String = "",
    val currentTab: CoupleTab = CoupleTab.HOME,
    val profileState: StreamState<UserProfile?> = StreamState.Loading,
    val coupleState: StreamState<CoupleSpace?> = StreamState.Loading,
    val messages: List<CoupleMessage> = emptyList(),
    val events: List<CoupleEvent> = emptyList(),
    val calls: List<CoupleCall> = emptyList(),
    val isActionBusy: Boolean = false,
    val snackbarMessage: String? = null,
    val replyingToMessage: CoupleMessage? = null,
    val showCallHistorySheet: Boolean = false,
    val openLocationSheetRequest: Boolean = false,
    val openPlanEventRequest: Boolean = false
) {
    val userProfile: UserProfile?
        get() = (profileState as? StreamState.Success)?.data

    val coupleSpace: CoupleSpace?
        get() = (coupleState as? StreamState.Success)?.data

    val unreadCount: Int
        get() = messages.count { it.senderUid != currentUserId && !it.readByPartner }

    val activeCall: CoupleCall?
        get() = calls.firstOrNull { it.isActive() }

    val missedCallCount: Int
        get() = calls.count { it.status == CallStatus.MISSED.name && it.calleeUid == currentUserId }
}

private data class LocalUiOverrides(
    val currentTab: CoupleTab = CoupleTab.HOME,
    val isActionBusy: Boolean = false,
    val snackbarMessage: String? = null,
    val replyingToMessage: CoupleMessage? = null,
    val showCallHistorySheet: Boolean = false,
    val openLocationSheetRequest: Boolean = false,
    val openPlanEventRequest: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class CoupleViewModel(
    private val repository: CoupleRepository,
    val currentUserId: String,
    private val defaultDisplayName: String
) : ViewModel() {

    private val localState = MutableStateFlow(LocalUiOverrides())
    private var ringTimeoutJob: Job? = null

    init {
        viewModelScope.launch {
            val result = repository.ensureUserProfile(currentUserId, defaultDisplayName)
            result.onFailure { err ->
                showMessage(err.localizedMessage ?: "Could not initialize profile.")
            }
        }
    }

    private val profileFlow: StateFlow<StreamState<UserProfile?>> =
        repository.observeUserProfile(currentUserId)
            .map<UserProfile?, StreamState<UserProfile?>> { StreamState.Success(it) }
            .catch { error ->
                val firestoreError = unwrapFirestoreError(error)
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing user profile", root)
                emit(StreamState.Error(root.message ?: "Failed to load profile"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = StreamState.Loading
            )

    private val coupleFlow: StateFlow<StreamState<CoupleSpace?>> =
        profileFlow
            .flatMapLatest { profileState ->
                when (profileState) {
                    is StreamState.Loading -> flowOf(StreamState.Loading)
                    is StreamState.Error -> flowOf(StreamState.Error(profileState.message))
                    is StreamState.Success -> {
                        val coupleId = profileState.data?.coupleId.orEmpty()
                        if (coupleId.isBlank()) {
                            flowOf(StreamState.Success(null))
                        } else {
                            repository.observeCoupleSpace(coupleId, currentUserId)
                                .map<CoupleSpace?, StreamState<CoupleSpace?>> { StreamState.Success(it) }
                                .catch { error ->
                                    val firestoreError = unwrapFirestoreError(error)
                                    if (firestoreError == null && error is CancellationException) throw error
                                    val root = firestoreError ?: error
                                    Log.w(TAG, "Error observing couple space", root)
                                    emit(StreamState.Error(root.message ?: "Failed to load couple space"))
                                }
                        }
                    }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = StreamState.Loading
            )

    private val messagesFlow: StateFlow<List<CoupleMessage>> =
        coupleFlow
            .flatMapLatest { cState ->
                val couple = (cState as? StreamState.Success)?.data
                if (couple != null && couple.id.isNotBlank() && couple.status == "CONNECTED") {
                    repository.observeMessages(couple.id, currentUserId)
                        .catch { error ->
                            val firestoreError = unwrapFirestoreError(error)
                            if (firestoreError == null && error is CancellationException) throw error
                            Log.w(TAG, "Error observing messages", firestoreError ?: error)
                            emit(emptyList())
                        }
                } else {
                    flowOf(emptyList())
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptyList()
            )

    private val eventsFlow: StateFlow<List<CoupleEvent>> =
        coupleFlow
            .flatMapLatest { cState ->
                val couple = (cState as? StreamState.Success)?.data
                if (couple != null && couple.id.isNotBlank() && couple.status == "CONNECTED") {
                    repository.observeEvents(couple.id, currentUserId)
                        .catch { error ->
                            val firestoreError = unwrapFirestoreError(error)
                            if (firestoreError == null && error is CancellationException) throw error
                            Log.w(TAG, "Error observing events", firestoreError ?: error)
                            emit(emptyList())
                        }
                } else {
                    flowOf(emptyList())
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptyList()
            )

    private val callsFlow: StateFlow<List<CoupleCall>> =
        coupleFlow
            .flatMapLatest { cState ->
                val couple = (cState as? StreamState.Success)?.data
                if (couple != null && couple.id.isNotBlank() && couple.status == "CONNECTED") {
                    repository.observeCalls(couple.id, currentUserId)
                        .catch { error ->
                            val firestoreError = unwrapFirestoreError(error)
                            if (firestoreError == null && error is CancellationException) throw error
                            Log.w(TAG, "Error observing calls", firestoreError ?: error)
                            emit(emptyList())
                        }
                } else {
                    flowOf(emptyList())
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptyList()
            )

    val activeCallCandidates: StateFlow<List<CallIceCandidate>> =
        combine(coupleFlow, callsFlow) { cState, calls ->
            val couple = (cState as? StreamState.Success)?.data
            val activeCall = calls.firstOrNull { it.isActive() }
            if (couple != null && couple.id.isNotBlank() && couple.status == "CONNECTED" && activeCall != null) {
                couple.id to activeCall.id
            } else {
                null
            }
        }
            .distinctUntilChanged()
            .flatMapLatest { pair ->
                if (pair == null) {
                    flowOf(emptyList())
                } else {
                    repository.observeIceCandidates(pair.first, pair.second, currentUserId)
                        .catch { error ->
                            val firestoreError = unwrapFirestoreError(error)
                            if (firestoreError == null && error is CancellationException) throw error
                            Log.w(TAG, "Error observing ICE candidates", firestoreError ?: error)
                            emit(emptyList())
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptyList()
            )

    private val syncedDataFlow = combine(
        profileFlow,
        coupleFlow,
        messagesFlow,
        eventsFlow,
        callsFlow
    ) { profileState, coupleState, messages, events, calls ->
        SyncedCoupleData(profileState, coupleState, messages, events, calls)
    }

    val uiState: StateFlow<CoupleUiState> = combine(
        syncedDataFlow,
        localState
    ) { synced, local ->
        CoupleUiState(
            currentUserId = currentUserId,
            currentTab = local.currentTab,
            profileState = synced.profileState,
            coupleState = synced.coupleState,
            messages = synced.messages,
            events = synced.events,
            calls = synced.calls,
            isActionBusy = local.isActionBusy,
            snackbarMessage = local.snackbarMessage,
            replyingToMessage = local.replyingToMessage,
            showCallHistorySheet = local.showCallHistorySheet,
            openLocationSheetRequest = local.openLocationSheetRequest,
            openPlanEventRequest = local.openPlanEventRequest
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = CoupleUiState(currentUserId = currentUserId)
    )

    // --- Navigation & UI Triggers ---

    fun selectTab(tab: CoupleTab) {
        localState.update { it.copy(currentTab = tab) }
        if (tab == CoupleTab.MESSAGES) {
            markVisibleMessagesRead()
        }
    }

    fun openMessagesAndShareLocation() {
        localState.update {
            it.copy(
                currentTab = CoupleTab.MESSAGES,
                openLocationSheetRequest = true
            )
        }
    }

    fun consumeLocationSheetRequest() {
        localState.update { it.copy(openLocationSheetRequest = false) }
    }

    fun openEventsAndPlanNew() {
        localState.update {
            it.copy(
                currentTab = CoupleTab.EVENTS,
                openPlanEventRequest = true
            )
        }
    }

    fun consumePlanEventRequest() {
        localState.update { it.copy(openPlanEventRequest = false) }
    }

    fun setReplyingTo(message: CoupleMessage?) {
        localState.update { it.copy(replyingToMessage = message) }
    }

    fun clearSnackbar() {
        localState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(msg: String) {
        localState.update { it.copy(snackbarMessage = msg) }
    }

    fun openCallHistory() {
        localState.update { it.copy(showCallHistorySheet = true) }
    }

    fun closeCallHistory() {
        localState.update { it.copy(showCallHistorySheet = false) }
    }

    // --- Real-Time Couple Calling Actions ---

    fun startCall(isVideo: Boolean) {
        val couple = uiState.value.coupleSpace ?: return
        if (couple.status != "CONNECTED") return
        val existingActive = uiState.value.activeCall
        if (existingActive != null) {
            showMessage("A call is already active.")
            return
        }
        val myName = uiState.value.userProfile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
        val callType = if (isVideo) CallType.VIDEO else CallType.VOICE

        localState.update { it.copy(showCallHistorySheet = false) }
        viewModelScope.launch {
            repository.startCallSession(
                couple = couple,
                callerUid = currentUserId,
                callerName = myName,
                callType = callType
            ).onSuccess { newCallId ->
                scheduleRingTimeout(newCallId)
            }.onFailure { err ->
                showMessage(err.localizedMessage ?: "Could not start call.")
            }
        }
    }

    fun acceptIncomingCall() {
        val couple = uiState.value.coupleSpace ?: return
        val call = uiState.value.activeCall ?: return
        if (!call.isIncomingFor(currentUserId)) return
        ringTimeoutJob?.cancel()
        viewModelScope.launch {
            repository.acceptCallSession(couple.id, call.id)
                .onFailure { err -> showMessage(err.localizedMessage ?: "Could not accept call.") }
        }
    }

    fun declineIncomingCall() {
        val couple = uiState.value.coupleSpace ?: return
        val call = uiState.value.activeCall ?: return
        if (!call.isIncomingFor(currentUserId)) return
        ringTimeoutJob?.cancel()
        val myName = uiState.value.userProfile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
        viewModelScope.launch {
            repository.finishCallAndLogSummary(
                couple = couple,
                call = call,
                actorUid = currentUserId,
                actorName = myName,
                terminalStatus = CallStatus.DECLINED,
                durationSeconds = 0L
            ).onFailure { err ->
                showMessage(err.localizedMessage ?: "Could not decline call.")
            }
        }
    }

    fun endOrCancelActiveCall(elapsedSeconds: Long) {
        val couple = uiState.value.coupleSpace ?: return
        val call = uiState.value.activeCall ?: return
        ringTimeoutJob?.cancel()
        val myName = uiState.value.userProfile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
        val terminalStatus = if (call.parsedStatus() == CallStatus.CONNECTED) {
            CallStatus.ENDED
        } else {
            CallStatus.MISSED
        }
        val duration = if (terminalStatus == CallStatus.ENDED) elapsedSeconds.coerceAtLeast(1L) else 0L
        viewModelScope.launch {
            repository.finishCallAndLogSummary(
                couple = couple,
                call = call,
                actorUid = currentUserId,
                actorName = myName,
                terminalStatus = terminalStatus,
                durationSeconds = duration
            ).onFailure { err ->
                showMessage(err.localizedMessage ?: "Could not end call.")
            }
        }
    }

    fun toggleCallMute() {
        val couple = uiState.value.coupleSpace ?: return
        val call = uiState.value.activeCall ?: return
        val nextMuted = !call.isMyMuted(currentUserId)
        viewModelScope.launch {
            repository.updateCallMediaFlags(
                coupleId = couple.id,
                call = call,
                myUid = currentUserId,
                muted = nextMuted
            )
        }
    }

    fun toggleCallVideo() {
        val couple = uiState.value.coupleSpace ?: return
        val call = uiState.value.activeCall ?: return
        val nextVideo = !call.isMyVideoEnabled(currentUserId)
        viewModelScope.launch {
            repository.updateCallMediaFlags(
                coupleId = couple.id,
                call = call,
                myUid = currentUserId,
                videoEnabled = nextVideo
            )
        }
    }

    fun sendCallReaction(emoji: String) {
        val couple = uiState.value.coupleSpace ?: return
        val call = uiState.value.activeCall ?: return
        viewModelScope.launch {
            repository.sendCallReaction(
                coupleId = couple.id,
                call = call,
                senderUid = currentUserId,
                emoji = emoji
            )
        }
    }

    fun deleteCallHistoryItem(callId: String) {
        val couple = uiState.value.coupleSpace ?: return
        viewModelScope.launch {
            repository.deleteCallHistoryItem(couple.id, callId)
                .onSuccess { showMessage("Call entry removed.") }
                .onFailure { showMessage(it.localizedMessage ?: "Could not remove call entry.") }
        }
    }

    fun publishWebRtcOffer(callId: String, offerSdp: String) {
        val couple = uiState.value.coupleSpace ?: return
        viewModelScope.launch {
            repository.publishCallOffer(couple.id, callId, offerSdp)
                .onFailure { err ->
                    Log.w(TAG, "Failed to publish WebRTC offer: ${err.message}")
                }
        }
    }

    fun publishWebRtcAnswer(callId: String, answerSdp: String) {
        val couple = uiState.value.coupleSpace ?: return
        viewModelScope.launch {
            repository.publishCallAnswer(couple.id, callId, answerSdp)
                .onFailure { err ->
                    Log.w(TAG, "Failed to publish WebRTC answer: ${err.message}")
                }
        }
    }

    fun sendWebRtcIceCandidate(
        call: CoupleCall,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidate: String
    ) {
        val couple = uiState.value.coupleSpace ?: return
        viewModelScope.launch {
            repository.addIceCandidate(
                coupleId = couple.id,
                callId = call.id,
                memberUids = call.memberUids,
                senderUid = currentUserId,
                sdpMid = sdpMid,
                sdpMLineIndex = sdpMLineIndex,
                candidate = candidate
            )
        }
    }

    private fun scheduleRingTimeout(callId: String) {
        ringTimeoutJob?.cancel()
        ringTimeoutJob = viewModelScope.launch {
            delay(RING_TIMEOUT_MS)
            val currentCall = uiState.value.activeCall
            val couple = uiState.value.coupleSpace
            if (couple != null &&
                currentCall != null &&
                currentCall.id == callId &&
                currentCall.parsedStatus() == CallStatus.RINGING &&
                currentCall.isCaller(currentUserId)
            ) {
                val myName = uiState.value.userProfile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
                repository.finishCallAndLogSummary(
                    couple = couple,
                    call = currentCall,
                    actorUid = currentUserId,
                    actorName = myName,
                    terminalStatus = CallStatus.MISSED,
                    durationSeconds = 0L
                )
                showMessage("No answer — marked as missed call.")
            }
        }
    }

    // --- Pairing Actions ---

    fun createCoupleSpace() {
        val myName = uiState.value.userProfile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
        runAction {
            repository.createCoupleSpace(currentUserId, myName)
                .onSuccess { code -> showMessage("Invite code $code ready! Share it with your partner.") }
                .onFailure { showMessage(it.localizedMessage ?: "Failed to create couple space.") }
        }
    }

    fun joinCoupleByCode(code: String) {
        val myName = uiState.value.userProfile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
        runAction {
            repository.joinCoupleByCode(currentUserId, myName, code)
                .onSuccess { showMessage("Connected! Welcome to your private couple space.") }
                .onFailure { showMessage(it.localizedMessage ?: "Could not join with that invite code.") }
        }
    }

    fun cancelPendingSpace() {
        val couple = uiState.value.coupleSpace ?: return
        runAction {
            repository.cancelPendingCoupleSpace(currentUserId, couple.id, couple.inviteCode)
                .onSuccess { showMessage("Invite cancelled.") }
                .onFailure { showMessage(it.localizedMessage ?: "Could not cancel invite.") }
        }
    }

    fun disconnectCoupleSpace() {
        val couple = uiState.value.coupleSpace ?: return
        ringTimeoutJob?.cancel()
        runAction {
            repository.disconnectCoupleSpace(currentUserId, couple.id)
                .onSuccess {
                    localState.update { it.copy(currentTab = CoupleTab.HOME, replyingToMessage = null) }
                    showMessage("Couple space disconnected.")
                }
                .onFailure { showMessage(it.localizedMessage ?: "Could not disconnect couple space.") }
        }
    }

    fun acknowledgeDisconnectedSpace() {
        runAction {
            repository.clearLocalCoupleLink(currentUserId)
                .onFailure { showMessage(it.localizedMessage ?: "Could not reset pairing state.") }
        }
    }

    // --- Messaging Actions ---

    fun markVisibleMessagesRead() {
        val couple = uiState.value.coupleSpace ?: return
        if (couple.status != "CONNECTED") return
        val messages = uiState.value.messages
        viewModelScope.launch {
            repository.markPartnerMessagesRead(couple.id, messages, currentUserId)
        }
    }

    fun sendTextMessage(text: String) {
        val couple = uiState.value.coupleSpace ?: return
        if (text.isBlank()) return
        val myName = uiState.value.userProfile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
        val reply = uiState.value.replyingToMessage
        localState.update { it.copy(replyingToMessage = null) }
        viewModelScope.launch {
            repository.sendMessage(
                couple = couple,
                senderUid = currentUserId,
                senderName = myName,
                type = CoupleMessageType.TEXT,
                content = text,
                replyTo = reply
            ).onFailure { showMessage(it.localizedMessage ?: "Could not send message.") }
        }
    }

    fun sendVoiceNote(durationSeconds: Int) {
        val couple = uiState.value.coupleSpace ?: return
        val myName = uiState.value.userProfile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
        val reply = uiState.value.replyingToMessage
        localState.update { it.copy(replyingToMessage = null) }
        viewModelScope.launch {
            repository.sendMessage(
                couple = couple,
                senderUid = currentUserId,
                senderName = myName,
                type = CoupleMessageType.AUDIO,
                content = "Voice note",
                audioDurationSeconds = durationSeconds,
                replyTo = reply
            ).onFailure { showMessage(it.localizedMessage ?: "Could not send voice note.") }
        }
    }

    fun sendImageMessage(mediaUri: String) {
        val couple = uiState.value.coupleSpace ?: return
        val myName = uiState.value.userProfile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
        val reply = uiState.value.replyingToMessage
        localState.update { it.copy(replyingToMessage = null) }
        viewModelScope.launch {
            repository.sendMessage(
                couple = couple,
                senderUid = currentUserId,
                senderName = myName,
                type = CoupleMessageType.IMAGE,
                content = "Shared a photo",
                mediaUri = mediaUri,
                replyTo = reply
            ).onFailure { showMessage(it.localizedMessage ?: "Could not share photo.") }
        }
    }

    fun sendLocationMessage(latitude: Double, longitude: Double, label: String, note: String) {
        val couple = uiState.value.coupleSpace ?: return
        val myName = uiState.value.userProfile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
        val reply = uiState.value.replyingToMessage
        localState.update { it.copy(replyingToMessage = null) }
        viewModelScope.launch {
            repository.sendMessage(
                couple = couple,
                senderUid = currentUserId,
                senderName = myName,
                type = CoupleMessageType.LOCATION,
                content = note.trim().ifBlank { "I'm right here!" },
                latitude = latitude,
                longitude = longitude,
                locationLabel = label,
                replyTo = reply
            ).onSuccess {
                showMessage("Location pin shared with your partner.")
            }.onFailure {
                showMessage(it.localizedMessage ?: "Could not share location.")
            }
        }
    }

    fun shareEventToChat(event: CoupleEvent) {
        val couple = uiState.value.coupleSpace ?: return
        val myName = uiState.value.userProfile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
        viewModelScope.launch {
            repository.sendMessage(
                couple = couple,
                senderUid = currentUserId,
                senderName = myName,
                type = CoupleMessageType.EVENT,
                content = event.venueName.ifBlank { event.parsedCategory().label },
                eventId = event.id,
                eventTitle = event.title,
                eventTimeMillis = event.eventTimeMillis
            ).onSuccess {
                showMessage("Shared \"${event.title}\" to chat!")
            }.onFailure {
                showMessage(it.localizedMessage ?: "Could not share event.")
            }
        }
    }

    fun toggleReaction(message: CoupleMessage, emoji: String) {
        val couple = uiState.value.coupleSpace ?: return
        viewModelScope.launch {
            repository.toggleReaction(couple.id, message, emoji)
                .onFailure { showMessage(it.localizedMessage ?: "Could not update reaction.") }
        }
    }

    fun deleteMessage(messageId: String) {
        val couple = uiState.value.coupleSpace ?: return
        viewModelScope.launch {
            repository.deleteMessage(couple.id, messageId)
                .onFailure { showMessage(it.localizedMessage ?: "Could not delete message.") }
        }
    }

    // --- Event Planning Actions ---

    fun createEvent(
        title: String,
        category: EventCategory,
        eventTimeMillis: Long,
        venueName: String,
        latitude: Double?,
        longitude: Double?,
        notes: String,
        checklistItems: List<String>,
        alsoShareToChat: Boolean
    ) {
        val couple = uiState.value.coupleSpace ?: return
        val myName = uiState.value.userProfile?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName
        runAction {
            repository.createEvent(
                couple = couple,
                creatorUid = currentUserId,
                title = title,
                category = category,
                eventTimeMillis = eventTimeMillis,
                venueName = venueName,
                latitude = latitude,
                longitude = longitude,
                notes = notes,
                checklistItems = checklistItems
            ).onSuccess { newEventId ->
                if (alsoShareToChat) {
                    repository.sendMessage(
                        couple = couple,
                        senderUid = currentUserId,
                        senderName = myName,
                        type = CoupleMessageType.EVENT,
                        content = venueName.ifBlank { category.label },
                        eventId = newEventId,
                        eventTitle = title.trim(),
                        eventTimeMillis = eventTimeMillis
                    )
                }
                showMessage("Planned \"$title\"!")
            }.onFailure {
                showMessage(it.localizedMessage ?: "Could not create event.")
            }
        }
    }

    fun toggleEventChecklistItem(event: CoupleEvent, index: Int) {
        val couple = uiState.value.coupleSpace ?: return
        viewModelScope.launch {
            repository.toggleEventChecklistItem(couple.id, event, index)
                .onFailure { showMessage(it.localizedMessage ?: "Could not update checklist.") }
        }
    }

    fun toggleEventRsvp(event: CoupleEvent) {
        val couple = uiState.value.coupleSpace ?: return
        viewModelScope.launch {
            repository.toggleEventRsvp(couple.id, event, currentUserId)
                .onFailure { showMessage(it.localizedMessage ?: "Could not update RSVP.") }
        }
    }

    fun toggleEventCompleted(event: CoupleEvent) {
        val couple = uiState.value.coupleSpace ?: return
        viewModelScope.launch {
            repository.toggleEventCompleted(couple.id, event)
                .onFailure { showMessage(it.localizedMessage ?: "Could not update event status.") }
        }
    }

    fun deleteEvent(eventId: String) {
        val couple = uiState.value.coupleSpace ?: return
        viewModelScope.launch {
            repository.deleteEvent(couple.id, eventId)
                .onSuccess { showMessage("Event removed.") }
                .onFailure { showMessage(it.localizedMessage ?: "Could not remove event.") }
        }
    }

    // --- Profile & Couple Space Settings ---

    fun updateProfile(displayName: String, bio: String) {
        runAction {
            repository.updateUserProfile(currentUserId, displayName, bio, uiState.value.coupleSpace)
                .onSuccess { showMessage("Profile updated.") }
                .onFailure { showMessage(it.localizedMessage ?: "Could not update profile.") }
        }
    }

    fun updateWallpaperTheme(theme: String) {
        val couple = uiState.value.coupleSpace ?: return
        viewModelScope.launch {
            repository.updateCoupleSettings(coupleId = couple.id, wallpaperTheme = theme)
                .onFailure { showMessage(it.localizedMessage ?: "Could not update theme.") }
        }
    }

    fun updateAnniversaryDate(millis: Long) {
        val couple = uiState.value.coupleSpace ?: return
        viewModelScope.launch {
            repository.updateCoupleSettings(coupleId = couple.id, anniversaryDateMillis = millis)
                .onSuccess { showMessage("Anniversary date saved!") }
                .onFailure { showMessage(it.localizedMessage ?: "Could not save anniversary date.") }
        }
    }

    private fun runAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            localState.update { it.copy(isActionBusy = true) }
            try {
                block()
            } finally {
                localState.update { it.copy(isActionBusy = false) }
            }
        }
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private data class SyncedCoupleData(
        val profileState: StreamState<UserProfile?>,
        val coupleState: StreamState<CoupleSpace?>,
        val messages: List<CoupleMessage>,
        val events: List<CoupleEvent>,
        val calls: List<CoupleCall>
    )

    private companion object {
        const val TAG = "CoupleVM"
        const val STOP_TIMEOUT_MS = 5000L
        const val RING_TIMEOUT_MS = 45_000L
    }
}
