package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.CallPhase
import com.example.model.CallType
import com.example.model.PhoneNumberUtils
import com.example.ui.AloqaViewModel
import com.example.ui.screens.ActiveCallOverlay
import com.example.ui.screens.AddContactDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DialerScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MessagesScreen
import com.example.ui.theme.AloqaTheme
import com.example.ui.theme.CallAcceptGreen
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.launch

private enum class MainTab(
    val titleUz: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DIALER(
        titleUz = "Telefon qilish",
        selectedIcon = Icons.Filled.Call,
        unselectedIcon = Icons.Outlined.Call,
        testTag = "nav_dialer"
    ),
    HISTORY(
        titleUz = "Tarixlar",
        selectedIcon = Icons.Filled.History,
        unselectedIcon = Icons.Outlined.History,
        testTag = "nav_history"
    ),
    MESSAGES(
        titleUz = "Xabarlar",
        selectedIcon = Icons.AutoMirrored.Filled.Chat,
        unselectedIcon = Icons.AutoMirrored.Outlined.Chat,
        testTag = "nav_messages"
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            AloqaTheme {
                AloqaRootScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AloqaRootScreen(
    viewModel: AloqaViewModel = viewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val session by viewModel.session.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val callState by viewModel.callState.collectAsStateWithLifecycle()
    val dialedNumber by viewModel.dialerDigits.collectAsStateWithLifecycle()
    val registeredUsers by viewModel.registeredUsers.collectAsStateWithLifecycle()
    val callHistory by viewModel.callHistory.collectAsStateWithLifecycle()
    val savedContacts by viewModel.savedContacts.collectAsStateWithLifecycle()
    val chatThreads by viewModel.chatThreads.collectAsStateWithLifecycle()
    val pendingCallTarget by viewModel.pendingCallTarget.collectAsStateWithLifecycle()
    val activeChatPeer by viewModel.activeChatPeer.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.DIALER) }
    var saveContactPhone by remember { mutableStateOf<String?>(null) }
    var showAccountDialog by remember { mutableStateOf(false) }

    var queuedCallTarget by remember { mutableStateOf<String?>(null) }
    var queuedCallType by remember { mutableStateOf(CallType.AUDIO) }

    val callPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val target = queuedCallTarget ?: return@rememberLauncherForActivityResult
        val type = queuedCallType
        queuedCallTarget = null
        val micOk = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        val camOk = type == CallType.AUDIO || grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        if (micOk && camOk) {
            viewModel.startCall(target, type)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Qoʻngʻiroq qilish uchun mikrofon va kamera ruxsati kerak")
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(session.isLoggedIn) {
        if (session.isLoggedIn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.callController.uiMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    fun launchCallWithPermissions(targetPhone: String, callType: CallType) {
        viewModel.dismissCallModePicker()
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (callType == CallType.VIDEO) {
            needed.add(Manifest.permission.CAMERA)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            viewModel.startCall(targetPhone, callType)
        } else {
            queuedCallTarget = targetPhone
            queuedCallType = callType
            callPermissionLauncher.launch(missing.toTypedArray())
        }
    }

    if (!session.isLoggedIn) {
        AuthScreen(
            state = authState,
            onSelectCountry = viewModel::selectAuthCountry,
            onDigitsChange = viewModel::updateAuthDigits,
            onPasswordChange = viewModel::updateAuthPassword,
            onConfirmPasswordChange = viewModel::updateAuthConfirmPassword,
            onDisplayNameChange = viewModel::updateAuthDisplayName,
            onBackToNumber = viewModel::backToNumberEntry,
            onCheckNumber = viewModel::checkNumberAndProceed,
            onSubmitPassword = viewModel::submitPasswordAndEnter
        )
        return
    }

    val totalUnread = remember(chatThreads) { chatThreads.sumOf { it.unreadCount } }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 4.dp
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.titleUz
                                        )
                                    },
                                    label = {
                                        val labelText = if (tab == MainTab.MESSAGES && totalUnread > 0) {
                                            "${tab.titleUz} ($totalUnread)"
                                        } else {
                                            tab.titleUz
                                        }
                                        Text(labelText, maxLines = 1)
                                    },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            modifier = Modifier
                                .fillMaxHeight()
                                .statusBarsPadding()
                                .navigationBarsPadding(),
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            Spacer(modifier = Modifier.height(16.dp))
                            MainTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.titleUz
                                        )
                                    },
                                    label = { Text(tab.titleUz) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .statusBarsPadding()
                    ) {
                        // Top Account Bar
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "Aloqa",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(if (isOnline) CallAcceptGreen else WarningAmber)
                                        )
                                        Text(
                                            text = PhoneNumberUtils.formatForDisplay(session.phoneNumber),
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontFamily = JetBrainsMonoFamily
                                            ),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = if (isOnline) "• Onlayn" else "• Oflayn",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { showAccountDialog = true },
                                    modifier = Modifier.testTag("account_logout_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                                        contentDescription = "Hisobdan chiqish",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = !isOnline) {
                            Surface(
                                color = WarningAmber.copy(alpha = 0.16f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudOff,
                                        contentDescription = null,
                                        tint = WarningAmber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Oflayn rejim — qoʻngʻiroq qilish uchun internet kerak",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            when (currentTab) {
                                MainTab.DIALER -> DialerScreen(
                                    dialedNumber = dialedNumber,
                                    registeredUsers = registeredUsers,
                                    onAppendChar = viewModel::appendDialChar,
                                    onSetPrefix = viewModel::setDialerPrefix,
                                    onSelectSuggestion = viewModel::setDialerNumber,
                                    onBackspace = viewModel::backspaceDialer,
                                    onClear = viewModel::clearDialer,
                                    onCallClick = viewModel::requestCallModePicker,
                                    onMessageClick = { phone ->
                                        viewModel.openChat(phone)
                                        currentTab = MainTab.MESSAGES
                                    },
                                    onSaveContactClick = { phone ->
                                        saveContactPhone = phone
                                    }
                                )

                                MainTab.HISTORY -> HistoryScreen(
                                    callHistory = callHistory,
                                    savedContacts = savedContacts,
                                    registeredUsers = registeredUsers,
                                    onCallTarget = viewModel::requestCallModePicker,
                                    onMessageTarget = { phone ->
                                        viewModel.openChat(phone)
                                        currentTab = MainTab.MESSAGES
                                    },
                                    onSaveContact = viewModel::saveContact,
                                    onDeleteContact = viewModel::deleteContact,
                                    onDeleteHistory = viewModel::deleteCallHistory
                                )

                                MainTab.MESSAGES -> MessagesScreen(
                                    myPhone = session.phoneNumber,
                                    threads = chatThreads,
                                    registeredUsers = registeredUsers,
                                    activePeerPhone = activeChatPeer,
                                    observeMessages = viewModel::observeMessages,
                                    onOpenChat = viewModel::openChat,
                                    onCloseChat = viewModel::closeChat,
                                    onSendMessage = viewModel::sendMessage,
                                    onStartCall = { phone, type ->
                                        launchCallWithPermissions(phone, type)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Call Mode Selection Bottom Sheet (Oddiy telefon vs Video telefon)
        val targetForCall = pendingCallTarget
        if (targetForCall != null) {
            ModalBottomSheet(
                onDismissRequest = viewModel::dismissCallModePicker,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Qoʻngʻiroq turini tanlang",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = PhoneNumberUtils.formatForDisplay(targetForCall),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMonoFamily
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )

                    CallModeOptionCard(
                        icon = Icons.Rounded.Call,
                        title = "Oddiy telefon",
                        subtitle = "Ovozli aloqa • Oddiy qoʻngʻiroq ovozi va diktafon rejimi",
                        accentColor = CallAcceptGreen,
                        onClick = { launchCallWithPermissions(targetForCall, CallType.AUDIO) },
                        modifier = Modifier.testTag("call_mode_audio")
                    )

                    CallModeOptionCard(
                        icon = Icons.Rounded.Videocam,
                        title = "Video telefon",
                        subtitle = "Real vaqtda bir-biringizni koʻrib gaplashish",
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = { launchCallWithPermissions(targetForCall, CallType.VIDEO) },
                        modifier = Modifier.testTag("call_mode_video")
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }

        if (saveContactPhone != null) {
            AddContactDialog(
                initialPhone = saveContactPhone.orEmpty(),
                onDismiss = { saveContactPhone = null },
                onSave = { phone, name ->
                    viewModel.saveContact(phone, name)
                    saveContactPhone = null
                    scope.launch {
                        snackbarHostState.showSnackbar("Raqam saqlandi")
                    }
                }
            )
        }

        if (showAccountDialog) {
            AlertDialog(
                onDismissRequest = { showAccountDialog = false },
                title = { Text("Sizning raqamingiz") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = PhoneNumberUtils.formatForDisplay(session.phoneNumber),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = JetBrainsMonoFamily
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (session.displayName.isNotBlank()) {
                            Text("Ism: ${session.displayName}")
                        }
                        Text(
                            text = "Boshqa raqamga kirish uchun hisobdan chiqishingiz mumkin.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showAccountDialog = false
                            viewModel.logout()
                        }
                    ) {
                        Text("Chiqish", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAccountDialog = false }) {
                        Text("Yopish")
                    }
                }
            )
        }

        // Full-Screen Active / Incoming Call Overlay
        if (callState.phase != CallPhase.IDLE) {
            ActiveCallOverlay(
                state = callState,
                webRtcEngine = viewModel.callController.webRtcEngine,
                onAnswer = {
                    val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
                    if (callState.callType == CallType.VIDEO) {
                        needed.add(Manifest.permission.CAMERA)
                    }
                    val missing = needed.filter {
                        ContextCompat.checkSelfPermission(
                            context,
                            it
                        ) != PackageManager.PERMISSION_GRANTED
                    }
                    if (missing.isEmpty()) {
                        viewModel.callController.answerIncomingCall()
                    } else {
                        callPermissionLauncher.launch(missing.toTypedArray())
                    }
                },
                onDecline = { viewModel.callController.declineIncomingCall() },
                onEndCall = { viewModel.callController.endCurrentCall() },
                onToggleMute = { viewModel.callController.toggleMute() },
                onToggleSpeaker = { viewModel.callController.toggleSpeakerphone() },
                onToggleCamera = { viewModel.callController.toggleCamera() },
                onSwitchCamera = { viewModel.callController.switchCamera() }
            )
        }
    }
}

@Composable
private fun CallModeOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
