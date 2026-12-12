package com.example

import android.app.Application
import android.content.Intent
import android.os.Build
import androidx.room.Room
import com.example.call.CallController
import com.example.call.CallTonePlayer
import com.example.call.WebRtcCallEngine
import com.example.data.local.AloqaDatabase
import com.example.data.local.SessionPreferences
import com.example.data.remote.FirebaseRepository
import com.example.network.NetworkMonitor
import com.example.service.CallListenerService
import com.example.service.CallNotificationHelper
import com.google.firebase.database.FirebaseDatabase

class AloqaApplication : Application() {
    lateinit var database: AloqaDatabase
        private set
    lateinit var sessionPreferences: SessionPreferences
        private set
    lateinit var networkMonitor: NetworkMonitor
        private set
    lateinit var firebaseRepository: FirebaseRepository
        private set
    lateinit var webRtcEngine: WebRtcCallEngine
        private set
    lateinit var callTonePlayer: CallTonePlayer
        private set
    lateinit var callController: CallController
        private set

    override fun onCreate() {
        super.onCreate()

        try {
            FirebaseDatabase.getInstance(FirebaseRepository.RTDB_URL).setPersistenceEnabled(true)
        } catch (_: Exception) {
        }

        CallNotificationHelper.ensureChannels(this)

        database = Room.databaseBuilder(
            applicationContext,
            AloqaDatabase::class.java,
            "aloqa_local.db"
        ).build()

        sessionPreferences = SessionPreferences(applicationContext)
        networkMonitor = NetworkMonitor(applicationContext)
        firebaseRepository = FirebaseRepository(database.aloqaDao())
        webRtcEngine = WebRtcCallEngine(applicationContext)
        callTonePlayer = CallTonePlayer(applicationContext)
        callController = CallController(
            context = applicationContext,
            dao = database.aloqaDao(),
            sessionPreferences = sessionPreferences,
            firebaseRepository = firebaseRepository,
            networkMonitor = networkMonitor,
            webRtcEngine = webRtcEngine,
            tonePlayer = callTonePlayer
        )
    }

    fun startCallListenerService() {
        try {
            val intent = Intent(this, CallListenerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (_: Exception) {
        }
    }

    fun stopCallListenerService() {
        try {
            stopService(Intent(this, CallListenerService::class.java))
        } catch (_: Exception) {
        }
    }
}
