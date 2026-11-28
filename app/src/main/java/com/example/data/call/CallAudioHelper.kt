package com.example.data.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * Manages real device ringtone, vibration, voice-communication audio focus,
 * speakerphone routing, and microphone mute state during incoming and active couple calls.
 */
class CallAudioHelper(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var activeRingtone: Ringtone? = null
    private var isRingingNow = false
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false

    fun startIncomingRing() {
        if (isRingingNow) return
        isRingingNow = true

        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

        if (ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            try {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                if (uri != null) {
                    val ringtone = RingtoneManager.getRingtone(appContext, uri)
                    ringtone?.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        ringtone?.isLooping = true
                    }
                    ringtone?.play()
                    activeRingtone = ringtone
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start ringtone playback: ${e.message}")
            }
        }

        if (ringerMode != AudioManager.RINGER_MODE_SILENT) {
            startVibrationPattern()
        }
    }

    fun stopIncomingRing() {
        isRingingNow = false
        try {
            activeRingtone?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Failed stopping ringtone: ${e.message}")
        } finally {
            activeRingtone = null
        }
        stopVibration()
    }

    fun configureInCallAudio(speakerOn: Boolean, muted: Boolean) {
        val am = audioManager ?: return
        try {
            requestVoiceAudioFocus(am)
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            am.isMicrophoneMute = muted
            setSpeakerRouting(am, speakerOn)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to configure in-call audio: ${e.message}")
        }
    }

    fun restoreAudioDefaults() {
        stopIncomingRing()
        val am = audioManager ?: return
        try {
            am.isMicrophoneMute = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
            am.mode = AudioManager.MODE_NORMAL
            abandonVoiceAudioFocus(am)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to restore audio defaults: ${e.message}")
        }
    }

    private fun requestVoiceAudioFocus(am: AudioManager) {
        if (hasAudioFocus) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener { /* Keep voice call active */ }
                    .build()
                am.requestAudioFocus(req)
                audioFocusRequest = req
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
            hasAudioFocus = true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to request voice audio focus: ${e.message}")
        }
    }

    private fun abandonVoiceAudioFocus(am: AudioManager) {
        if (!hasAudioFocus) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to abandon voice audio focus: ${e.message}")
        } finally {
            hasAudioFocus = false
        }
    }

    private fun setSpeakerRouting(am: AudioManager, speakerOn: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val devices = am.availableCommunicationDevices
            val targetType = if (speakerOn) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            } else {
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            }
            val targetDevice = devices.firstOrNull { it.type == targetType }
            if (targetDevice != null) {
                am.setCommunicationDevice(targetDevice)
            } else if (!speakerOn) {
                am.clearCommunicationDevice()
            }
        } else {
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = speakerOn
        }
    }

    private fun getVibrator(): Vibrator? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun startVibrationPattern() {
        try {
            val vibrator = getVibrator() ?: return
            if (!vibrator.hasVibrator()) return
            val pattern = longArrayOf(0L, 550L, 850L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, 0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to start incoming call vibration: ${e.message}")
        }
    }

    private fun stopVibration() {
        try {
            getVibrator()?.cancel()
        } catch (_: Exception) {
            // Safe ignore
        }
    }

    private companion object {
        const val TAG = "CallAudioHelper"
    }
}
