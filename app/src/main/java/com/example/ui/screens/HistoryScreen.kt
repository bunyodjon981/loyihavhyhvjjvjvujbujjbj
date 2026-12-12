package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CallHistoryEntity
import com.example.data.local.SavedContactEntity
import com.example.model.CallDirection
import com.example.model.CallType
import com.example.model.PhoneNumberUtils
import com.example.model.UserProfile
import com.example.ui.theme.CallAcceptGreen
import com.example.ui.theme.CallEndRed
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    callHistory: List<CallHistoryEntity>,
    savedContacts: List<SavedContactEntity>,
    registeredUsers: List<UserProfile>,
    onCallTarget: (String) -> Unit,
    onMessageTarget: (String) -> Unit,
    onSaveContact: (String, String) -> Unit,
    onDeleteContact: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showAddContactDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            ) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("history_tab_calls")
                ) {
                    Text("Qoʻngʻiroqlar (${callHistory.size})")
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("history_tab_saved")
                ) {
                    Text("Saqlanganlar (${savedContacts.size})")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (selectedTab == 0) {
                if (callHistory.isEmpty()) {
                    EmptyHistoryPlaceholder(
                        icon = Icons.Rounded.History,
                        title = "Qoʻngʻiroqlar tarixi boʻsh",
                        subtitle = "Qoʻngʻiroq qilganingizdan yoki qabul qilganingizdan soʻng bu yerda saqlanadi"
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(callHistory, key = { it.callId }) { item ->
                            CallHistoryCard(
                                item = item,
                                onClick = { onCallTarget(item.peerPhone) },
                                onMessageClick = { onMessageTarget(item.peerPhone) },
                                onDeleteClick = { onDeleteHistory(item.callId) }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 84.dp)
                ) {
                    if (savedContacts.isEmpty() && registeredUsers.isEmpty()) {
                        item {
                            EmptyHistoryPlaceholder(
                                icon = Icons.Rounded.Contacts,
                                title = "Saqlangan raqamlar yoʻq",
                                subtitle = "Pastdagi + tugmasi orqali tez-tez qoʻngʻiroq qiladigan raqamlarni saqlang"
                            )
                        }
                    } else {
                        if (savedContacts.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Saqlangan raqamlar",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                            }
                            items(savedContacts, key = { "saved_${it.phoneNumber}" }) { contact ->
                                SavedContactCard(
                                    phone = contact.phoneNumber,
                                    name = contact.displayName,
                                    isOnline = registeredUsers.any {
                                        it.phoneNumber == contact.phoneNumber && it.online
                                    },
                                    onCallClick = { onCallTarget(contact.phoneNumber) },
                                    onMessageClick = { onMessageTarget(contact.phoneNumber) },
                                    onDeleteClick = { onDeleteContact(contact.phoneNumber) }
                                )
                            }
                        }

                        if (registeredUsers.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Aloqa foydalanuvchilari (Firebase)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                                )
                            }
                            items(registeredUsers, key = { "user_${it.phoneNumber}" }) { user ->
                                SavedContactCard(
                                    phone = user.phoneNumber,
                                    name = user.displayName,
                                    isOnline = user.online,
                                    onCallClick = { onCallTarget(user.phoneNumber) },
                                    onMessageClick = { onMessageTarget(user.phoneNumber) },
                                    onDeleteClick = null
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddContactDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("add_contact_fab")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Raqam saqlash"
            )
        }
    }

    if (showAddContactDialog) {
        AddContactDialog(
            onDismiss = { showAddContactDialog = false },
            onSave = { phone, name ->
                onSaveContact(phone, name)
                showAddContactDialog = false
                selectedTab = 1
            }
        )
    }
}

@Composable
private fun CallHistoryCard(
    item: CallHistoryEntity,
    onClick: () -> Unit,
    onMessageClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val direction = remember(item.direction) {
        runCatching { CallDirection.valueOf(item.direction) }.getOrDefault(CallDirection.OUTGOING)
    }
    val callType = remember(item.callType) { CallType.fromWire(item.callType) }
    val timeStr = remember(item.timestamp) {
        SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(item.timestamp))
    }

    val (dirIcon, dirColor, dirLabel) = when (direction) {
        CallDirection.OUTGOING -> Triple(
            Icons.AutoMirrored.Rounded.CallMade,
            MaterialTheme.colorScheme.primary,
            "Chiquvchi"
        )
        CallDirection.INCOMING -> Triple(
            Icons.AutoMirrored.Rounded.CallReceived,
            CallAcceptGreen,
            "Kiruvchi"
        )
        CallDirection.MISSED -> Triple(
            Icons.AutoMirrored.Rounded.CallMissed,
            CallEndRed,
            "Oʻtkazib yuborilgan"
        )
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(dirColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = dirIcon,
                    contentDescription = dirLabel,
                    tint = dirColor
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.peerName.ifBlank { PhoneNumberUtils.formatForDisplay(item.peerPhone) },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = PhoneNumberUtils.formatForDisplay(item.peerPhone),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = JetBrainsMonoFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (callType == CallType.VIDEO) {
                            Icons.Rounded.Videocam
                        } else {
                            Icons.Rounded.Call
                        },
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$dirLabel • $timeStr" + if (item.durationSeconds > 0) {
                            " • ${formatDuration(item.durationSeconds)}"
                        } else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (direction == CallDirection.MISSED) {
                            CallEndRed
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            IconButton(onClick = onMessageClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Chat,
                    contentDescription = "Xabar yozish",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Oʻchirish",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SavedContactCard(
    phone: String,
    name: String,
    isOnline: Boolean,
    onCallClick: () -> Unit,
    onMessageClick: () -> Unit,
    onDeleteClick: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onCallClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = name.firstOrNull()?.uppercaseChar()?.toString() ?: "+",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isOnline) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(CallAcceptGreen)
                        )
                    }
                }
                Text(
                    text = PhoneNumberUtils.formatForDisplay(phone),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = JetBrainsMonoFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(onClick = onMessageClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Chat,
                    contentDescription = "Xabar yozish",
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
            IconButton(onClick = onCallClick) {
                Icon(
                    imageVector = Icons.Rounded.Call,
                    contentDescription = "Qoʻngʻiroq qilish",
                    tint = CallAcceptGreen
                )
            }
            if (onDeleteClick != null) {
                IconButton(onClick = onDeleteClick) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Oʻchirish",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyHistoryPlaceholder(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun AddContactDialog(
    initialPhone: String = "+",
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var phone by remember { mutableStateOf(initialPhone) }
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Raqamni saqlash") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = phone,
                    onValueChange = {
                        phone = it
                        error = null
                    },
                    label = { Text("Telefon raqami (+998...)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Ism") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(
                        text = error.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val norm = PhoneNumberUtils.normalize(phone)
                    if (!PhoneNumberUtils.isValidNumber(norm)) {
                        error = "Toʻgʻri telefon raqamini kiriting"
                    } else {
                        onSave(norm, name)
                    }
                }
            ) {
                Text("Saqlash")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Bekor qilish")
            }
        }
    )
}

fun formatDuration(seconds: Long): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
