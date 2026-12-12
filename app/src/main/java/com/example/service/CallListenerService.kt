package com.example.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.example.AloqaApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CallListenerService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var incomingJob: Job? = null
    private var currentIncomingCallId: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as AloqaApplication

        when (intent?.action) {
            CallNotificationHelper.ACTION_ANSWER_CALL -> {
                app.callController.answerIncomingCall()
                return START_STICKY
            }
            CallNotificationHelper.ACTION_DECLINE_CALL -> {
                app.callController.declineIncomingCall()
                return START_STICKY
            }
        }

        serviceScope.launch {
            val session = app.sessionPreferences.getSession()
            if (!session.isLoggedIn) {
                stopSelf()
                return@launch
            }

            val notification = CallNotificationHelper.buildListenerNotification(
                context = this@CallListenerService,
                myPhone = session.phoneNumber
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this@CallListenerService,
                    CallNotificationHelper.NOTIF_ID_LISTENER,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(CallNotificationHelper.NOTIF_ID_LISTENER, notification)
            }

            app.firebaseRepository.startSyncForUser(session.phoneNumber)

            incomingJob?.cancel()
            incomingJob = launch {
                app.firebaseRepository.observeIncomingCalls(session.phoneNumber).collectLatest { payload ->
                    if (payload == null) return@collectLatest
                    val ageMs = System.currentTimeMillis() - payload.timestamp
                    if (payload.status == "ringing" && ageMs in -30_000L..90_000L) {
                        currentIncomingCallId = payload.callId
                        app.callController.onIncomingCallReceived(payload)
                    } else if (
                        payload.callId == currentIncomingCallId &&
                        (payload.status == "ended" || payload.status == "missed" || payload.status == "declined")
                    ) {
                        app.callController.onIncomingCallCancelledRemotely(payload.callId)
                    }
                }
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        incomingJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}
