package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.contacts.DeviceContact
import com.example.data.model.RecentContact
import com.example.ui.FirestoreUiState
import com.example.ui.theme.AcousticCyan
import com.example.ui.theme.DeepPlumSurface
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.ElevatedPlumCard
import com.example.ui.theme.MidnightPlum
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SoftLavender
import com.example.ui.theme.SubtlePlumStroke

@Composable
fun ContactsScreen(
    hasContactsPermission: Boolean,
    deviceContacts: List<DeviceContact>,
    recentContactsState: FirestoreUiState<List<RecentContact>>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onPermissionResult: (Boolean) -> Unit,
    onConfirmContact: (DeviceContact) -> Unit,
    onAddManualContact: (name: String, phone: String) -> Unit
) {
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = onPermissionResult
    )

    var pendingConfirmContact by remember { mutableStateOf<DeviceContact?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var hasAutoRequestedPermission by rememberSaveable { mutableStateOf(false) }

    // Request READ_CONTACTS permission only when the user opens the contact selection view.
    LaunchedEffect(hasContactsPermission) {
        if (!hasContactsPermission && !hasAutoRequestedPermission) {
            hasAutoRequestedPermission = true
            permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    val recentList = (recentContactsState as? FirestoreUiState.Success)?.data.orEmpty()
    val filteredDeviceContacts = remember(deviceContacts, searchQuery) {
        val q = searchQuery.trim().lowercase()
        val qDigits = q.filter { it.isDigit() }
        if (q.isBlank()) deviceContacts
        else deviceContacts.filter {
            it.displayName.lowercase().contains(q) ||
                it.phoneNumber.lowercase().contains(q) ||
                (qDigits.length >= 3 && it.phoneNumber.filter { ch -> ch.isDigit() }.contains(qDigits))
        }
    }
    val filteredRecent = remember(recentList, searchQuery) {
        val q = searchQuery.trim().lowercase()
        val qDigits = q.filter { it.isDigit() }
        if (q.isBlank()) recentList
        else recentList.filter {
            it.displayName.lowercase().contains(q) ||
                it.phoneNumber.lowercase().contains(q) ||
                (qDigits.length >= 3 && it.phoneNumber.filter { ch -> ch.isDigit() }.contains(qDigits))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(MidnightPlum, ObsidianVoid)))
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Contacts",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Select and confirm recipient identity before sending",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { showAddDialog = true },
                        border = BorderStroke(1.dp, SubtlePlumStroke),
                        modifier = Modifier.testTag("add_manual_contact_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = "Add contact",
                            tint = AcousticCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add", color = SoftLavender)
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Search name or phone number...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = SoftLavender
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = SoftLavender
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricViolet,
                        unfocusedBorderColor = SubtlePlumStroke,
                        focusedContainerColor = DeepPlumSurface,
                        unfocusedContainerColor = DeepPlumSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contacts_search_input")
                )
            }

            if (!hasContactsPermission) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = ElevatedPlumCard,
                        border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Contacts,
                                    contentDescription = null,
                                    tint = AcousticCyan
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Device Contacts Access",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "TalkSend only reads your Android Contacts when you explicitly choose to browse or match recipients. You can also add contacts manually anytime.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = {
                                    permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricViolet,
                                    contentColor = Color(0xFF14082E)
                                ),
                                modifier = Modifier.testTag("request_contacts_permission_button")
                            ) {
                                Text("Allow Contacts Access")
                            }
                        }
                    }
                }
            }

            if (filteredRecent.isNotEmpty()) {
                item {
                    Text(
                        text = "Confirmed Recent Recipients",
                        style = MaterialTheme.typography.titleMedium,
                        color = AcousticCyan
                    )
                }
                items(filteredRecent, key = { "recent_${it.id}" }) { recent ->
                    val dc = DeviceContact(
                        id = recent.id,
                        displayName = recent.displayName,
                        phoneNumber = recent.phoneNumber,
                        initials = recent.initials
                    )
                    ContactRowCard(contact = dc, subtitle = "${recent.phoneNumber} • Used ${recent.usageCount}x") {
                        pendingConfirmContact = dc
                    }
                }
            }

            if (hasContactsPermission) {
                item {
                    Text(
                        text = "Android Contacts (${filteredDeviceContacts.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = SoftLavender
                    )
                }
                if (filteredDeviceContacts.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = DeepPlumSurface,
                            border = BorderStroke(1.dp, SubtlePlumStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No matching device contacts found. Use \"Add\" above to enter a recipient manually.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(filteredDeviceContacts, key = { "dev_${it.id}_${it.phoneNumber}" }) { contact ->
                        ContactRowCard(
                            contact = contact,
                            subtitle = "${contact.phoneLabel} • ${contact.phoneNumber}"
                        ) {
                            pendingConfirmContact = contact
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    pendingConfirmContact?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingConfirmContact = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = AcousticCyan
                )
            },
            title = { Text("Confirm Recipient Identity") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Name: ${target.displayName}", style = MaterialTheme.typography.titleMedium)
                    Text("Phone: ${target.phoneNumber}", style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "TalkSend always confirms the exact person and number before drafting a voice message.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirmContact = null
                        onConfirmContact(target)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricViolet,
                        contentColor = Color(0xFF14082E)
                    )
                ) {
                    Text("Confirm & Draft")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmContact = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAddDialog) {
        AddManualContactDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name, phone ->
                showAddDialog = false
                onAddManualContact(name, phone)
            }
        )
    }
}

@Composable
private fun ContactRowCard(
    contact: DeviceContact,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DeepPlumSurface,
        border = BorderStroke(1.dp, SubtlePlumStroke),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(ElectricViolet.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = contact.initials,
                    style = MaterialTheme.typography.titleMedium,
                    color = SoftLavender
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = contact.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "Select",
                style = MaterialTheme.typography.labelLarge,
                color = AcousticCyan
            )
        }
    }
}

@Composable
fun AddManualContactDialog(
    initialName: String = "",
    onDismiss: () -> Unit,
    onConfirm: (name: String, phone: String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var phone by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add WhatsApp Recipient") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name (e.g. KAX)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number (+1...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, phone) },
                enabled = name.isNotBlank() && phone.isNotBlank()
            ) {
                Text("Save & Select")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
