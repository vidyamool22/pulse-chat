package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/**
 * Lifecycle-safe Jetpack Compose renderer for a live WebRTC VideoTrack (local or remote).
 */
@Composable
fun WebRtcVideoSurface(
    videoTrack: VideoTrack?,
    eglBaseContext: EglBase.Context,
    mirror: Boolean,
    zOrderMediaOverlay: Boolean = false,
    modifier: Modifier = Modifier
) {
    var rendererRef by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    var attachedTrack by remember { mutableStateOf<VideoTrack?>(null) }

    DisposableEffect(rendererRef, videoTrack) {
        val renderer = rendererRef
        if (renderer != null && videoTrack != null) {
            try {
                attachedTrack?.removeSink(renderer)
            } catch (_: Exception) {
            }
            try {
                videoTrack.addSink(renderer)
                attachedTrack = videoTrack
            } catch (_: Exception) {
            }
        }
        onDispose {
            val currentRenderer = rendererRef
            val currentTrack = attachedTrack
            if (currentRenderer != null && currentTrack != null) {
                try {
                    currentTrack.removeSink(currentRenderer)
                } catch (_: Exception) {
                }
            }
            attachedTrack = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val renderer = rendererRef
            if (renderer != null) {
                try {
                    attachedTrack?.removeSink(renderer)
                } catch (_: Exception) {
                }
                try {
                    renderer.clearImage()
                    renderer.release()
                } catch (_: Exception) {
                }
                rendererRef = null
                attachedTrack = null
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                init(eglBaseContext, null)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setEnableHardwareScaler(true)
                setMirror(mirror)
                if (zOrderMediaOverlay) {
                    setZOrderMediaOverlay(true)
                }
                rendererRef = this
            }
        },
        update = { view ->
            view.setMirror(mirror)
        }
    )
}
