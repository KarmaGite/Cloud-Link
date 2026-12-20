package de.eli.bildercloudsave

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit
import cloud.securelink.backup.R

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("backup", Context.MODE_PRIVATE) }
    private val auth by lazy { AuthManager(this) }
    private val requiredPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val scope = rememberCoroutineScope()
            var signedIn by remember { mutableStateOf<Boolean?>(null) }
            var status by remember { mutableStateOf(getString(R.string.status_checking)) }
            var configuration by remember { mutableStateOf(AppConfigurationManager.load(this)) }
            var photoBackup by remember { mutableStateOf(configuration.photoBackup) }
            var contactBackup by remember { mutableStateOf(configuration.contactBackup) }
            var allowUserOverride by remember { mutableStateOf(configuration.allowUserOverride) }
            var photoProgress by remember { mutableStateOf(prefs.getInt("photo_sync_progress", 0)) }
            var contactProgress by remember { mutableStateOf(prefs.getInt("contact_sync_progress", 0)) }
            var photoSyncStatus by remember {
                mutableStateOf(prefs.getString("photo_sync_status", "").orEmpty())
            }
            var contactSyncStatus by remember {
                mutableStateOf(prefs.getString("contact_sync_status", "").orEmpty())
            }
            val darkTheme = if (Build.VERSION.SDK_INT >= 31) {
                if (isSystemInDarkTheme()) dynamicDarkColorScheme(this)
                else dynamicLightColorScheme(this)
            } else if (isSystemInDarkTheme()) {
                darkColorScheme()
            } else {
                lightColorScheme()
            }

            LaunchedEffect(Unit) {
                configuration = AppConfigurationManager.load(this@MainActivity)
                photoBackup = configuration.photoBackup
                contactBackup = configuration.contactBackup
                allowUserOverride = configuration.allowUserOverride
                if (!configuration.isComplete) {
                    signedIn = false
                    status = getString(R.string.status_signed_out)
                } else {
                    if (!prefs.contains("auth_initialized")) {
                        try {
                            auth.clearCachedAccount()
                        } catch (_: Exception) {
                            auth.reset()
                        }
                        signedIn = false
                    } else {
                        signedIn = try {
                            auth.currentAccount()?.let {
                                auth.accessToken()
                                true
                            } ?: false
                        } catch (error: Exception) {
                            auth.reset()
                            false
                        }
                    }
                    if (signedIn == false) status = getString(R.string.status_signed_out)
                }
            }

            LaunchedEffect(signedIn) {
                if (signedIn != true) return@LaunchedEffect
                while (true) {
                    photoProgress = prefs.getInt("photo_sync_progress", 0)
                    contactProgress = prefs.getInt("contact_sync_progress", 0)
                    photoSyncStatus = prefs.getString("photo_sync_status", "").orEmpty()
                    contactSyncStatus = prefs.getString("contact_sync_status", "").orEmpty()
                    delay(500)
                }
            }

            MaterialTheme(colorScheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (signedIn == null) {
                        val context = LocalContext.current
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(getString(R.string.status_checking))
                        }
                    } else if (signedIn == false) {
                        LoginScreen(
                            status = status,
                            configurationReady = configuration.isComplete,
                            onSignIn = {
                                if (!configuration.isComplete) {
                                    status = getString(R.string.configuration_missing)
                                    return@LoginScreen
                                }
                                scope.launch {
                                    status = getString(R.string.signing_in)
                                    status = try {
                                        val existing = try {
                                            auth.currentAccount()
                                        } catch (_: Exception) {
                                            null
                                        }
                                        if (existing != null) {
                                            auth.accessToken()
                                        } else {
                                            auth.signIn(this@MainActivity)
                                        }
                                        prefs.edit().putBoolean("auth_initialized", true).apply()
                                        signedIn = true
                                        requestRequiredPermissions()
                                        applyManagedBackupSettings(
                                            photoBackup,
                                            contactBackup,
                                            configuration.syncIntervalMinutes
                                        )
                                        ""
                                    } catch (error: Exception) {
                                        "${getString(R.string.sign_in_failed)}: ${error.message ?: getString(R.string.unknown_error)}"
                                    }
                                }
                            }
                        )
                    } else {
                        BackupScreen(
                            status = status,
                            configurationReady = configuration.isComplete,
                            photoBackup = photoBackup,
                            contactBackup = contactBackup,
                            photoManaged = configuration.photoManaged,
                            contactManaged = configuration.contactManaged,
                            allowUserOverride = allowUserOverride,
                            onPhotoBackupChange = { enabled ->
                                if (!configuration.isComplete ||
                                    (configuration.photoManaged && !configuration.allowUserOverride)
                                ) return@BackupScreen
                                photoBackup = enabled
                                prefs.edit().putBoolean("auto_upload_photos", enabled).apply()
                                applyPhotoBackup(enabled, configuration.syncIntervalMinutes)
                            },
                            onContactBackupChange = { enabled ->
                                if (!configuration.isComplete ||
                                    (configuration.contactManaged && !configuration.allowUserOverride)
                                ) return@BackupScreen
                                contactBackup = enabled
                                prefs.edit().putBoolean("auto_upload_contacts", enabled).apply()
                                applyContactBackup(enabled, configuration.syncIntervalMinutes)
                            },
                            onSyncNow = {
                                if (!configuration.isComplete) {
                                    status = getString(R.string.configuration_missing)
                                } else {
                                    val work = WorkManager.getInstance(this@MainActivity)
                                    work.enqueue(OneTimeWorkRequestBuilder<CameraUploadWorker>().build())
                                    work.enqueue(OneTimeWorkRequestBuilder<ContactWorker>().build())
                                }
                            },
                            photoProgress = photoProgress,
                            contactProgress = contactProgress,
                            photoSyncStatus = photoSyncStatus,
                            contactSyncStatus = contactSyncStatus
                        )
                    }
                }
            }
        }
    }

    private fun requestRequiredPermissions() {
        val permissions = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            permissions += Manifest.permission.READ_CONTACTS
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            permissions += Manifest.permission.WRITE_CONTACTS
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED
        ) {
            permissions += Manifest.permission.READ_MEDIA_IMAGES
        }
        if (Build.VERSION.SDK_INT < 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            permissions += Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        if (permissions.isNotEmpty()) requiredPermissions.launch(permissions.toTypedArray())
    }

    private fun applyManagedBackupSettings(photoEnabled: Boolean, contactEnabled: Boolean, interval: Int) {
        applyPhotoBackup(photoEnabled, interval)
        applyContactBackup(contactEnabled, interval)
    }

    private fun applyPhotoBackup(enabled: Boolean, intervalMinutes: Int) {
        val work = WorkManager.getInstance(this)
        if (!enabled) {
            work.cancelUniqueWork("photo-backup")
            return
        }
        val request = PeriodicWorkRequestBuilder<CameraUploadWorker>(
            intervalMinutes.toLong(),
            TimeUnit.MINUTES
        ).setConstraints(
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        ).build()
        work.enqueueUniquePeriodicWork(
            "photo-backup",
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    private fun applyContactBackup(enabled: Boolean, intervalMinutes: Int) {
        val work = WorkManager.getInstance(this)
        if (!enabled) {
            work.cancelUniqueWork("contact-backup")
            return
        }
        val request = PeriodicWorkRequestBuilder<ContactWorker>(
            intervalMinutes.toLong(),
            TimeUnit.MINUTES
        ).setConstraints(
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        ).build()
        work.enqueueUniquePeriodicWork(
            "contact-backup",
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }
}

@Composable
private fun LoginScreen(
    status: String,
    configurationReady: Boolean,
    onSignIn: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = context.getString(R.string.app_name),
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.size(24.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Text(status, modifier = Modifier.padding(16.dp))
        }
        if (!configurationReady) {
            Text(
                text = context.getString(R.string.configuration_missing),
                modifier = Modifier.padding(top = 12.dp),
                color = MaterialTheme.colorScheme.error
            )
        }
        Spacer(modifier = Modifier.size(16.dp))
        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = configurationReady,
            onClick = onSignIn
        ) {
            Text(context.getString(R.string.action_sign_in))
        }
    }
}

@Composable
private fun BackupScreen(
    status: String,
    configurationReady: Boolean,
    photoBackup: Boolean,
    contactBackup: Boolean,
    photoManaged: Boolean,
    contactManaged: Boolean,
    allowUserOverride: Boolean,
    onPhotoBackupChange: (Boolean) -> Unit,
    onContactBackupChange: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    photoProgress: Int,
    contactProgress: Int,
    photoSyncStatus: String,
    contactSyncStatus: String
) {
    val context = LocalContext.current
    val statusBarPadding = WindowInsets.statusBars.asPaddingValues()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(statusBarPadding)
            .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
        if (!configurationReady) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Text(
                    text = context.getString(R.string.configuration_missing),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = context.getString(R.string.photo_backup),
                        modifier = Modifier.weight(1f),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Switch(
                        checked = photoBackup,
                        enabled = configurationReady &&
                            (allowUserOverride || !photoManaged),
                        onCheckedChange = onPhotoBackupChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                            checkedTrackColor = 0xFF4CAF50.toInt().let { androidx.compose.ui.graphics.Color(it) },
                            uncheckedThumbColor = 0xFF9E9E9E.toInt().let { androidx.compose.ui.graphics.Color(it) },
                            uncheckedTrackColor = 0xFFE0E0E0.toInt().let { androidx.compose.ui.graphics.Color(it) }
                        )
                    )
                }
                if (photoSyncStatus.isNotEmpty()) {
                    Text(
                        text = photoSyncStatus,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    LinearProgressIndicator(
                        progress = { photoProgress / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = context.getString(R.string.contact_backup),
                        modifier = Modifier.weight(1f),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Switch(
                        checked = contactBackup,
                        enabled = configurationReady &&
                            (allowUserOverride || !contactManaged),
                        onCheckedChange = onContactBackupChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                            checkedTrackColor = 0xFF4CAF50.toInt().let { androidx.compose.ui.graphics.Color(it) },
                            uncheckedThumbColor = 0xFF9E9E9E.toInt().let { androidx.compose.ui.graphics.Color(it) },
                            uncheckedTrackColor = 0xFFE0E0E0.toInt().let { androidx.compose.ui.graphics.Color(it) }
                        )
                    )
                }
                if (contactSyncStatus.isNotEmpty()) {
                    Text(
                        text = contactSyncStatus,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    LinearProgressIndicator(
                        progress = { contactProgress / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        }
        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = configurationReady,
            onClick = onSyncNow
        ) {
            Text(context.getString(R.string.action_sync_now))
        }
    }
}
