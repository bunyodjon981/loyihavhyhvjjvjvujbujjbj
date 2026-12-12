package com.example.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.call.WebRtcCallEngine
import com.example.model.ActiveCallState
import com.example.model.CallPhase
import com.example.model.CallType
import com.example.model.PhoneNumberUtils
import com.example.ui.theme.CallAcceptGreen
import com.example.ui.theme.CallEndRed
import com.example.ui.theme.JetBrainsMonoFamily
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

@Composable
fun ActiveCallOverlay(
    state: ActiveCallState,
    webRtcEngine: WebRtcCallEngine,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onEndCall: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isVideoActive = state.callType == CallType.VIDEO && state.phase != CallPhase.INCOMING

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF062019),
                        Color(0xFF0A141A),
                        Color(0xFF05090C)
                    )
                )
            )
    ) {
        if (isVideoActive) {
            VideoRenderersLayer(
                state = state,
                webRtcEngine = webRtcEngine
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Header
            if (isVideoActive) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.Black.copy(alpha = 0.5f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.peerName.ifBlank {
                                    PhoneNumberUtils.formatForDisplay(state.peerPhone)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                            Text(
                                text = callStatusSubtitle(state),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = JetBrainsMonoFamily
                                ),
                                color = Color(0xFF6EE7B7)
                            )
                        }
                        IconButton(
                            onClick = onSwitchCamera,
                            modifier = Modifier.testTag("call_switch_camera_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cameraswitch,
                                contentDescription = "Kamerani aylantirish",
                                tint = Color.White
                            )
                        }
                    }
                }
            } else {
                // Audio or Incoming Call Center Header
                Spacer(modifier = Modifier.height(12.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF10B981).copy(alpha = 0.18f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (state.callType == CallType.VIDEO) {
                                    Icons.Rounded.Videocam
                                } else {
                                    Icons.Rounded.Call
                                },
                                contentDescription = null,
                                tint = Color(0xFF6EE7B7),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (state.callType == CallType.VIDEO) {
                                    "Video telefon"
                                } else {
                                    "Oddiy telefon"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(0xFF6EE7B7)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    PulsingCallAvatar(
                        label = state.peerName.firstOrNull()?.uppercaseChar()?.toString() ?: "+",
                        isPulsing = state.phase == CallPhase.INCOMING ||
                            state.phase == CallPhase.RINGING ||
                            state.phase == CallPhase.DIALING
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = state.peerName.ifBlank {
                            PhoneNumberUtils.formatForDisplay(state.peerPhone)
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = PhoneNumberUtils.formatForDisplay(state.peerPhone),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMonoFamily
                        ),
                        color = Color.White.copy(alpha = 0.72f)
                    )

                    Text(
                        text = callStatusSubtitle(state),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMonoFamily
                        ),
                        color = if (state.phase == CallPhase.CONNECTED) {
                            Color(0xFF34D399)
                        } else {
                            Color.White.copy(alpha = 0.85f)
                        }
                    )
                }
            }

            // Bottom Controls
            if (state.phase == CallPhase.INCOMING) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 28.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CallActionCircleButton(
                        icon = Icons.Rounded.CallEnd,
                        label = "Toʻxtatish",
                        containerColor = CallEndRed,
                        contentColor = Color.White,
                        sizeDp = 74,
                        onClick = onDecline,
                        modifier = Modifier.testTag("incoming_decline_button")
                    )

                    CallActionCircleButton(
                        icon = if (state.callType == CallType.VIDEO) {
                            Icons.Rounded.Videocam
                        } else {
                            Icons.Rounded.Call
                        },
                        label = "Koʻtarish",
                        containerColor = CallAcceptGreen,
                        contentColor = Color.White,
                        sizeDp = 74,
                        onClick = onAnswer,
                        modifier = Modifier.testTag("incoming_answer_button")
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(30.dp),
                    color = Color.Black.copy(alpha = if (isVideoActive) 0.55f else 0.35f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp, horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CallActionCircleButton(
                                icon = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                label = if (state.isMuted) "Oʻchiq" else "Mikrofon",
                                containerColor = if (state.isMuted) {
                                    Color.White
                                } else {
                                    Color.White.copy(alpha = 0.16f)
                                },
                                contentColor = if (state.isMuted) Color.Black else Color.White,
                                sizeDp = 58,
                                onClick = onToggleMute,
                                modifier = Modifier.testTag("call_mute_button")
                            )

                            if (state.callType == CallType.VIDEO) {
                                CallActionCircleButton(
                                    icon = if (state.isCameraEnabled) {
                                        Icons.Rounded.Videocam
                                    } else {
                                        Icons.Rounded.VideocamOff
                                    },
                                    label = "Kamera",
                                    containerColor = if (!state.isCameraEnabled) {
                                        Color.White
                                    } else {
                                        Color.White.copy(alpha = 0.16f)
                                    },
                                    contentColor = if (!state.isCameraEnabled) {
                                        Color.Black
                                    } else {
                                        Color.White
                                    },
                                    sizeDp = 58,
                                    onClick = onToggleCamera,
                                    modifier = Modifier.testTag("call_camera_button")
                                )
                            }

                            CallActionCircleButton(
                                icon = if (state.isSpeakerOn) {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                } else {
                                    Icons.Rounded.PhoneInTalk
                                },
                                label = if (state.isSpeakerOn) {
                                    "Diktafon (katta)"
                                } else {
                                    "Diktafon"
                                },
                                containerColor = if (state.isSpeakerOn) {
                                    Color(0xFF10B981)
                                } else {
                                    Color.White.copy(alpha = 0.16f)
                                },
                                contentColor = Color.White,
                                sizeDp = 58,
                                onClick = onToggleSpeaker,
                                modifier = Modifier.testTag("call_speaker_button")
                            )
                        }

                        CallActionCircleButton(
                            icon = Icons.Rounded.CallEnd,
                            label = "Tugatish",
                            containerColor = CallEndRed,
                            contentColor = Color.White,
                            sizeDp = 70,
                            onClick = onEndCall,
                            modifier = Modifier.testTag("call_end_button")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoRenderersLayer(
    state: ActiveCallState,
    webRtcEngine: WebRtcCallEngine
) {
    val context = LocalContext.current

    val remoteRenderer = remember {
        SurfaceViewRenderer(context).apply {
            init(webRtcEngine.eglBase.eglBaseContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setEnableHardwareScaler(true)
        }
    }

    val localRenderer = remember {
        SurfaceViewRenderer(context).apply {
            init(webRtcEngine.eglBase.eglBaseContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setZOrderMediaOverlay(true)
            setEnableHardwareScaler(true)
        }
    }

    localRenderer.setMirror(state.isFrontCamera)

    DisposableEffect(remoteRenderer, localRenderer) {
        webRtcEngine.bindRemoteRenderer(remoteRenderer)
        webRtcEngine.bindLocalRenderer(localRenderer)
        onDispose {
            webRtcEngine.bindRemoteRenderer(null)
            webRtcEngine.bindLocalRenderer(null)
            try {
                remoteRenderer.release()
            } catch (_: Exception) {
            }
            try {
                localRenderer.release()
            } catch (_: Exception) {
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { remoteRenderer },
            modifier = Modifier.fillMaxSize()
        )

        if (state.isCameraEnabled) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 86.dp, end = 16.dp)
                    .size(width = 112.dp, height = 160.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(2.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
            ) {
                AndroidView(
                    factory = { localRenderer },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun PulsingCallAvatar(label: String, isPulsing: Boolean) {
    val transition = rememberInfiniteTransition(label = "ring_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (isPulsing) 1.24f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    Box(contentAlignment = Alignment.Center) {
        if (isPulsing) {
            Box(
                modifier = Modifier
                    .size(126.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(Color(0xFF10B981).copy(alpha = 0.18f))
            )
        }
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF059669), Color(0xFF0D9488))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White
            )
        }
    }
}

@Composable
private fun CallActionCircleButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    sizeDp: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(containerColor)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size((sizeDp * 0.45f).dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.9f),
            textAlign = TextAlign.Center
        )
    }
}

private fun callStatusSubtitle(state: ActiveCallState): String {
    return when (state.phase) {
        CallPhase.DIALING -> state.statusMessage.ifBlank { "Raqam tekshirilmoqda…" }
        CallPhase.RINGING -> "Chaqirilmoqda… (dud-dud)"
        CallPhase.INCOMING -> if (state.callType == CallType.VIDEO) {
            "Video qoʻngʻiroq kelmoqda…"
        } else {
            "Qoʻngʻiroq kelmoqda…"
        }
        CallPhase.CONNECTING -> "Ulanmoqda…"
        CallPhase.CONNECTED -> {
            val modeLabel = if (state.isSpeakerOn) "Diktafon yoqilgan" else "Oddiy ovoz"
            "${formatDuration(state.elapsedSeconds)} • $modeLabel"
        }
        CallPhase.ENDED, CallPhase.IDLE -> ""
    }
}
