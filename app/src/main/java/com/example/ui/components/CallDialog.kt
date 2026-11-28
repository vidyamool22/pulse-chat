package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.call.CallAudioHelper
import com.example.data.call.WebRtcCallClient
import com.example.data.call.WebRtcConnectionState
import com.example.data.model.CallIceCandidate
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.CoupleCall
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseDark
import com.example.ui.theme.RosePrimary
import com.example.ui.theme.TerracottaSecondary
import com.example.ui.theme.VelvetPlumBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import org.webrtc.VideoTrack
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private data class FloatingCallParticle(
    val id: Long,
    val emoji: String,
    val startXFraction: Float
)

private val callReactionEmojis = listOf("❤️", "🥰", "😘", "✨", "🔥")

@Composable
fun CallDialog(
    call: CoupleCall,
    myUid: String,
    iceCandidates: List<CallIceCandidate>,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onEndOrCancel: (elapsedSeconds: Long) -> Unit,
    onToggleMute: () -> Unit,
    onToggleVideo: () -> Unit,
    onSendReaction: (String) -> Unit,
    onPublishOffer: (offerSdp: String) -> Unit,
    onPublishAnswer: (answerSdp: String) -> Unit,
    onSendIceCandidate: (sdpMid: String, sdpMLineIndex: Int, candidate: String) -> Unit
) {
    val context = LocalContext.current
    val audioHelper = remember(context) { CallAudioHelper(context) }

    val partnerName = call.partnerNameFor(myUid)
    val isCaller = call.isCaller(myUid)
    val isIncoming = call.isIncomingFor(myUid)
    val callStatus = call.parsedStatus()
    val callType = call.parsedType()
    val isMyMuted = call.isMyMuted(myUid)
    val isPartnerMuted = call.isPartnerMuted(myUid)
    val isMyVideoOn = call.isMyVideoEnabled(myUid)
    val isPartnerVideoOn = call.isPartnerVideoEnabled(myUid)

    var isSpeakerOn by remember(call.id) { mutableStateOf(callType == CallType.VIDEO) }
    var secondsElapsed by remember(call.id) { mutableLongStateOf(0L) }
    var lastSeenReactionNonce by remember(call.id) { mutableLongStateOf(call.lastReactionNonce) }
    var particleCounter by remember(call.id) { mutableIntStateOf(0) }
    val floatingParticles = remember(call.id) { mutableStateListOf<FloatingCallParticle>() }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    // Wait for initial permission check/prompt before initializing WebRTC audio capture
    var permissionsSettled by remember(call.id) {
        mutableStateOf(hasAudioPermission && (!isMyVideoOn || hasCameraPermission))
    }
    var permissionPromptLaunched by remember(call.id) { mutableStateOf(false) }
    var mediaSessionNonce by remember(call.id) { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val hadAudioBefore = hasAudioPermission
        grants[Manifest.permission.CAMERA]?.let { hasCameraPermission = it }
        grants[Manifest.permission.RECORD_AUDIO]?.let { hasAudioPermission = it }
        permissionsSettled = true
        // Only restart unnegotiated session if mic permission was just granted
        if (!hadAudioBefore && hasAudioPermission && call.offerSdp.isNullOrBlank() && call.answerSdp.isNullOrBlank()) {
            mediaSessionNonce++
        }
    }

    val hostView = LocalView.current
    DisposableEffect(hostView) {
        val previousKeepScreenOn = hostView.keepScreenOn
        hostView.keepScreenOn = true
        onDispose {
            hostView.keepScreenOn = previousKeepScreenOn
        }
    }

    // Request required permissions as soon as placing or joining an active call
    LaunchedEffect(call.id, isIncoming, callStatus, isMyVideoOn) {
        val readyForMedia = !isIncoming || callStatus == CallStatus.CONNECTED
        if (!readyForMedia) return@LaunchedEffect

        val needed = mutableListOf<String>()
        if (!hasAudioPermission) needed.add(Manifest.permission.RECORD_AUDIO)
        if (isMyVideoOn && !hasCameraPermission) needed.add(Manifest.permission.CAMERA)

        if (needed.isEmpty()) {
            permissionsSettled = true
        } else if (!permissionPromptLaunched) {
            permissionPromptLaunched = true
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    // Ringtone + vibration lifecycle for incoming calls
    LaunchedEffect(isIncoming, call.id) {
        if (isIncoming) {
            audioHelper.startIncomingRing()
        } else {
            audioHelper.stopIncomingRing()
        }
    }

    // Hardware AudioManager routing during connected/outgoing call
    LaunchedEffect(callStatus, isIncoming, isSpeakerOn, isMyMuted) {
        if (callStatus == CallStatus.CONNECTED || (!isIncoming && callStatus == CallStatus.RINGING)) {
            audioHelper.configureInCallAudio(speakerOn = isSpeakerOn, muted = isMyMuted)
        }
    }

    // Restore system audio defaults when call dialog exits
    DisposableEffect(call.id) {
        onDispose {
            audioHelper.restoreAudioDefaults()
        }
    }

    // Real peer-to-peer WebRTC client lifecycle
    val shouldRunWebRtc = (!isIncoming || callStatus == CallStatus.CONNECTED) && permissionsSettled
    var webRtcClient by remember(call.id, mediaSessionNonce) { mutableStateOf<WebRtcCallClient?>(null) }

    DisposableEffect(call.id, shouldRunWebRtc, mediaSessionNonce) {
        if (!shouldRunWebRtc) {
            onDispose { }
        } else {
            val client = WebRtcCallClient(
                context = context,
                onLocalIceCandidate = { sdpMid, sdpMLineIndex, candidate ->
                    onSendIceCandidate(sdpMid, sdpMLineIndex, candidate)
                }
            )
            client.initialize(
                enableAudio = !isMyMuted && hasAudioPermission,
                enableVideo = isMyVideoOn,
                hasCameraPermission = hasCameraPermission
            )
            webRtcClient = client

            if (isCaller && call.offerSdp.isNullOrBlank()) {
                client.createAndSendOffer { offerSdp ->
                    onPublishOffer(offerSdp)
                }
            }

            onDispose {
                webRtcClient = null
                client.release()
            }
        }
    }

    // Caller applies partner's SDP Answer once available
    LaunchedEffect(webRtcClient, call.answerSdp, isCaller) {
        val client = webRtcClient ?: return@LaunchedEffect
        val answer = call.answerSdp
        if (isCaller && !answer.isNullOrBlank()) {
            client.handleRemoteAnswer(answer)
        }
    }

    // Callee applies Caller's SDP Offer and sends back SDP Answer once connected
    LaunchedEffect(webRtcClient, call.offerSdp, call.answerSdp, isCaller, callStatus) {
        val client = webRtcClient ?: return@LaunchedEffect
        val offer = call.offerSdp
        if (!isCaller && callStatus == CallStatus.CONNECTED && !offer.isNullOrBlank() && call.answerSdp.isNullOrBlank()) {
            client.handleRemoteOfferAndCreateAnswer(offer) { answerSdp ->
                onPublishAnswer(answerSdp)
            }
        }
    }

    // Feed partner's trickled ICE candidates into PeerConnection
    LaunchedEffect(webRtcClient, iceCandidates) {
        val client = webRtcClient ?: return@LaunchedEffect
        iceCandidates.forEach { candidate ->
            if (candidate.senderUid != myUid && candidate.id.isNotBlank()) {
                client.addRemoteIceCandidate(
                    candidateId = candidate.id,
                    sdpMid = candidate.sdpMid,
                    sdpMLineIndex = candidate.sdpMLineIndex,
                    candidateStr = candidate.candidate
                )
            }
        }
    }

    // Sync local mic mute & camera state to WebRTC tracks
    LaunchedEffect(webRtcClient, isMyMuted, hasAudioPermission) {
        webRtcClient?.setAudioEnabled(!isMyMuted && hasAudioPermission)
    }

    LaunchedEffect(webRtcClient, isMyVideoOn, hasCameraPermission) {
        webRtcClient?.setVideoEnabled(isMyVideoOn, hasCameraPermission)
    }

    val emptyVideoTrackFlow = remember { MutableStateFlow<VideoTrack?>(null) }
    val defaultConnFlow = remember { MutableStateFlow(WebRtcConnectionState.INITIALIZING) }
    val defaultFrontCamFlow = remember { MutableStateFlow(true) }
    val defaultCamErrorFlow = remember { MutableStateFlow<String?>(null) }

    val localVideoTrack by (webRtcClient?.localVideoTrack ?: emptyVideoTrackFlow)
        .collectAsStateWithLifecycle()
    val remoteVideoTrack by (webRtcClient?.remoteVideoTrack ?: emptyVideoTrackFlow)
        .collectAsStateWithLifecycle()
    val rtcConnectionState by (webRtcClient?.connectionState ?: defaultConnFlow)
        .collectAsStateWithLifecycle()
    val isFrontCamera by (webRtcClient?.isFrontCamera ?: defaultFrontCamFlow)
        .collectAsStateWithLifecycle()
    val cameraError by (webRtcClient?.cameraError ?: defaultCamErrorFlow)
        .collectAsStateWithLifecycle()

    // Connected call live timer
    LaunchedEffect(callStatus, call.connectedAt) {
        if (callStatus == CallStatus.CONNECTED) {
            val baseMillis = call.connectedAt?.toDate()?.time ?: System.currentTimeMillis()
            while (true) {
                val diffSec = ((System.currentTimeMillis() - baseMillis) / 1000L).coerceAtLeast(0L)
                secondsElapsed = maxOf(secondsElapsed, diffSec)
                delay(1000L)
                secondsElapsed++
            }
        }
    }

    // Floating heart / love reactions
    LaunchedEffect(call.lastReactionNonce) {
        if (call.lastReactionNonce > lastSeenReactionNonce && call.lastReaction.isNotBlank()) {
            lastSeenReactionNonce = call.lastReactionNonce
            val emoji = call.lastReaction
            repeat(3) { idx ->
                particleCounter++
                val pid = particleCounter.toLong()
                floatingParticles.add(
                    FloatingCallParticle(
                        id = pid,
                        emoji = emoji,
                        startXFraction = 0.25f + Random.nextFloat() * 0.5f
                    )
                )
                if (idx < 2) delay(120L)
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "callPulse")
    val outerPulse by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "outerPulse"
    )
    val innerPulse by infiniteTransition.animateFloat(
        initialValue = 0.98f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "innerPulse"
    )

    val eglContext = webRtcClient?.eglBase?.eglBaseContext
    val showRemoteVideo = callStatus == CallStatus.CONNECTED &&
        eglContext != null &&
        remoteVideoTrack != null &&
        isPartnerVideoOn
    val showLocalVideo = eglContext != null &&
        localVideoTrack != null &&
        isMyVideoOn &&
        hasCameraPermission &&
        cameraError == null &&
        !isIncoming

    Dialog(
        onDismissRequest = { /* Call must be declined, cancelled, or ended via button */ },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF28121B),
                            VelvetPlumBackground,
                            Color(0xFF120A0D)
                        )
                    )
                )
                .testTag("couple_call_overlay")
        ) {
            // Layer 1: Full-Screen Live Video (Partner's face when connected, or your preview while ringing/partner cam off)
            if (showRemoteVideo && eglContext != null) {
                key("remote_video_${call.id}") {
                    WebRtcVideoSurface(
                        videoTrack = remoteVideoTrack,
                        eglBaseContext = eglContext,
                        mirror = false,
                        zOrderMediaOverlay = false,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("remote_video_surface")
                    )
                }
                VideoEdgeScrim()
            } else if (showLocalVideo && eglContext != null) {
                key("local_full_video_${call.id}") {
                    WebRtcVideoSurface(
                        videoTrack = localVideoTrack,
                        eglBaseContext = eglContext,
                        mirror = isFrontCamera,
                        zOrderMediaOverlay = false,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("local_full_video_surface")
                    )
                }
                VideoEdgeScrim()
            }

            // Layer 2: Foreground Call Interface
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Header: Call Mode, Partner Name, Duration & Live WebRTC Connection Pill
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.36f),
                        modifier = Modifier.border(
                            1.dp,
                            Color.White.copy(alpha = 0.16f),
                            RoundedCornerShape(50)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (callType == CallType.VIDEO) Icons.Default.Videocam else Icons.Default.Call,
                                contentDescription = null,
                                tint = Color(0xFFFFB5C2),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = when {
                                    isIncoming && callType == CallType.VIDEO -> stringResource(R.string.incoming_video_call)
                                    isIncoming -> stringResource(R.string.incoming_voice_call)
                                    callType == CallType.VIDEO -> "Private Video Call"
                                    else -> "Private Voice Call"
                                },
                                color = Color.White.copy(alpha = 0.94f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Text(
                        text = partnerName,
                        style = MaterialTheme.typography.displayLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    val statusLabel = when {
                        callStatus == CallStatus.CONNECTED -> {
                            val timer = formatCallDuration(secondsElapsed)
                            when (rtcConnectionState) {
                                WebRtcConnectionState.CONNECTED -> "$timer • Live"
                                WebRtcConnectionState.RECONNECTING -> "$timer • Reconnecting…"
                                WebRtcConnectionState.FAILED -> "$timer • Weak network"
                                else -> "$timer • Connecting media…"
                            }
                        }
                        isIncoming -> "Ringing your private space…"
                        else -> "Calling $partnerName…"
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (callStatus == CallStatus.CONNECTED) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (rtcConnectionState) {
                                            WebRtcConnectionState.CONNECTED -> Color(0xFF34D399)
                                            WebRtcConnectionState.FAILED -> Color(0xFFF87171)
                                            else -> Color(0xFFFBBF24)
                                        }
                                    )
                            )
                        }
                        Text(
                            text = statusLabel,
                            color = if (callStatus == CallStatus.CONNECTED) Color(0xFF6EE7B7) else Color(0xFFFFD1DA),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("call_status_label")
                        )
                    }

                    // Synced Partner & Device Status Chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (callStatus == CallStatus.CONNECTED && isPartnerMuted) {
                            CallStatusChip(text = "$partnerName muted")
                        }
                        if (callStatus == CallStatus.CONNECTED && callType == CallType.VIDEO && !isPartnerVideoOn) {
                            CallStatusChip(text = "$partnerName camera off")
                        }
                        if (!hasAudioPermission && (!isIncoming || callStatus == CallStatus.CONNECTED)) {
                            CallStatusChip(
                                text = "Tap to allow mic",
                                onClick = {
                                    permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                }
                            )
                        }
                    }
                }

                // Center Area: Partner Avatar (Voice / Ringing) OR Floating Picture-in-Picture Self-Preview (Connected Video)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (showRemoteVideo && showLocalVideo && eglContext != null) {
                        // Crisp floating Picture-in-Picture of YOUR live camera over Partner's full-screen video
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 12.dp)
                                .width(114.dp)
                                .height(162.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .border(2.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                                .background(Color(0xFF1A1114))
                                .clickable { webRtcClient?.switchCamera() }
                                .testTag("local_pip_video_card")
                        ) {
                            key("local_pip_video_${call.id}") {
                                WebRtcVideoSurface(
                                    videoTrack = localVideoTrack,
                                    eglBaseContext = eglContext,
                                    mirror = isFrontCamera,
                                    zOrderMediaOverlay = true,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.Black.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 6.dp)
                            ) {
                                Text(
                                    text = "You • Tap to flip",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    } else if (!showRemoteVideo && !showLocalVideo) {
                        // Pulsing Partner Avatar for Voice calls / Incoming Ringing / Cameras Off
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(210.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(196.dp)
                                        .scale(if (callStatus == CallStatus.RINGING || rtcConnectionState != WebRtcConnectionState.CONNECTED) outerPulse else 1.04f)
                                        .clip(CircleShape)
                                        .background(RosePrimary.copy(alpha = 0.16f))
                                )
                                Box(
                                    modifier = Modifier
                                        .size(154.dp)
                                        .scale(if (callStatus == CallStatus.RINGING || rtcConnectionState != WebRtcConnectionState.CONNECTED) innerPulse else 1.0f)
                                        .clip(CircleShape)
                                        .background(TerracottaSecondary.copy(alpha = 0.22f))
                                )
                                AvatarBadge(
                                    title = partnerName,
                                    avatarColorHex = 0xFFC84B66L,
                                    isOnline = callStatus == CallStatus.CONNECTED,
                                    size = 116.dp,
                                    modifier = Modifier.border(3.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                )
                            }

                            if (isMyVideoOn && (!hasCameraPermission || cameraError != null) && !isIncoming) {
                                CallStatusChip(
                                    text = cameraError ?: "Tap to enable camera",
                                    onClick = {
                                        permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                                    }
                                )
                            }
                        }
                    } else if (!showRemoteVideo && showLocalVideo) {
                        // Local video is full-screen (ringing or waiting for partner video) — show sleek partner pill
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xBB1A1114),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp)
                                .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(18.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AvatarBadge(
                                    title = partnerName,
                                    avatarColorHex = 0xFFE07A5FL,
                                    isOnline = callStatus == CallStatus.CONNECTED,
                                    size = 34.dp
                                )
                                Column {
                                    Text(
                                        text = partnerName,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = when {
                                            callStatus == CallStatus.RINGING -> "Waiting to answer…"
                                            !isPartnerVideoOn -> "Camera off"
                                            else -> "Connecting video…"
                                        },
                                        color = Color.White.copy(alpha = 0.78f),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Controls Area
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Floating Love Reaction Bar (visible during connected calls)
                    AnimatedVisibility(
                        visible = callStatus == CallStatus.CONNECTED,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.Black.copy(alpha = 0.38f),
                            modifier = Modifier.border(
                                1.dp,
                                Color.White.copy(alpha = 0.16f),
                                RoundedCornerShape(50)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                callReactionEmojis.forEach { emoji ->
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.1f))
                                            .clickable { onSendReaction(emoji) }
                                            .testTag("call_reaction_$emoji"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(text = emoji, fontSize = 22.sp)
                                    }
                                }
                            }
                        }
                    }

                    if (isIncoming) {
                        // Incoming Call Accept & Decline Actions
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFE53935))
                                        .clickable {
                                            audioHelper.stopIncomingRing()
                                            onDecline()
                                        }
                                        .testTag("incoming_call_decline_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CallEnd,
                                        contentDescription = stringResource(R.string.decline_call),
                                        tint = Color.White,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.decline_call),
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(EmeraldSuccess)
                                        .clickable {
                                            audioHelper.stopIncomingRing()
                                            val needed = mutableListOf<String>()
                                            if (!hasAudioPermission) needed.add(Manifest.permission.RECORD_AUDIO)
                                            if (callType == CallType.VIDEO && !hasCameraPermission) {
                                                needed.add(Manifest.permission.CAMERA)
                                            }
                                            if (needed.isNotEmpty()) {
                                                permissionPromptLaunched = true
                                                permissionsSettled = false
                                                permissionLauncher.launch(needed.toTypedArray())
                                            } else {
                                                permissionsSettled = true
                                            }
                                            onAccept()
                                        }
                                        .testTag("incoming_call_accept_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (callType == CallType.VIDEO) Icons.Default.Videocam else Icons.Default.Call,
                                        contentDescription = stringResource(R.string.accept_call),
                                        tint = Color.White,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.accept_call),
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    } else {
                        // Frosted Active/Outgoing Control Dock
                        Surface(
                            shape = RoundedCornerShape(30.dp),
                            color = Color.Black.copy(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(30.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CallControlButton(
                                        icon = if (isMyMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                        label = if (isMyMuted) "Unmute" else "Mute",
                                        active = isMyMuted,
                                        testTag = "call_mute_button",
                                        onClick = {
                                            if (!hasAudioPermission) {
                                                permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                            }
                                            onToggleMute()
                                        }
                                    )
                                    CallControlButton(
                                        icon = Icons.Default.VolumeUp,
                                        label = if (isSpeakerOn) "Speaker" else "Earpiece",
                                        active = isSpeakerOn,
                                        testTag = "call_speaker_button",
                                        onClick = { isSpeakerOn = !isSpeakerOn }
                                    )
                                    CallControlButton(
                                        icon = if (isMyVideoOn) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                        label = if (isMyVideoOn) "Cam On" else "Cam Off",
                                        active = isMyVideoOn,
                                        testTag = "call_video_toggle_button",
                                        onClick = {
                                            if (!isMyVideoOn && !hasCameraPermission) {
                                                permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                                            }
                                            onToggleVideo()
                                        }
                                    )
                                    if (isMyVideoOn) {
                                        CallControlButton(
                                            icon = Icons.Default.Cameraswitch,
                                            label = "Flip",
                                            active = !isFrontCamera,
                                            testTag = "call_flip_camera_button",
                                            onClick = { webRtcClient?.switchCamera() }
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(66.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFE53935))
                                        .clickable {
                                            webRtcClient?.release()
                                            audioHelper.restoreAudioDefaults()
                                            onEndOrCancel(secondsElapsed)
                                        }
                                        .testTag("call_end_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CallEnd,
                                        contentDescription = stringResource(R.string.end_call),
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Layer 3: Floating Heart / Emoji Reactions Overlay
            floatingParticles.forEach { particle ->
                FloatingReactionBubble(
                    particle = particle,
                    onFinished = { floatingParticles.remove(particle) }
                )
            }
        }
    }
}

@Composable
private fun VideoEdgeScrim() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0x991A1114),
                        Color(0x121A1114),
                        Color(0x181A1114),
                        Color(0xBB1A1114)
                    )
                )
            )
    )
}

@Composable
private fun FloatingReactionBubble(
    particle: FloatingCallParticle,
    onFinished: () -> Unit
) {
    val progress = remember(particle.id) { Animatable(0f) }

    LaunchedEffect(particle.id) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1900, easing = FastOutSlowInEasing)
        )
        onFinished()
    }

    val p = progress.value
    val yOffsetPx = (-p * 520f).roundToInt()
    val swayPx = (sin(p * Math.PI * 3.0) * 34.0).roundToInt()
    val alphaVal = when {
        p < 0.15f -> p / 0.15f
        p > 0.7f -> ((1f - p) / 0.3f).coerceIn(0f, 1f)
        else -> 1f
    }
    val scaleVal = 0.85f + (1f - abs(p - 0.35f)) * 0.45f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 175.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        val horizontalShift = ((particle.startXFraction - 0.5f) * 260f).roundToInt()
        Text(
            text = particle.emoji,
            fontSize = 34.sp,
            modifier = Modifier
                .offset { IntOffset(horizontalShift + swayPx, yOffsetPx) }
                .scale(scaleVal)
                .alpha(alphaVal)
        )
    }
}

@Composable
private fun CallStatusChip(
    text: String,
    onClick: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.Black.copy(alpha = 0.42f),
        modifier = Modifier
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Text(
            text = text,
            color = Color.White.copy(alpha = 0.94f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun CallControlButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(if (active) Color.White else Color.White.copy(alpha = 0.18f))
                .clickable(onClick = onClick)
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) RoseDark else Color.White,
                modifier = Modifier.size(25.dp)
            )
        }
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

fun formatCallDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hrs = safe / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    return if (hrs > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
