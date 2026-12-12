package com.example.service

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.AloqaApplication
import com.example.model.CallType

class ActiveCallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as AloqaApplication
        if (intent?.action == CallNotificationHelper.ACTION_END_ACTIVE_CALL) {
            app.callController.endCurrentCall("Qoʻngʻiroq tugatildi")
            stopSelf()
            return START_NOT_STICKY
        }

        val peerDisplay = intent?.getStringExtra("peer_display") ?: "Qoʻngʻiroq"
        val callType = CallType.fromWire(intent?.getStringExtra("call_type"))
        val notification = CallNotificationHelper.buildActiveCallNotification(
            context = this,
            peerDisplay = peerDisplay,
            callType = callType
        )

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val hasCam = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            var serviceType = 0
            if (hasMic) {
                serviceType = serviceType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            if (callType == CallType.VIDEO && hasCam) {
                serviceType = serviceType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
            if (serviceType == 0) {
                stopSelf()
                return START_NOT_STICKY
            }
            ServiceCompat.startForeground(
                this,
                CallNotificationHelper.NOTIF_ID_ACTIVE_CALL,
                notification,
                serviceType
            )
        } else {
            startForeground(CallNotificationHelper.NOTIF_ID_ACTIVE_CALL, notification)
        }

        return START_NOT_STICKY
    }
}
