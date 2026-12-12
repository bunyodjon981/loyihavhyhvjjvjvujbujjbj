package com.example.call

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AloqaApplication
import com.example.model.CallPhase
import com.example.model.CallType
import com.example.ui.screens.ActiveCallOverlay
import com.example.ui.theme.AloqaTheme

class IncomingCallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenBehavior()
        enableEdgeToEdge()

        val app = application as AloqaApplication
        val callController = app.callController

        setContent {
            val callState by callController.callState.collectAsStateWithLifecycle()

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { grants ->
                val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
                    ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                if (micGranted) {
                    dismissKeyguardIfNeeded()
                    callController.answerIncomingCall()
                }
            }

            LaunchedEffect(callState.phase) {
                if (callState.phase == CallPhase.IDLE || callState.phase == CallPhase.ENDED) {
                    finish()
                }
            }

            AloqaTheme(darkTheme = true) {
                ActiveCallOverlay(
                    state = callState,
                    webRtcEngine = callController.webRtcEngine,
                    onAnswer = {
                        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
                        if (callState.callType == CallType.VIDEO) {
                            needed.add(Manifest.permission.CAMERA)
                        }
                        val missing = needed.filter {
                            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
                        }
                        if (missing.isEmpty()) {
                            dismissKeyguardIfNeeded()
                            callController.answerIncomingCall()
                        } else {
                            permissionLauncher.launch(missing.toTypedArray())
                        }
                    },
                    onDecline = {
                        callController.declineIncomingCall()
                        finish()
                    },
                    onEndCall = {
                        callController.endCurrentCall()
                        finish()
                    },
                    onToggleMute = { callController.toggleMute() },
                    onToggleSpeaker = { callController.toggleSpeakerphone() },
                    onToggleCamera = { callController.toggleCamera() },
                    onSwitchCamera = { callController.switchCamera() }
                )
            }
        }
    }

    private fun configureLockScreenBehavior() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun dismissKeyguardIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.requestDismissKeyguard(this, null)
        }
    }
}
