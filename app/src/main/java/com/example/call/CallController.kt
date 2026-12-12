package com.example.call

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.local.AloqaDao
import com.example.data.local.CallHistoryEntity
import com.example.data.local.SessionPreferences
import com.example.data.remote.FirebaseRepository
import com.example.data.remote.IncomingCallPayload
import com.example.model.ActiveCallState
import com.example.model.CallDirection
import com.example.model.CallPhase
import com.example.model.CallType
import com.example.model.PhoneNumberUtils
import com.example.network.NetworkMonitor
import com.example.service.ActiveCallService
import com.example.service.CallNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.IceCandidate
import org.webrtc.SessionDescription

class CallController(
    private val context: Context,
    private val dao: AloqaDao,
    private val sessionPreferences: SessionPreferences,
    private val firebaseRepository: FirebaseRepository,
    private val networkMonitor: NetworkMonitor,
    val webRtcEngine: WebRtcCallEngine,
    private val tonePlayer: CallTonePlayer
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _callState = MutableStateFlow(ActiveCallState())
    val callState: StateFlow<ActiveCallState> = _callState.asStateFlow()

    private val _uiMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val uiMessage: SharedFlow<String> = _uiMessage.asSharedFlow()

    private var callObserverJob: Job? = null
    private var iceObserverJob: Job? = null
    private var timerJob: Job? = null
    private var ringTimeoutJob: Job? = null

    private var handledOffer = false
    private var handledAnswer = false
    private var lastEndedCallId: String = ""
    private var callStartedAtMs: Long = 0L

    fun startOutgoingCall(rawTargetPhone: String, callType: CallType) {
        if (_callState.value.phase != CallPhase.IDLE) {
            _uiMessage.tryEmit("Hozir boshqa qoʻngʻiroq faol")
            return
        }
        val targetPhone = PhoneNumberUtils.normalize(rawTargetPhone)
        if (!PhoneNumberUtils.isValidNumber(targetPhone)) {
            _uiMessage.tryEmit("Toʻgʻri telefon raqamini kiriting")
            return
        }
        if (!networkMonitor.checkCurrentConnectivity()) {
            _uiMessage.tryEmit("Internet aloqasi yoʻq. Qoʻngʻiroq qilish uchun internetni yoqing.")
            return
        }

        scope.launch {
            val session = sessionPreferences.getSession()
            if (!session.isLoggedIn) {
                _uiMessage.tryEmit("Avval raqam bilan tizimga kiring")
                return@launch
            }
            if (targetPhone == session.phoneNumber) {
                _uiMessage.tryEmit("Oʻzingizning raqamingizga qoʻngʻiroq qila olmaysiz")
                return@launch
            }

            val savedContact = dao.getSavedContact(targetPhone)
            _callState.value = ActiveCallState(
                peerPhone = targetPhone,
                peerName = savedContact?.displayName ?: PhoneNumberUtils.formatForDisplay(targetPhone),
                callType = callType,
                isOutgoing = true,
                phase = CallPhase.DIALING,
                isSpeakerOn = callType == CallType.VIDEO,
                isCameraEnabled = callType == CallType.VIDEO,
                statusMessage = "Raqam tekshirilmoqda…"
            )

            val peerProfile = firebaseRepository.getUserProfile(targetPhone)
            if (peerProfile == null) {
                _callState.value = ActiveCallState()
                _uiMessage.tryEmit("Bu raqam hali Aloqa tizimida ochilmagan")
                return@launch
            }

            val peerDisplay = savedContact?.displayName ?: peerProfile.displayName
            val myName = session.displayName.ifBlank { session.phoneNumber }
            val callId = firebaseRepository.createOutgoingCall(
                callerPhone = session.phoneNumber,
                callerName = myName,
                calleePhone = targetPhone,
                callType = callType
            )

            handledOffer = false
            handledAnswer = false
            callStartedAtMs = System.currentTimeMillis()

            _callState.value = ActiveCallState(
                callId = callId,
                peerPhone = targetPhone,
                peerName = peerDisplay,
                callType = callType,
                isOutgoing = true,
                phase = CallPhase.RINGING,
                isSpeakerOn = callType == CallType.VIDEO,
                isCameraEnabled = callType == CallType.VIDEO,
                statusMessage = "Chaqirilmoqda…"
            )

            tonePlayer.startRingback()
            startActiveCallForegroundService(peerDisplay, callType)

            webRtcEngine.startSession(
                callType = callType,
                speakerInitiallyOn = callType == CallType.VIDEO,
                onIceCandidate = { candidate ->
                    firebaseRepository.addIceCandidate(
                        callId = callId,
                        isCaller = true,
                        sdpMid = candidate.sdpMid ?: "",
                        sdpMLineIndex = candidate.sdpMLineIndex,
                        candidate = candidate.sdp
                    )
                },
                onConnected = { onWebRtcConnected() },
                onDisconnected = { endCurrentCall("Aloqa uzildi") }
            )

            webRtcEngine.createOffer { offer ->
                firebaseRepository.writeOffer(callId, offer.description, offer.type.canonicalForm())
            }

            observeRemoteSignaling(callId = callId, isCaller = true)
            startRingTimeout(callId = callId, calleePhone = targetPhone)
        }
    }

    fun onIncomingCallReceived(payload: IncomingCallPayload) {
        if (payload.callId.isBlank() || payload.callId == lastEndedCallId) return
        val current = _callState.value
        if (current.callId == payload.callId && current.phase != CallPhase.IDLE) return

        // Ignore busy if already in another active call
        if (current.phase != CallPhase.IDLE) {
            firebaseRepository.updateCallStatus(payload.callId, payload.callerPhone, "busy")
            return
        }

        scope.launch {
            val savedContact = dao.getSavedContact(payload.callerPhone)
            val peerDisplay = savedContact?.displayName
                ?: payload.callerName.ifBlank { PhoneNumberUtils.formatForDisplay(payload.callerPhone) }

            handledOffer = false
            handledAnswer = false
            callStartedAtMs = System.currentTimeMillis()

            _callState.value = ActiveCallState(
                callId = payload.callId,
                peerPhone = payload.callerPhone,
                peerName = peerDisplay,
                callType = payload.callType,
                isOutgoing = false,
                phase = CallPhase.INCOMING,
                isSpeakerOn = payload.callType == CallType.VIDEO,
                isCameraEnabled = payload.callType == CallType.VIDEO,
                statusMessage = if (payload.callType == CallType.VIDEO) {
                    "Kiruvchi video qoʻngʻiroq"
                } else {
                    "Kiruvchi oddiy qoʻngʻiroq"
                }
            )

            tonePlayer.startIncomingRingtone()
            showIncomingCallNotificationAndUi(
                callId = payload.callId,
                callerPhone = payload.callerPhone,
                callerName = peerDisplay,
                callType = payload.callType
            )
            observeRemoteSignaling(callId = payload.callId, isCaller = false)
        }
    }

    fun onIncomingCallCancelledRemotely(callId: String) {
        val current = _callState.value
        if (current.callId == callId && current.phase == CallPhase.INCOMING) {
            lastEndedCallId = callId
            tonePlayer.stopAll()
            CallNotificationHelper.cancelIncomingNotification(context)
            saveHistoryRecord(current, CallDirection.MISSED, 0L)
            resetCallState()
        }
    }

    fun answerIncomingCall() {
        val current = _callState.value
        if (current.phase != CallPhase.INCOMING || current.callId.isBlank()) return

        scope.launch {
            val session = sessionPreferences.getSession()
            val myPhone = session.phoneNumber
            tonePlayer.stopAll()
            CallNotificationHelper.cancelIncomingNotification(context)

            _callState.value = current.copy(
                phase = CallPhase.CONNECTING,
                statusMessage = "Ulanmoqda…"
            )

            startActiveCallForegroundService(current.peerName, current.callType)

            webRtcEngine.startSession(
                callType = current.callType,
                speakerInitiallyOn = current.callType == CallType.VIDEO,
                onIceCandidate = { candidate ->
                    firebaseRepository.addIceCandidate(
                        callId = current.callId,
                        isCaller = false,
                        sdpMid = candidate.sdpMid ?: "",
                        sdpMLineIndex = candidate.sdpMLineIndex,
                        candidate = candidate.sdp
                    )
                },
                onConnected = { onWebRtcConnected() },
                onDisconnected = { endCurrentCall("Aloqa uzildi") }
            )

            firebaseRepository.updateCallStatus(current.callId, myPhone, "accepted")
            observeRemoteSignaling(callId = current.callId, isCaller = false)
        }
    }

    fun declineIncomingCall() {
        val current = _callState.value
        if (current.callId.isBlank()) return
        scope.launch {
            val session = sessionPreferences.getSession()
            lastEndedCallId = current.callId
            tonePlayer.stopAll()
            CallNotificationHelper.cancelIncomingNotification(context)
            firebaseRepository.updateCallStatus(current.callId, session.phoneNumber, "declined")
            saveHistoryRecord(current, CallDirection.MISSED, 0L)
            resetCallState()
        }
    }

    fun endCurrentCall(reason: String = "Qoʻngʻiroq tugatildi") {
        val current = _callState.value
        if (current.phase == CallPhase.IDLE) return

        scope.launch {
            val session = sessionPreferences.getSession()
            val calleePhone = if (current.isOutgoing) current.peerPhone else session.phoneNumber
            val statusToWrite = if (current.phase == CallPhase.RINGING || current.phase == CallPhase.DIALING) {
                "missed"
            } else {
                "ended"
            }
            if (current.callId.isNotBlank()) {
                lastEndedCallId = current.callId
                firebaseRepository.updateCallStatus(current.callId, calleePhone, statusToWrite)
            }
            val direction = if (current.isOutgoing) CallDirection.OUTGOING else CallDirection.INCOMING
            saveHistoryRecord(current, direction, current.elapsedSeconds)
            if (reason.isNotBlank()) {
                _uiMessage.tryEmit(reason)
            }
            resetCallState()
        }
    }

    fun toggleMute() {
        val current = _callState.value
        val nextMuted = !current.isMuted
        webRtcEngine.setMuted(nextMuted)
        _callState.value = current.copy(isMuted = nextMuted)
    }

    fun toggleSpeakerphone() {
        val current = _callState.value
        val nextSpeaker = !current.isSpeakerOn
        webRtcEngine.setSpeakerphoneEnabled(nextSpeaker)
        _callState.value = current.copy(isSpeakerOn = nextSpeaker)
    }

    fun toggleCamera() {
        val current = _callState.value
        if (current.callType != CallType.VIDEO) return
        val nextEnabled = !current.isCameraEnabled
        webRtcEngine.setCameraEnabled(nextEnabled)
        _callState.value = current.copy(isCameraEnabled = nextEnabled)
    }

    fun switchCamera() {
        val current = _callState.value
        if (current.callType != CallType.VIDEO) return
        webRtcEngine.switchCamera()
        _callState.value = current.copy(isFrontCamera = !current.isFrontCamera)
    }

    private fun observeRemoteSignaling(callId: String, isCaller: Boolean) {
        callObserverJob?.cancel()
        iceObserverJob?.cancel()

        callObserverJob = scope.launch {
            firebaseRepository.observeCall(callId).collect { snapshot ->
                if (snapshot == null) return@collect
                val current = _callState.value

                when (snapshot.status) {
                    "accepted" -> {
                        tonePlayer.stopAll()
                        if (isCaller && current.phase == CallPhase.RINGING) {
                            _callState.value = current.copy(
                                phase = CallPhase.CONNECTING,
                                statusMessage = "Ulanmoqda…"
                            )
                        }
                        if (isCaller && !handledAnswer && snapshot.answer != null && snapshot.answer.sdp.isNotBlank()) {
                            handledAnswer = true
                            val answerSdp = SessionDescription(
                                SessionDescription.Type.fromCanonicalForm(snapshot.answer.type),
                                snapshot.answer.sdp
                            )
                            webRtcEngine.setRemoteAnswer(answerSdp)
                        }
                    }
                    "declined", "busy" -> {
                        lastEndedCallId = callId
                        val msg = if (snapshot.status == "busy") {
                            "Abonent boshqa qoʻngʻiroqda band"
                        } else {
                            "Qoʻngʻiroq rad etildi"
                        }
                        val dir = if (isCaller) CallDirection.OUTGOING else CallDirection.MISSED
                        saveHistoryRecord(current, dir, 0L)
                        _uiMessage.tryEmit(msg)
                        resetCallState()
                    }
                    "ended", "missed" -> {
                        lastEndedCallId = callId
                        val dir = when {
                            isCaller -> CallDirection.OUTGOING
                            current.phase == CallPhase.INCOMING || snapshot.status == "missed" -> CallDirection.MISSED
                            else -> CallDirection.INCOMING
                        }
                        saveHistoryRecord(current, dir, current.elapsedSeconds)
                        _uiMessage.tryEmit(
                            if (snapshot.status == "missed") "Javob berilmadi" else "Qoʻngʻiroq yakunlandi"
                        )
                        resetCallState()
                    }
                }

                // Callee processes offer once accepted (or as soon as connecting)
                if (!isCaller && !handledOffer && _callState.value.phase == CallPhase.CONNECTING) {
                    val offer = snapshot.offer
                    if (offer != null && offer.sdp.isNotBlank()) {
                        handledOffer = true
                        val offerSdp = SessionDescription(
                            SessionDescription.Type.fromCanonicalForm(offer.type),
                            offer.sdp
                        )
                        webRtcEngine.setRemoteOfferAndCreateAnswer(offerSdp) { answerSdp ->
                            firebaseRepository.writeAnswer(
                                callId = callId,
                                sdp = answerSdp.description,
                                type = answerSdp.type.canonicalForm()
                            )
                        }
                    }
                }
            }
        }

        iceObserverJob = scope.launch {
            firebaseRepository.observeIceCandidates(callId, fromCaller = !isCaller).collect { payload ->
                webRtcEngine.addRemoteIceCandidate(
                    IceCandidate(payload.sdpMid, payload.sdpMLineIndex, payload.candidate)
                )
            }
        }
    }

    private fun onWebRtcConnected() {
        scope.launch {
            ringTimeoutJob?.cancel()
            tonePlayer.stopAll()
            val current = _callState.value
            if (current.phase == CallPhase.IDLE) return@launch
            _callState.value = current.copy(
                phase = CallPhase.CONNECTED,
                statusMessage = "Aloqa oʻrnatildi"
            )
            webRtcEngine.setSpeakerphoneEnabled(current.isSpeakerOn)
            startCallTimer()
        }
    }

    private fun startCallTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            var seconds = 0L
            while (isActive && _callState.value.phase == CallPhase.CONNECTED) {
                delay(1000L)
                seconds++
                _callState.value = _callState.value.copy(elapsedSeconds = seconds)
            }
        }
    }

    private fun startRingTimeout(callId: String, calleePhone: String) {
        ringTimeoutJob?.cancel()
        ringTimeoutJob = scope.launch {
            delay(45_000L)
            val current = _callState.value
            if (current.callId == callId && (current.phase == CallPhase.RINGING || current.phase == CallPhase.DIALING)) {
                lastEndedCallId = callId
                firebaseRepository.updateCallStatus(callId, calleePhone, "missed")
                saveHistoryRecord(current, CallDirection.OUTGOING, 0L)
                _uiMessage.tryEmit("Abonent javob bermadi")
                resetCallState()
            }
        }
    }

    private fun showIncomingCallNotificationAndUi(
        callId: String,
        callerPhone: String,
        callerName: String,
        callType: CallType
    ) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = CallNotificationHelper.buildIncomingCallNotification(
            context = context,
            callId = callId,
            callerPhone = callerPhone,
            callerName = callerName,
            callType = callType
        )
        manager.notify(CallNotificationHelper.NOTIF_ID_INCOMING, notification)

        try {
            val intent = Intent(context, IncomingCallActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("call_id", callId)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private fun startActiveCallForegroundService(peerDisplay: String, callType: CallType) {
        try {
            val intent = Intent(context, ActiveCallService::class.java).apply {
                putExtra("peer_display", peerDisplay)
                putExtra("call_type", callType.wireValue)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (_: Exception) {
        }
    }

    private fun stopActiveCallForegroundService() {
        try {
            context.stopService(Intent(context, ActiveCallService::class.java))
        } catch (_: Exception) {
        }
    }

    private fun saveHistoryRecord(
        state: ActiveCallState,
        direction: CallDirection,
        durationSeconds: Long
    ) {
        if (state.callId.isBlank() || state.peerPhone.isBlank()) return
        scope.launch(Dispatchers.IO) {
            dao.upsertCallHistory(
                CallHistoryEntity(
                    callId = state.callId,
                    peerPhone = state.peerPhone,
                    peerName = state.peerName.ifBlank { PhoneNumberUtils.formatForDisplay(state.peerPhone) },
                    direction = direction.name,
                    callType = state.callType.wireValue,
                    timestamp = if (callStartedAtMs > 0L) callStartedAtMs else System.currentTimeMillis(),
                    durationSeconds = durationSeconds
                )
            )
        }
    }

    private fun resetCallState() {
        callObserverJob?.cancel()
        iceObserverJob?.cancel()
        timerJob?.cancel()
        ringTimeoutJob?.cancel()
        callObserverJob = null
        iceObserverJob = null
        timerJob = null
        ringTimeoutJob = null
        handledOffer = false
        handledAnswer = false
        tonePlayer.stopAll()
        CallNotificationHelper.cancelIncomingNotification(context)
        stopActiveCallForegroundService()
        webRtcEngine.releaseSession()
        _callState.value = ActiveCallState()
    }
}
