package com.example.data.remote

import android.util.Log
import com.example.data.local.AloqaDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatThreadEntity
import com.example.model.CallType
import com.example.model.CountryOption
import com.example.model.PhoneNumberUtils
import com.example.model.UserProfile
import com.example.security.PasswordHasher
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.ServerValue
import com.google.firebase.database.Transaction
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.util.UUID
import kotlin.coroutines.resume

sealed class NumberCheckResult {
    data object Available : NumberCheckResult()
    data class Registered(val displayName: String) : NumberCheckResult()
    data class Error(val message: String) : NumberCheckResult()
}

sealed class AuthResult {
    data class Success(val profile: UserProfile) : AuthResult()
    data class Error(val message: String) : AuthResult()
}

data class SdpPayload(
    val sdp: String = "",
    val type: String = ""
)

data class IceCandidatePayload(
    val sdpMid: String = "",
    val sdpMLineIndex: Int = 0,
    val candidate: String = ""
)

data class RemoteCallSnapshot(
    val callId: String = "",
    val callerPhone: String = "",
    val callerName: String = "",
    val calleePhone: String = "",
    val callType: CallType = CallType.AUDIO,
    val status: String = "",
    val offer: SdpPayload? = null,
    val answer: SdpPayload? = null
)

data class IncomingCallPayload(
    val callId: String = "",
    val callerPhone: String = "",
    val callerName: String = "",
    val callType: CallType = CallType.AUDIO,
    val status: String = "",
    val timestamp: Long = 0L
)

class FirebaseRepository(
    private val dao: AloqaDao
) {
    companion object {
        private const val TAG = "FirebaseRepository"
        const val RTDB_URL = "https://data-1bc56-default-rtdb.firebaseio.com"
        private const val NETWORK_TIMEOUT_MS = 12_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val database: FirebaseDatabase by lazy {
        FirebaseDatabase.getInstance(RTDB_URL)
    }

    private val usersRef: DatabaseReference get() = database.getReference("users")
    private val callsRef: DatabaseReference get() = database.getReference("calls")
    private val userIncomingRef: DatabaseReference get() = database.getReference("userIncoming")
    private val chatsRef: DatabaseReference get() = database.getReference("chats")
    private val userChatsRef: DatabaseReference get() = database.getReference("userChats")

    private val _registeredUsers = MutableStateFlow<List<UserProfile>>(emptyList())
    val registeredUsers: StateFlow<List<UserProfile>> = _registeredUsers.asStateFlow()

    private var userChatsListener: ValueEventListener? = null
    private var usersListener: ValueEventListener? = null
    private var syncedPhone: String? = null
    private val chatMessageListeners = mutableMapOf<String, ChildEventListener>()

    suspend fun checkNumberAvailability(rawPhone: String): NumberCheckResult {
        val phone = PhoneNumberUtils.normalize(rawPhone)
        return try {
            withTimeout(NETWORK_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    usersRef.child(phone).addListenerForSingleValueEvent(object : ValueEventListener {
                        override fun onDataChange(snapshot: DataSnapshot) {
                            if (!cont.isActive) return
                            if (snapshot.exists()) {
                                val name = snapshot.child("displayName").getValue(String::class.java)
                                    .orEmpty()
                                cont.resume(NumberCheckResult.Registered(name))
                            } else {
                                cont.resume(NumberCheckResult.Available)
                            }
                        }

                        override fun onCancelled(error: DatabaseError) {
                            if (!cont.isActive) return
                            cont.resume(NumberCheckResult.Error(error.message))
                        }
                    })
                }
            }
        } catch (e: Exception) {
            NumberCheckResult.Error(e.message ?: "Internet aloqasini tekshiring")
        }
    }

    suspend fun registerNumber(
        rawPhone: String,
        country: CountryOption,
        password: String,
        displayName: String
    ): AuthResult {
        val phone = PhoneNumberUtils.normalize(rawPhone)
        val trimmedName = displayName.trim().ifEmpty { PhoneNumberUtils.formatForDisplay(phone) }
        val passwordHash = PasswordHasher.hashPassword(password)
        return try {
            withTimeout(NETWORK_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    val userNode = usersRef.child(phone)
                    userNode.runTransaction(object : Transaction.Handler {
                        override fun doTransaction(currentData: MutableData): Transaction.Result {
                            if (currentData.value != null) {
                                return Transaction.abort()
                            }
                            val map = mapOf(
                                "phoneNumber" to phone,
                                "country" to country.code,
                                "displayName" to trimmedName,
                                "passwordHash" to passwordHash,
                                "online" to true,
                                "lastSeen" to ServerValue.TIMESTAMP,
                                "createdAt" to ServerValue.TIMESTAMP
                            )
                            currentData.value = map
                            return Transaction.success(currentData)
                        }

                        override fun onComplete(
                            error: DatabaseError?,
                            committed: Boolean,
                            currentData: DataSnapshot?
                        ) {
                            if (!cont.isActive) return
                            when {
                                error != null -> cont.resume(AuthResult.Error(error.message))
                                !committed -> cont.resume(
                                    AuthResult.Error("Bu raqam allaqachon band qilingan. Parol bilan kiring.")
                                )
                                else -> cont.resume(
                                    AuthResult.Success(
                                        UserProfile(
                                            phoneNumber = phone,
                                            country = country.code,
                                            displayName = trimmedName,
                                            online = true
                                        )
                                    )
                                )
                            }
                        }
                    })
                }
            }
        } catch (e: Exception) {
            AuthResult.Error(e.message ?: "Roʻyxatdan oʻtishda xatolik yuz berdi")
        }
    }

    suspend fun loginWithPassword(rawPhone: String, password: String): AuthResult {
        val phone = PhoneNumberUtils.normalize(rawPhone)
        return try {
            withTimeout(NETWORK_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    usersRef.child(phone).addListenerForSingleValueEvent(object : ValueEventListener {
                        override fun onDataChange(snapshot: DataSnapshot) {
                            if (!cont.isActive) return
                            if (!snapshot.exists()) {
                                cont.resume(AuthResult.Error("Raqam topilmadi"))
                                return
                            }
                            val storedHash =
                                snapshot.child("passwordHash").getValue(String::class.java).orEmpty()
                            if (!PasswordHasher.verifyPassword(password, storedHash)) {
                                cont.resume(AuthResult.Error("Parol notoʻgʻri kiritildi"))
                                return
                            }
                            val country =
                                snapshot.child("country").getValue(String::class.java) ?: "UZB"
                            val displayName =
                                snapshot.child("displayName").getValue(String::class.java)
                                    ?.ifBlank { PhoneNumberUtils.formatForDisplay(phone) }
                                    ?: PhoneNumberUtils.formatForDisplay(phone)

                            usersRef.child(phone).updateChildren(
                                mapOf(
                                    "online" to true,
                                    "lastSeen" to ServerValue.TIMESTAMP
                                )
                            )
                            cont.resume(
                                AuthResult.Success(
                                    UserProfile(
                                        phoneNumber = phone,
                                        country = country,
                                        displayName = displayName,
                                        online = true
                                    )
                                )
                            )
                        }

                        override fun onCancelled(error: DatabaseError) {
                            if (!cont.isActive) return
                            cont.resume(AuthResult.Error(error.message))
                        }
                    })
                }
            }
        } catch (e: Exception) {
            AuthResult.Error(e.message ?: "Kirishda xatolik yuz berdi")
        }
    }

    fun setOnlinePresence(rawPhone: String, online: Boolean) {
        val phone = PhoneNumberUtils.normalize(rawPhone)
        if (phone.isBlank()) return
        val ref = usersRef.child(phone)
        ref.child("online").setValue(online)
        ref.child("lastSeen").setValue(ServerValue.TIMESTAMP)
        if (online) {
            ref.child("online").onDisconnect().setValue(false)
            ref.child("lastSeen").onDisconnect().setValue(ServerValue.TIMESTAMP)
        }
    }

    suspend fun getUserProfile(rawPhone: String): UserProfile? {
        val phone = PhoneNumberUtils.normalize(rawPhone)
        if (phone.isBlank()) return null
        return try {
            withTimeout(8_000L) {
                suspendCancellableCoroutine { cont ->
                    usersRef.child(phone).addListenerForSingleValueEvent(object : ValueEventListener {
                        override fun onDataChange(snapshot: DataSnapshot) {
                            if (!cont.isActive) return
                            if (!snapshot.exists()) {
                                cont.resume(null)
                                return
                            }
                            cont.resume(
                                UserProfile(
                                    phoneNumber = phone,
                                    country = snapshot.child("country").getValue(String::class.java)
                                        ?: "UZB",
                                    displayName = snapshot.child("displayName")
                                        .getValue(String::class.java)
                                        ?.ifBlank { PhoneNumberUtils.formatForDisplay(phone) }
                                        ?: PhoneNumberUtils.formatForDisplay(phone),
                                    online = snapshot.child("online").getValue(Boolean::class.java)
                                        ?: false,
                                    lastSeen = snapshot.child("lastSeen").getValue(Long::class.java)
                                        ?: 0L
                                )
                            )
                        }

                        override fun onCancelled(error: DatabaseError) {
                            if (!cont.isActive) return
                            cont.resume(null)
                        }
                    })
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun startSyncForUser(rawPhone: String) {
        val myPhone = PhoneNumberUtils.normalize(rawPhone)
        if (myPhone.isBlank()) return
        if (syncedPhone == myPhone) return
        stopSync()
        syncedPhone = myPhone
        setOnlinePresence(myPhone, true)

        val uListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.mapNotNull { child ->
                    val phone = child.key ?: return@mapNotNull null
                    if (phone == myPhone) return@mapNotNull null
                    UserProfile(
                        phoneNumber = phone,
                        country = child.child("country").getValue(String::class.java) ?: "UZB",
                        displayName = child.child("displayName").getValue(String::class.java)
                            ?.ifBlank { PhoneNumberUtils.formatForDisplay(phone) }
                            ?: PhoneNumberUtils.formatForDisplay(phone),
                        online = child.child("online").getValue(Boolean::class.java) ?: false,
                        lastSeen = child.child("lastSeen").getValue(Long::class.java) ?: 0L
                    )
                }.sortedByDescending { it.online }
                _registeredUsers.value = list
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "Users sync cancelled: ${error.message}")
            }
        }
        usersListener = uListener
        usersRef.addValueEventListener(uListener)

        val chatsListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                scope.launch {
                    snapshot.children.forEach { child ->
                        val peerPhone = child.key ?: return@forEach
                        val lastMsg =
                            child.child("lastMessage").getValue(String::class.java).orEmpty()
                        val lastTs =
                            child.child("lastTimestamp").getValue(Long::class.java) ?: 0L
                        val unread =
                            child.child("unreadCount").getValue(Int::class.java) ?: 0
                        val savedName = dao.getSavedContact(peerPhone)?.displayName
                        dao.upsertChatThread(
                            ChatThreadEntity(
                                peerPhone = peerPhone,
                                peerName = savedName ?: PhoneNumberUtils.formatForDisplay(peerPhone),
                                lastMessage = lastMsg,
                                lastTimestamp = lastTs,
                                unreadCount = unread
                            )
                        )
                        attachMessagesListener(myPhone, peerPhone)
                    }
                    flushPendingMessages(myPhone)
                }
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "userChats sync cancelled: ${error.message}")
            }
        }
        userChatsListener = chatsListener
        userChatsRef.child(myPhone).addValueEventListener(chatsListener)
    }

    fun attachMessagesListener(myPhone: String, peerRawPhone: String) {
        val peerPhone = PhoneNumberUtils.normalize(peerRawPhone)
        val pairKey = PhoneNumberUtils.chatPairKey(myPhone, peerPhone)
        if (chatMessageListeners.containsKey(pairKey)) return

        val listener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                val id = snapshot.key ?: return
                val sender = snapshot.child("senderPhone").getValue(String::class.java).orEmpty()
                val receiver =
                    snapshot.child("receiverPhone").getValue(String::class.java).orEmpty()
                val text = snapshot.child("text").getValue(String::class.java).orEmpty()
                val ts = snapshot.child("timestamp").getValue(Long::class.java)
                    ?: System.currentTimeMillis()
                if (text.isBlank()) return

                scope.launch {
                    dao.upsertMessage(
                        ChatMessageEntity(
                            id = id,
                            peerPhone = peerPhone,
                            senderPhone = sender,
                            receiverPhone = receiver,
                            text = text,
                            timestamp = ts,
                            syncStatus = "SYNCED"
                        )
                    )
                    val savedName = dao.getSavedContact(peerPhone)?.displayName
                    dao.upsertChatThread(
                        ChatThreadEntity(
                            peerPhone = peerPhone,
                            peerName = savedName ?: PhoneNumberUtils.formatForDisplay(peerPhone),
                            lastMessage = text,
                            lastTimestamp = ts,
                            unreadCount = 0
                        )
                    )
                }
            }

            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {}
            override fun onChildRemoved(snapshot: DataSnapshot) {}
            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
            override fun onCancelled(error: DatabaseError) {}
        }

        chatMessageListeners[pairKey] = listener
        chatsRef.child(pairKey).child("messages").addChildEventListener(listener)
    }

    suspend fun sendMessage(myRawPhone: String, peerRawPhone: String, text: String) {
        val myPhone = PhoneNumberUtils.normalize(myRawPhone)
        val peerPhone = PhoneNumberUtils.normalize(peerRawPhone)
        val trimmed = text.trim()
        if (myPhone.isBlank() || peerPhone.isBlank() || trimmed.isEmpty()) return

        attachMessagesListener(myPhone, peerPhone)
        val msgId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        val localEntity = ChatMessageEntity(
            id = msgId,
            peerPhone = peerPhone,
            senderPhone = myPhone,
            receiverPhone = peerPhone,
            text = trimmed,
            timestamp = now,
            syncStatus = "PENDING"
        )
        dao.upsertMessage(localEntity)
        val savedName = dao.getSavedContact(peerPhone)?.displayName
        dao.upsertChatThread(
            ChatThreadEntity(
                peerPhone = peerPhone,
                peerName = savedName ?: PhoneNumberUtils.formatForDisplay(peerPhone),
                lastMessage = trimmed,
                lastTimestamp = now,
                unreadCount = 0
            )
        )

        pushMessageToFirebase(myPhone, localEntity)
    }

    private fun pushMessageToFirebase(myPhone: String, msg: ChatMessageEntity) {
        val pairKey = PhoneNumberUtils.chatPairKey(msg.senderPhone, msg.receiverPhone)
        val payload = mapOf(
            "id" to msg.id,
            "senderPhone" to msg.senderPhone,
            "receiverPhone" to msg.receiverPhone,
            "text" to msg.text,
            "timestamp" to msg.timestamp
        )
        chatsRef.child(pairKey).child("messages").child(msg.id).setValue(payload)
            .addOnSuccessListener {
                scope.launch {
                    dao.upsertMessage(msg.copy(syncStatus = "SYNCED"))
                }
                val myThreadUpdate = mapOf(
                    "peerPhone" to msg.receiverPhone,
                    "lastMessage" to msg.text,
                    "lastTimestamp" to msg.timestamp,
                    "lastSender" to myPhone,
                    "unreadCount" to 0
                )
                val peerThreadUpdate = mapOf(
                    "peerPhone" to myPhone,
                    "lastMessage" to msg.text,
                    "lastTimestamp" to msg.timestamp,
                    "lastSender" to myPhone,
                    "unreadCount" to 1
                )
                userChatsRef.child(myPhone).child(msg.receiverPhone).setValue(myThreadUpdate)
                userChatsRef.child(msg.receiverPhone).child(myPhone).setValue(peerThreadUpdate)
            }
    }

    suspend fun flushPendingMessages(myPhone: String) {
        val pending = dao.getPendingMessages()
        pending.forEach { msg ->
            pushMessageToFirebase(myPhone, msg)
        }
    }

    fun clearUnreadInFirebase(myRawPhone: String, peerRawPhone: String) {
        val myPhone = PhoneNumberUtils.normalize(myRawPhone)
        val peerPhone = PhoneNumberUtils.normalize(peerRawPhone)
        if (myPhone.isBlank() || peerPhone.isBlank()) return
        userChatsRef.child(myPhone).child(peerPhone).child("unreadCount").setValue(0)
    }

    fun observeIncomingCalls(rawPhone: String): Flow<IncomingCallPayload?> = callbackFlow {
        val myPhone = PhoneNumberUtils.normalize(rawPhone)
        if (myPhone.isBlank()) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val ref = userIncomingRef.child(myPhone)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!snapshot.exists()) {
                    trySend(null)
                    return
                }
                val payload = IncomingCallPayload(
                    callId = snapshot.child("callId").getValue(String::class.java).orEmpty(),
                    callerPhone = snapshot.child("callerPhone").getValue(String::class.java)
                        .orEmpty(),
                    callerName = snapshot.child("callerName").getValue(String::class.java)
                        .orEmpty(),
                    callType = CallType.fromWire(
                        snapshot.child("callType").getValue(String::class.java)
                    ),
                    status = snapshot.child("status").getValue(String::class.java).orEmpty(),
                    timestamp = snapshot.child("timestamp").getValue(Long::class.java) ?: 0L
                )
                trySend(payload)
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "Incoming call listener cancelled: ${error.message}")
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    suspend fun createOutgoingCall(
        callerPhone: String,
        callerName: String,
        calleePhone: String,
        callType: CallType
    ): String {
        val callId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val callData = mapOf(
            "callId" to callId,
            "callerPhone" to callerPhone,
            "callerName" to callerName,
            "calleePhone" to calleePhone,
            "callType" to callType.wireValue,
            "status" to "ringing",
            "createdAt" to now
        )
        val incomingData = mapOf(
            "callId" to callId,
            "callerPhone" to callerPhone,
            "callerName" to callerName,
            "callType" to callType.wireValue,
            "status" to "ringing",
            "timestamp" to now
        )
        callsRef.child(callId).setValue(callData)
        userIncomingRef.child(calleePhone).setValue(incomingData)
        return callId
    }

    fun writeOffer(callId: String, sdp: String, type: String) {
        callsRef.child(callId).child("offer").setValue(
            mapOf("sdp" to sdp, "type" to type)
        )
    }

    fun writeAnswer(callId: String, sdp: String, type: String) {
        callsRef.child(callId).child("answer").setValue(
            mapOf("sdp" to sdp, "type" to type)
        )
    }

    fun addIceCandidate(
        callId: String,
        isCaller: Boolean,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidate: String
    ) {
        val node = if (isCaller) "callerCandidates" else "calleeCandidates"
        callsRef.child(callId).child(node).push().setValue(
            mapOf(
                "sdpMid" to sdpMid,
                "sdpMLineIndex" to sdpMLineIndex,
                "candidate" to candidate
            )
        )
    }

    fun updateCallStatus(callId: String, calleePhone: String, status: String) {
        if (callId.isNotBlank()) {
            val updates = mutableMapOf<String, Any>("status" to status)
            if (status == "accepted") {
                updates["answeredAt"] = ServerValue.TIMESTAMP
            } else if (status == "ended" || status == "declined" || status == "missed") {
                updates["endedAt"] = ServerValue.TIMESTAMP
            }
            callsRef.child(callId).updateChildren(updates)
        }
        if (calleePhone.isNotBlank()) {
            userIncomingRef.child(calleePhone).child("status").setValue(status)
        }
    }

    fun observeCall(callId: String): Flow<RemoteCallSnapshot?> = callbackFlow {
        val ref = callsRef.child(callId)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!snapshot.exists()) {
                    trySend(null)
                    return
                }
                val offerSnap = snapshot.child("offer")
                val offer = if (offerSnap.exists()) {
                    SdpPayload(
                        sdp = offerSnap.child("sdp").getValue(String::class.java).orEmpty(),
                        type = offerSnap.child("type").getValue(String::class.java).orEmpty()
                    )
                } else null

                val answerSnap = snapshot.child("answer")
                val answer = if (answerSnap.exists()) {
                    SdpPayload(
                        sdp = answerSnap.child("sdp").getValue(String::class.java).orEmpty(),
                        type = answerSnap.child("type").getValue(String::class.java).orEmpty()
                    )
                } else null

                trySend(
                    RemoteCallSnapshot(
                        callId = snapshot.child("callId").getValue(String::class.java) ?: callId,
                        callerPhone = snapshot.child("callerPhone").getValue(String::class.java)
                            .orEmpty(),
                        callerName = snapshot.child("callerName").getValue(String::class.java)
                            .orEmpty(),
                        calleePhone = snapshot.child("calleePhone").getValue(String::class.java)
                            .orEmpty(),
                        callType = CallType.fromWire(
                            snapshot.child("callType").getValue(String::class.java)
                        ),
                        status = snapshot.child("status").getValue(String::class.java).orEmpty(),
                        offer = offer,
                        answer = answer
                    )
                )
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "observeCall cancelled: ${error.message}")
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun observeIceCandidates(callId: String, fromCaller: Boolean): Flow<IceCandidatePayload> =
        callbackFlow {
            val node = if (fromCaller) "callerCandidates" else "calleeCandidates"
            val ref = callsRef.child(callId).child(node)
            val listener = object : ChildEventListener {
                override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                    val sdpMid = snapshot.child("sdpMid").getValue(String::class.java).orEmpty()
                    val mLine =
                        snapshot.child("sdpMLineIndex").getValue(Int::class.java) ?: 0
                    val candidate =
                        snapshot.child("candidate").getValue(String::class.java).orEmpty()
                    if (candidate.isNotBlank()) {
                        trySend(IceCandidatePayload(sdpMid, mLine, candidate))
                    }
                }

                override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {}
                override fun onChildRemoved(snapshot: DataSnapshot) {}
                override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
                override fun onCancelled(error: DatabaseError) {}
            }
            ref.addChildEventListener(listener)
            awaitClose { ref.removeEventListener(listener) }
        }

    fun stopSync() {
        val current = syncedPhone
        if (!current.isNullOrBlank()) {
            userChatsListener?.let { userChatsRef.child(current).removeEventListener(it) }
        }
        usersListener?.let { usersRef.removeEventListener(it) }
        chatMessageListeners.forEach { (pairKey, listener) ->
            chatsRef.child(pairKey).child("messages").removeEventListener(listener)
        }
        chatMessageListeners.clear()
        userChatsListener = null
        usersListener = null
        syncedPhone = null
    }
}
