package com.example.data.call

import android.content.Context
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraEnumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.atomic.AtomicBoolean

enum class WebRtcConnectionState(val label: String) {
    INITIALIZING("Setting up secure audio & video…"),
    WAITING_FOR_PARTNER("Waiting for partner…"),
    CONNECTING("Connecting live audio & video…"),
    CONNECTED("Live • Connected"),
    RECONNECTING("Reconnecting…"),
    FAILED("Connection issue — retrying…"),
    CLOSED("Call ended")
}

/**
 * Real peer-to-peer WebRTC audio and video engine for couple calls.
 * Manages EglBase, PeerConnectionFactory, JavaAudioDeviceModule (with AEC & NS),
 * CameraVideoCapturer, local/remote media tracks, SDP offer/answer negotiation,
 * and trickled ICE candidates.
 */
class WebRtcCallClient(
    context: Context,
    private val onLocalIceCandidate: (sdpMid: String, sdpMLineIndex: Int, candidate: String) -> Unit
) {
    private val appContext = context.applicationContext
    private val isReleased = AtomicBoolean(false)
    private val lock = Any()

    val eglBase: EglBase = EglBase.create()

    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null

    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null

    private var videoSource: VideoSource? = null
    private var localVideoTrackInstance: VideoTrack? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var isCapturingCamera = false

    private var remoteDescriptionApplied = false
    private var offerSent = false
    private var answerSent = false
    private val seenCandidateIds = mutableSetOf<String>()
    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()

    private val _localVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrack: StateFlow<VideoTrack?> = _localVideoTrack.asStateFlow()

    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

    private val _connectionState = MutableStateFlow(WebRtcConnectionState.INITIALIZING)
    val connectionState: StateFlow<WebRtcConnectionState> = _connectionState.asStateFlow()

    private val _isFrontCamera = MutableStateFlow(true)
    val isFrontCamera: StateFlow<Boolean> = _isFrontCamera.asStateFlow()

    private val _cameraError = MutableStateFlow<String?>(null)
    val cameraError: StateFlow<String?> = _cameraError.asStateFlow()

    fun initialize(
        enableAudio: Boolean,
        enableVideo: Boolean,
        hasCameraPermission: Boolean
    ) {
        synchronized(lock) {
            if (isReleased.get() || peerConnection != null) return

            ensureFactoryInitialized(appContext)

            val adm = JavaAudioDeviceModule.builder(appContext)
                .setUseHardwareAcousticEchoCanceler(AcousticEchoCanceler.isAvailable())
                .setUseHardwareNoiseSuppressor(NoiseSuppressor.isAvailable())
                .setAudioRecordErrorCallback(object : JavaAudioDeviceModule.AudioRecordErrorCallback {
                    override fun onWebRtcAudioRecordInitError(errorMessage: String?) {
                        Log.w(TAG, "AudioRecord init error: $errorMessage")
                    }

                    override fun onWebRtcAudioRecordStartError(
                        errorCode: JavaAudioDeviceModule.AudioRecordStartErrorCode?,
                        errorMessage: String?
                    ) {
                        Log.w(TAG, "AudioRecord start error ($errorCode): $errorMessage")
                    }

                    override fun onWebRtcAudioRecordError(errorMessage: String?) {
                        Log.w(TAG, "AudioRecord runtime error: $errorMessage")
                    }
                })
                .setAudioTrackErrorCallback(object : JavaAudioDeviceModule.AudioTrackErrorCallback {
                    override fun onWebRtcAudioTrackInitError(errorMessage: String?) {
                        Log.w(TAG, "AudioTrack init error: $errorMessage")
                    }

                    override fun onWebRtcAudioTrackStartError(
                        errorCode: JavaAudioDeviceModule.AudioTrackStartErrorCode?,
                        errorMessage: String?
                    ) {
                        Log.w(TAG, "AudioTrack start error ($errorCode): $errorMessage")
                    }

                    override fun onWebRtcAudioTrackError(errorMessage: String?) {
                        Log.w(TAG, "AudioTrack runtime error: $errorMessage")
                    }
                })
                .createAudioDeviceModule()
            audioDeviceModule = adm

            val encoderFactory = DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
            val decoderFactory = DefaultVideoDecoderFactory(eglBase.eglBaseContext)

            val pcf = PeerConnectionFactory.builder()
                .setAudioDeviceModule(adm)
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory()
            factory = pcf

            val iceServers = listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun3.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun4.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun.services.mozilla.com").createIceServer()
            )
            val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
                iceTransportsType = PeerConnection.IceTransportsType.ALL
                bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
                rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            }

            val pc = pcf.createPeerConnection(rtcConfig, peerObserver)
            if (pc == null) {
                Log.e(TAG, "Failed to create PeerConnection")
                _connectionState.value = WebRtcConnectionState.FAILED
                return
            }
            peerConnection = pc

            // Attach local audio track (always negotiated so voice works immediately)
            val audioConstraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            }
            val aSource = pcf.createAudioSource(audioConstraints)
            val aTrack = pcf.createAudioTrack("PULSE_AUDIO_0", aSource).apply {
                setEnabled(enableAudio)
            }
            audioSource = aSource
            localAudioTrack = aTrack
            adm.setMicrophoneMute(!enableAudio)
            pc.addTrack(aTrack, listOf(LOCAL_STREAM_ID))

            // Attach local video track (always negotiated so mid-call camera toggle needs no renegotiation)
            val vSource = pcf.createVideoSource(false)
            val vTrack = pcf.createVideoTrack("PULSE_VIDEO_0", vSource).apply {
                setEnabled(enableVideo && hasCameraPermission)
            }
            videoSource = vSource
            localVideoTrackInstance = vTrack
            _localVideoTrack.value = vTrack
            pc.addTrack(vTrack, listOf(LOCAL_STREAM_ID))

            if (enableVideo && hasCameraPermission) {
                startCameraCaptureLocked(frontPreferred = true)
            }

            _connectionState.value = WebRtcConnectionState.WAITING_FOR_PARTNER
        }
    }

    fun createAndSendOffer(onOfferCreated: (String) -> Unit) {
        synchronized(lock) {
            if (isReleased.get() || offerSent) return
            val pc = peerConnection ?: return
            offerSent = true
            _connectionState.value = WebRtcConnectionState.WAITING_FOR_PARTNER

            val constraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
            }
            pc.createOffer(object : SimpleSdpObserver("createOffer") {
                override fun onCreateSuccess(desc: SessionDescription?) {
                    if (desc == null || isReleased.get()) return
                    pc.setLocalDescription(object : SimpleSdpObserver("setLocalOffer") {
                        override fun onSetSuccess() {
                            if (!isReleased.get()) {
                                onOfferCreated(desc.description)
                            }
                        }

                        override fun onSetFailure(error: String?) {
                            Log.e(TAG, "setLocalDescription(offer) failed: $error")
                            synchronized(lock) { offerSent = false }
                        }
                    }, desc)
                }

                override fun onCreateFailure(error: String?) {
                    Log.e(TAG, "createOffer failed: $error")
                    synchronized(lock) { offerSent = false }
                }
            }, constraints)
        }
    }

    fun handleRemoteOfferAndCreateAnswer(
        offerSdp: String,
        onAnswerCreated: (String) -> Unit
    ) {
        synchronized(lock) {
            if (isReleased.get() || answerSent || offerSdp.isBlank()) return
            val pc = peerConnection ?: return
            answerSent = true
            _connectionState.value = WebRtcConnectionState.CONNECTING

            val remoteOffer = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
            pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteOffer") {
                override fun onSetSuccess() {
                    if (isReleased.get()) return
                    synchronized(lock) {
                        remoteDescriptionApplied = true
                        drainPendingCandidatesLocked()
                    }
                    val constraints = MediaConstraints().apply {
                        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
                    }
                    pc.createAnswer(object : SimpleSdpObserver("createAnswer") {
                        override fun onCreateSuccess(answerDesc: SessionDescription?) {
                            if (answerDesc == null || isReleased.get()) return
                            pc.setLocalDescription(object : SimpleSdpObserver("setLocalAnswer") {
                                override fun onSetSuccess() {
                                    if (!isReleased.get()) {
                                        onAnswerCreated(answerDesc.description)
                                    }
                                }

                                override fun onSetFailure(error: String?) {
                                    Log.e(TAG, "setLocalDescription(answer) failed: $error")
                                    synchronized(lock) { answerSent = false }
                                }
                            }, answerDesc)
                        }

                        override fun onCreateFailure(error: String?) {
                            Log.e(TAG, "createAnswer failed: $error")
                            synchronized(lock) { answerSent = false }
                        }
                    }, constraints)
                }

                override fun onSetFailure(error: String?) {
                    Log.e(TAG, "setRemoteDescription(offer) failed: $error")
                    synchronized(lock) { answerSent = false }
                }
            }, remoteOffer)
        }
    }

    fun handleRemoteAnswer(answerSdp: String) {
        synchronized(lock) {
            if (isReleased.get() || remoteDescriptionApplied || answerSdp.isBlank()) return
            val pc = peerConnection ?: return
            _connectionState.value = WebRtcConnectionState.CONNECTING

            val remoteAnswer = SessionDescription(SessionDescription.Type.ANSWER, answerSdp)
            pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteAnswer") {
                override fun onSetSuccess() {
                    if (isReleased.get()) return
                    synchronized(lock) {
                        remoteDescriptionApplied = true
                        drainPendingCandidatesLocked()
                    }
                }

                override fun onSetFailure(error: String?) {
                    Log.e(TAG, "setRemoteDescription(answer) failed: $error")
                }
            }, remoteAnswer)
        }
    }

    fun addRemoteIceCandidate(
        candidateId: String,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidateStr: String
    ) {
        synchronized(lock) {
            if (isReleased.get() || candidateStr.isBlank()) return
            if (!seenCandidateIds.add(candidateId)) return

            val iceCandidate = IceCandidate(sdpMid, sdpMLineIndex, candidateStr)
            if (remoteDescriptionApplied) {
                peerConnection?.addIceCandidate(iceCandidate)
            } else {
                pendingRemoteCandidates.add(iceCandidate)
            }
        }
    }

    fun setAudioEnabled(enabled: Boolean) {
        synchronized(lock) {
            if (isReleased.get()) return
            localAudioTrack?.setEnabled(enabled)
            audioDeviceModule?.setMicrophoneMute(!enabled)
        }
    }

    fun setVideoEnabled(enabled: Boolean, hasCameraPermission: Boolean) {
        synchronized(lock) {
            if (isReleased.get()) return
            val shouldRunCamera = enabled && hasCameraPermission
            localVideoTrackInstance?.setEnabled(shouldRunCamera)
            if (shouldRunCamera) {
                if (!isCapturingCamera) {
                    startCameraCaptureLocked(frontPreferred = _isFrontCamera.value)
                }
            } else {
                stopCameraCaptureLocked()
            }
        }
    }

    fun switchCamera() {
        synchronized(lock) {
            if (isReleased.get() || !isCapturingCamera) return
            val capturer = videoCapturer ?: return
            try {
                capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                    override fun onCameraSwitchDone(isFront: Boolean) {
                        _isFrontCamera.value = isFront
                    }

                    override fun onCameraSwitchError(errorDescription: String?) {
                        Log.w(TAG, "Camera switch error: $errorDescription")
                    }
                })
            } catch (e: Exception) {
                Log.w(TAG, "Unable to switch camera: ${e.message}")
            }
        }
    }

    fun release() {
        if (!isReleased.compareAndSet(false, true)) return
        synchronized(lock) {
            _connectionState.value = WebRtcConnectionState.CLOSED
            _remoteVideoTrack.value = null
            _localVideoTrack.value = null

            stopCameraCaptureLocked()

            try {
                localVideoTrackInstance?.setEnabled(false)
                localVideoTrackInstance?.dispose()
            } catch (_: Exception) {
            }
            localVideoTrackInstance = null

            try {
                videoSource?.dispose()
            } catch (_: Exception) {
            }
            videoSource = null

            try {
                localAudioTrack?.setEnabled(false)
                localAudioTrack?.dispose()
            } catch (_: Exception) {
            }
            localAudioTrack = null

            try {
                audioSource?.dispose()
            } catch (_: Exception) {
            }
            audioSource = null

            try {
                peerConnection?.close()
                peerConnection?.dispose()
            } catch (_: Exception) {
            }
            peerConnection = null

            try {
                factory?.dispose()
            } catch (_: Exception) {
            }
            factory = null

            try {
                audioDeviceModule?.release()
            } catch (_: Exception) {
            }
            audioDeviceModule = null

            try {
                eglBase.release()
            } catch (_: Exception) {
            }

            pendingRemoteCandidates.clear()
            seenCandidateIds.clear()
        }
    }

    private fun startCameraCaptureLocked(frontPreferred: Boolean) {
        if (isCapturingCamera || isReleased.get()) return
        val vSource = videoSource ?: return
        try {
            val enumerator: CameraEnumerator = if (Camera2Enumerator.isSupported(appContext)) {
                Camera2Enumerator(appContext)
            } else {
                Camera1Enumerator(false)
            }
            val deviceNames = enumerator.deviceNames
            if (deviceNames.isEmpty()) {
                _cameraError.value = "No camera found on this device"
                return
            }

            val selectedName = if (frontPreferred) {
                deviceNames.firstOrNull { enumerator.isFrontFacing(it) } ?: deviceNames.first()
            } else {
                deviceNames.firstOrNull { enumerator.isBackFacing(it) } ?: deviceNames.first()
            }
            val capturer = enumerator.createCapturer(selectedName, null)
            if (capturer == null) {
                _cameraError.value = "Unable to open camera"
                return
            }

            val textureHelper = SurfaceTextureHelper.create("PulseCaptureThread", eglBase.eglBaseContext)
            capturer.initialize(textureHelper, appContext, vSource.capturerObserver)
            capturer.startCapture(720, 1280, 30)

            surfaceTextureHelper = textureHelper
            videoCapturer = capturer
            isCapturingCamera = true
            _isFrontCamera.value = enumerator.isFrontFacing(selectedName)
            _cameraError.value = null
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start WebRTC camera capture: ${e.message}", e)
            _cameraError.value = "Camera preview unavailable"
            stopCameraCaptureLocked()
        }
    }

    private fun stopCameraCaptureLocked() {
        isCapturingCamera = false
        try {
            videoCapturer?.stopCapture()
        } catch (_: Exception) {
        }
        try {
            videoCapturer?.dispose()
        } catch (_: Exception) {
        }
        videoCapturer = null

        try {
            surfaceTextureHelper?.dispose()
        } catch (_: Exception) {
        }
        surfaceTextureHelper = null
    }

    private fun drainPendingCandidatesLocked() {
        val pc = peerConnection ?: return
        if (pendingRemoteCandidates.isNotEmpty()) {
            val toApply = pendingRemoteCandidates.toList()
            pendingRemoteCandidates.clear()
            toApply.forEach { candidate ->
                try {
                    pc.addIceCandidate(candidate)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed adding queued ICE candidate: ${e.message}")
                }
            }
        }
    }

    private val peerObserver = object : PeerConnection.Observer {
        override fun onSignalingChange(newState: PeerConnection.SignalingState?) {
            Log.d(TAG, "Signaling state: $newState")
        }

        override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
            Log.d(TAG, "ICE connection state: $newState")
            if (isReleased.get()) return
            when (newState) {
                PeerConnection.IceConnectionState.CHECKING -> {
                    _connectionState.value = WebRtcConnectionState.CONNECTING
                }
                PeerConnection.IceConnectionState.CONNECTED,
                PeerConnection.IceConnectionState.COMPLETED -> {
                    _connectionState.value = WebRtcConnectionState.CONNECTED
                }
                PeerConnection.IceConnectionState.DISCONNECTED -> {
                    _connectionState.value = WebRtcConnectionState.RECONNECTING
                }
                PeerConnection.IceConnectionState.FAILED -> {
                    _connectionState.value = WebRtcConnectionState.FAILED
                }
                PeerConnection.IceConnectionState.CLOSED -> {
                    _connectionState.value = WebRtcConnectionState.CLOSED
                }
                else -> Unit
            }
        }

        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
            Log.d(TAG, "PeerConnection state: $newState")
            if (isReleased.get()) return
            when (newState) {
                PeerConnection.PeerConnectionState.CONNECTING -> {
                    _connectionState.value = WebRtcConnectionState.CONNECTING
                }
                PeerConnection.PeerConnectionState.CONNECTED -> {
                    _connectionState.value = WebRtcConnectionState.CONNECTED
                }
                PeerConnection.PeerConnectionState.DISCONNECTED -> {
                    _connectionState.value = WebRtcConnectionState.RECONNECTING
                }
                PeerConnection.PeerConnectionState.FAILED -> {
                    _connectionState.value = WebRtcConnectionState.FAILED
                }
                PeerConnection.PeerConnectionState.CLOSED -> {
                    _connectionState.value = WebRtcConnectionState.CLOSED
                }
                else -> Unit
            }
        }

        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit

        override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {
            Log.d(TAG, "ICE gathering state: $newState")
        }

        override fun onIceCandidate(candidate: IceCandidate?) {
            if (candidate == null || isReleased.get()) return
            onLocalIceCandidate(candidate.sdpMid ?: "0", candidate.sdpMLineIndex, candidate.sdp)
        }

        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit

        override fun onAddStream(stream: MediaStream?) {
            if (stream == null || isReleased.get()) return
            stream.videoTracks?.firstOrNull()?.let { track ->
                track.setEnabled(true)
                _remoteVideoTrack.value = track
            }
            stream.audioTracks?.firstOrNull()?.let { track ->
                track.setEnabled(true)
                track.setVolume(1.0)
            }
        }

        override fun onRemoveStream(stream: MediaStream?) {
            if (!isReleased.get()) {
                _remoteVideoTrack.value = null
            }
        }

        override fun onDataChannel(dataChannel: DataChannel?) = Unit

        override fun onRenegotiationNeeded() = Unit

        override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {
            if (isReleased.get()) return
            val track = receiver?.track() ?: return
            when (track) {
                is VideoTrack -> {
                    track.setEnabled(true)
                    _remoteVideoTrack.value = track
                }
                is AudioTrack -> {
                    track.setEnabled(true)
                    track.setVolume(1.0)
                }
            }
        }

        override fun onTrack(transceiver: RtpTransceiver?) {
            if (isReleased.get()) return
            val track = transceiver?.receiver?.track() ?: return
            when (track) {
                is VideoTrack -> {
                    track.setEnabled(true)
                    _remoteVideoTrack.value = track
                }
                is AudioTrack -> {
                    track.setEnabled(true)
                    track.setVolume(1.0)
                }
            }
        }
    }

    private open class SimpleSdpObserver(private val label: String) : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String?) {
            Log.w(TAG, "$label create failure: $error")
        }

        override fun onSetFailure(error: String?) {
            Log.w(TAG, "$label set failure: $error")
        }
    }

    companion object {
        private const val TAG = "WebRtcCallClient"
        private const val LOCAL_STREAM_ID = "PULSE_COUPLE_STREAM"
        private val factoryInitialized = AtomicBoolean(false)

        private fun ensureFactoryInitialized(appContext: Context) {
            if (factoryInitialized.compareAndSet(false, true)) {
                val options = PeerConnectionFactory.InitializationOptions.builder(appContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(options)
            }
        }
    }
}
