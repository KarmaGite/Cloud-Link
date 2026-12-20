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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import cloud.backup.securelink.R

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
                signedIn = false
                status = getString(R.string.status_signed_out)
            }

            MaterialTheme(colorScheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (signedIn == null) {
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
                                        auth.signIn(this@MainActivity)
                                        auth.accessToken()
                                        signedIn = true
                                        requestRequiredPermissions()
                                        applyManagedBackupSettings(
                                            photoBackup,
                                            contactBackup,
                                            configuration.syncIntervalMinutes
                                        )
                                        getString(R.string.status_signed_in)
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
                            onPhotoBackupChange = { enabled ->
                                if (!configuration.isComplete || configuration.photoManaged) return@BackupScreen
                                photoBackup = enabled
                                prefs.edit().putBoolean("auto_upload_photos", enabled).apply()
                                applyPhotoBackup(enabled, configuration.syncIntervalMinutes)
                            },
                            onContactBackupChange = { enabled ->
                                if (!configuration.isComplete || configuration.contactManaged) return@BackupScreen
                                contactBackup = enabled
                                prefs.edit().putBoolean("auto_upload_contacts", enabled).apply()
                                applyContactBackup(enabled, configuration.syncIntervalMinutes)
                            },
                            onSyncNow = {
                                if (!configuration.isComplete) {
                                    status = getString(R.string.configuration_missing)
                                } else {
                                    status = getString(R.string.status_sync_started)
                                    val work = WorkManager.getInstance(this@MainActivity)
                                    work.enqueue(OneTimeWorkRequestBuilder<CameraUploadWorker>().build())
                                    work.enqueue(OneTimeWorkRequestBuilder<ContactWorker>().build())
                                }
                            }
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
    onPhotoBackupChange: (Boolean) -> Unit,
    onContactBackupChange: (Boolean) -> Unit,
    onSyncNow: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text(
            text = context.getString(R.string.backup_title),
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )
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
        Text(status)
        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = configurationReady,
            onClick = onSyncNow
        ) {
            Text(context.getString(R.string.action_sync_now))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = context.getString(R.string.photo_backup),
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = photoBackup,
                enabled = configurationReady && !photoManaged,
                onCheckedChange = onPhotoBackupChange
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = context.getString(R.string.contact_backup),
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = contactBackup,
                enabled = configurationReady && !contactManaged,
                onCheckedChange = onContactBackupChange
            )
        }
    }
}
