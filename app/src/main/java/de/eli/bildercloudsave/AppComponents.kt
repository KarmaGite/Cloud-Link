package de.eli.bildercloudsave

import cloud.backup.securelink.R

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Calendar

@Composable
fun ContactsTab(
    contacts: List<PhoneContact>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    permissionGranted: Boolean,
    onAllowPermission: () -> Unit,
    selectedIds: Set<String>,
    onSelectionChange: (String, Boolean) -> Unit,
    onContactClick: (PhoneContact) -> Unit,
    themeMode: String,
    onThemeChange: (String) -> Unit,
    onAdd: () -> Unit,
    onCall: (PhoneContact) -> Unit,
    onEdit: (PhoneContact) -> Unit
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = context.getString(R.string.app_name),
                modifier = Modifier.weight(1f),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = {
                onThemeChange(
                    if (themeMode == "dark") "light" else "dark"
                )
            }) {
                Icon(
                    when (themeMode) {
                        "dark" -> Icons.Default.DarkMode
                        "light" -> Icons.Default.LightMode
                        else -> Icons.Default.SettingsBrightness
                    },
                    contentDescription = context.getString(R.string.theme_system)
                )
            }
            IconButton(onClick = onAdd) {
                Icon(Icons.Default.Add, contentDescription = "Add contact")
            }
        }
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            label = { Text(context.getString(R.string.contact_search)) },
            singleLine = true,
            shape = RoundedCornerShape(24.dp)
        )
        if (!permissionGranted) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(context.getString(R.string.contact_permission))
                    Spacer(modifier = Modifier.size(8.dp))
                    Button(onClick = onAllowPermission) {
                        Text(context.getString(R.string.action_allow))
                    }
                }
            }
        } else {
            val filtered = contacts.filter {
                it.name.contains(searchQuery, ignoreCase = true) ||
                    it.phoneNumbers.any { phone -> phone.contains(searchQuery) }
            }.sortedBy { it.name.lowercase() }
            val grouped = filtered.groupBy {
                it.name.firstOrNull()?.uppercaseChar() ?: '#'
            }.toSortedMap()

            Text(
                text = context.getString(R.string.contacts_count, filtered.size),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (filtered.isEmpty()) {
                Text(
                    text = context.getString(R.string.no_contacts),
                    modifier = Modifier.fillMaxWidth().padding(24.dp)
                )
            } else {
                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    grouped.forEach { (letter, entries) ->
                        item(key = "letter-$letter") {
                            Text(
                                text = letter.toString(),
                                modifier = Modifier.padding(
                                    start = 20.dp,
                                    top = 12.dp,
                                    bottom = 4.dp
                                ),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(entries, key = { "contact-${it.id}" }) { contact ->
                            ContactRow(
                                contact = contact,
                                photo = ContactRepository(context).photoBitmap(contact),
                                selected = contact.id in selectedIds,
                                onClick = { onContactClick(contact) },
                                onSelectedChange = { onSelectionChange(contact.id, it) },
                                onCall = { onCall(contact) },
                                onEdit = { onEdit(contact) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PhotosTab(
    photos: List<GalleryPhoto>,
    permissionGranted: Boolean,
    gridMode: Boolean,
    onToggleView: () -> Unit,
    onAllowPermission: () -> Unit,
    onPhotoClick: (GalleryPhoto) -> Unit
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = context.getString(R.string.tab_photos),
                modifier = Modifier.weight(1f),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onToggleView) {
                Icon(
                    if (gridMode) Icons.Default.ViewList else Icons.Default.GridView,
                    contentDescription = null
                )
            }
        }
        if (!permissionGranted) {
            Card(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(context.getString(R.string.photo_permission))
                    Spacer(modifier = Modifier.size(8.dp))
                    Button(onClick = onAllowPermission) {
                        Text(context.getString(R.string.action_allow))
                    }
                }
            }
        } else if (photos.isEmpty()) {
            Text(
                text = context.getString(R.string.no_photos),
                modifier = Modifier.fillMaxWidth().padding(24.dp)
            )
        } else if (gridMode) {
            val grouped = photos.groupBy { photo ->
                val calendar = Calendar.getInstance()
                calendar.timeInMillis = photo.takenAt
                calendar.set(Calendar.HOUR_OF_DAY, 0)
                calendar.set(Calendar.MINUTE, 0)
                calendar.set(Calendar.SECOND, 0)
                calendar.set(Calendar.MILLISECOND, 0)
                calendar.timeInMillis
            }.toSortedMap(reverseOrder())
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                grouped.forEach { (day, dayPhotos) ->
                    item(key = "date-grid-$day") {
                        Text(
                            text = SimpleDateFormat(
                                "EEEE, dd. MMMM yyyy",
                                Locale.getDefault()
                            ).format(Date(day)),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    item(key = "photos-grid-$day") {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(((dayPhotos.size + 2) / 3 * 120).dp)
                                .padding(horizontal = 4.dp)
                        ) {
                            items(dayPhotos, key = { it.id }) { photo ->
                            Card(
                                modifier = Modifier
                                    .padding(4.dp)
                                    .aspectRatio(1f)
                                    .clickable { onPhotoClick(photo) }
                            ) {
                                    AsyncImage(
                                        model = photo.uri,
                                        contentDescription = photo.displayName,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val grouped = photos.groupBy { photo ->
                val calendar = Calendar.getInstance()
                calendar.timeInMillis = photo.takenAt
                calendar.set(Calendar.HOUR_OF_DAY, 0)
                calendar.set(Calendar.MINUTE, 0)
                calendar.set(Calendar.SECOND, 0)
                calendar.set(Calendar.MILLISECOND, 0)
                calendar.timeInMillis
            }.toSortedMap(reverseOrder())
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                grouped.forEach { (day, dayPhotos) ->
                    item(key = "date-list-$day") {
                        Text(
                            text = SimpleDateFormat(
                                "EEEE, dd. MMMM yyyy",
                                Locale.getDefault()
                            ).format(Date(day)),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(dayPhotos, key = { it.id }) { photo ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPhotoClick(photo) }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = photo.uri,
                                contentDescription = photo.displayName,
                                modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(photo.displayName)
                                Text(
                                    text = SimpleDateFormat(
                                        "dd.MM.yyyy HH:mm",
                                        Locale.getDefault()
                                    ).format(Date(photo.takenAt)),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = photo.source,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BackupTab(
    status: String,
    themeMode: String,
    onSignIn: () -> Unit,
    onSelectFolders: () -> Unit,
    onSyncNow: () -> Unit,
    onSyncContacts: () -> Unit,
    onThemeChange: (String) -> Unit,
    autoUploadContacts: Boolean,
    onAutoUploadContactsChange: (Boolean) -> Unit,
    autoUploadPhotos: Boolean,
    onAutoUploadPhotosChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(status)
        Button(modifier = Modifier.fillMaxWidth(), onClick = onSignIn) {
            Text(context.getString(R.string.action_sign_in))
        }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onSelectFolders) {
            Text(context.getString(R.string.action_select_folders))
        }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onSyncNow) {
            Text(context.getString(R.string.action_sync_now))
        }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onSyncContacts) {
            Text("Upload local contacts to Outlook")
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Auto-upload local contacts",
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = autoUploadContacts,
                onCheckedChange = onAutoUploadContactsChange
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Auto-upload new photos",
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = autoUploadPhotos,
                onCheckedChange = onAutoUploadPhotosChange
            )
        }
        Text("Theme")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onThemeChange("light") }) {
                Icon(Icons.Default.LightMode, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text(context.getString(R.string.theme_light))
            }
            OutlinedButton(onClick = { onThemeChange("dark") }) {
                Icon(Icons.Default.DarkMode, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text(context.getString(R.string.theme_dark))
            }
        }
    }
}

@Composable
fun ContactRow(
    contact: PhoneContact,
    photo: android.graphics.Bitmap?,
    selected: Boolean,
    onClick: () -> Unit,
    onSelectedChange: (Boolean) -> Unit,
    onCall: () -> Unit,
    onEdit: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(44.dp).clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = CircleShape
            ) {
                if (photo != null) {
                    Image(
                        bitmap = photo.asImageBitmap(),
                        contentDescription = contact.name,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = contact.initials,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(contact.name, fontWeight = FontWeight.Medium)
            val subtitle = contact.phoneNumbers.firstOrNull()
                ?: contact.emailAddresses.firstOrNull()
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
        }
        IconButton(onClick = onCall) {
            Icon(
                Icons.Default.Call,
                contentDescription = "Call"
            )
        }
        IconButton(onClick = onEdit) {
            Icon(
                Icons.Default.Info,
                contentDescription = "Edit"
            )
        }
        Checkbox(checked = selected, onCheckedChange = onSelectedChange)
    }
}

@Composable
fun NewContactDialog(
    onDismiss: () -> Unit,
    onSave: (String, List<String>, List<String>) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phones by remember { mutableStateOf("") }
    var emails by remember { mutableStateOf("") }
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Outlook contact") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(context.getString(R.string.edit_name_label)) },
                    singleLine = true
                )
                OutlinedTextField(
                    value = phones,
                    onValueChange = { phones = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(context.getString(R.string.edit_phone_label)) },
                    minLines = 2
                )
                OutlinedTextField(
                    value = emails,
                    onValueChange = { emails = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(context.getString(R.string.edit_email_label)) },
                    minLines = 2
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty(),
                onClick = {
                    onSave(
                        name.trim(),
                        phones.lineSequence().map(String::trim).filter(String::isNotEmpty).toList(),
                        emails.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
                    )
                }
            ) {
                Text(context.getString(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(context.getString(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun ContactEditDialog(
    contact: PhoneContact,
    photoBytes: ByteArray?,
    onChoosePhoto: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, List<String>, List<String>, ByteArray?) -> Unit
) {
    val context = LocalContext.current
    var name by remember(contact.id) { mutableStateOf(contact.name) }
    var phones by remember(contact.id) {
        mutableStateOf(contact.phoneNumbers.joinToString("\n"))
    }

    var emails by remember(contact.id) {
        mutableStateOf(contact.emailAddresses.joinToString("\n"))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(contact.name) },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onChoosePhoto) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(context.getString(R.string.edit_photo_label))
                    }
                }
                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(context.getString(R.string.edit_name_label)) },
                        singleLine = true
                    )
                }
                item {
                    OutlinedTextField(
                        value = phones,
                        onValueChange = { phones = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(context.getString(R.string.edit_phone_label)) },
                        minLines = 2
                    )
                }
                item {
                    OutlinedTextField(
                        value = emails,
                        onValueChange = { emails = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(context.getString(R.string.edit_email_label)) },
                        minLines = 2
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    name.trim(),
                    phones.lineSequence().map(String::trim).filter(String::isNotEmpty).toList(),
                    emails.lineSequence().map(String::trim).filter(String::isNotEmpty).toList(),
                    photoBytes
                )
            }) {
                Text(context.getString(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(context.getString(R.string.action_cancel))
            }
        }
    )
}
