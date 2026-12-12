package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.call.IncomingCallActivity
import com.example.model.CallType
import com.example.model.PhoneNumberUtils

object CallNotificationHelper {
    const val CHANNEL_LISTENER = "aloqa_listener_channel"
    const val CHANNEL_INCOMING = "aloqa_incoming_calls_channel"
    const val CHANNEL_ACTIVE_CALL = "aloqa_active_call_channel"

    const val NOTIF_ID_LISTENER = 1001
    const val NOTIF_ID_INCOMING = 1002
    const val NOTIF_ID_ACTIVE_CALL = 1003

    const val ACTION_ANSWER_CALL = "com.example.action.ANSWER_CALL"
    const val ACTION_DECLINE_CALL = "com.example.action.DECLINE_CALL"
    const val ACTION_END_ACTIVE_CALL = "com.example.action.END_ACTIVE_CALL"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val listenerChannel = NotificationChannel(
            CHANNEL_LISTENER,
            "Aloqa fon xizmati",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Kiruvchi qoʻngʻiroq va xabarlarni qabul qilish uchun doimiy aloqa"
            setShowBadge(false)
        }

        val incomingChannel = NotificationChannel(
            CHANNEL_INCOMING,
            "Kiruvchi qoʻngʻiroqlar",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Qulflangan ekranda ham kiruvchi qoʻngʻiroqlarni koʻrsatish"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            enableVibration(false) // Handled explicitly by CallTonePlayer for clean stop control
            setSound(null, null)
        }

        val activeChannel = NotificationChannel(
            CHANNEL_ACTIVE_CALL,
            "Faol qoʻngʻiroq",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Davom etayotgan ovozli yoki video qoʻngʻiroq"
            setSound(null, null)
        }

        manager.createNotificationChannel(listenerChannel)
        manager.createNotificationChannel(incomingChannel)
        manager.createNotificationChannel(activeChannel)
    }

    fun buildListenerNotification(context: Context, myPhone: String): Notification {
        ensureChannels(context)
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_LISTENER)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Aloqa faol")
            .setContentText("${PhoneNumberUtils.formatForDisplay(myPhone)} • Qoʻngʻiroqlar kutilmoqda")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .build()
    }

    fun buildIncomingCallNotification(
        context: Context,
        callId: String,
        callerPhone: String,
        callerName: String,
        callType: CallType
    ): Notification {
        ensureChannels(context)
        val displayTitle = callerName.ifBlank { PhoneNumberUtils.formatForDisplay(callerPhone) }
        val subtitle = if (callType == CallType.VIDEO) {
            "Kiruvchi video qoʻngʻiroq • ${PhoneNumberUtils.formatForDisplay(callerPhone)}"
        } else {
            "Kiruvchi oddiy qoʻngʻiroq • ${PhoneNumberUtils.formatForDisplay(callerPhone)}"
        }

        val fullScreenIntent = Intent(context, IncomingCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("call_id", callId)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            10,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(context, CallListenerService::class.java).apply {
            action = ACTION_ANSWER_CALL
        }
        val answerPendingIntent = PendingIntent.getService(
            context,
            11,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, CallListenerService::class.java).apply {
            action = ACTION_DECLINE_CALL
        }
        val declinePendingIntent = PendingIntent.getService(
            context,
            12,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_INCOMING)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(displayTitle)
            .setContentText(subtitle)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .addAction(0, "Toʻxtatish", declinePendingIntent)
            .addAction(0, "Koʻtarish", answerPendingIntent)
            .build()
    }

    fun buildActiveCallNotification(
        context: Context,
        peerDisplay: String,
        callType: CallType
    ): Notification {
        ensureChannels(context)
        val openIntent = PendingIntent.getActivity(
            context,
            20,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hangupIntent = Intent(context, ActiveCallService::class.java).apply {
            action = ACTION_END_ACTIVE_CALL
        }
        val hangupPending = PendingIntent.getService(
            context,
            21,
            hangupIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val label = if (callType == CallType.VIDEO) "Video qoʻngʻiroq" else "Oddiy qoʻngʻiroq"
        return NotificationCompat.Builder(context, CHANNEL_ACTIVE_CALL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(peerDisplay)
            .setContentText("$label davom etmoqda")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "Tugatish", hangupPending)
            .build()
    }

    fun cancelIncomingNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(NOTIF_ID_INCOMING)
    }
}
