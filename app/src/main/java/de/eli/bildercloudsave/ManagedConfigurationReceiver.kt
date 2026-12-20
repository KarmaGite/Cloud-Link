package de.eli.bildercloudsave

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.WorkManager
import androidx.work.OneTimeWorkRequestBuilder

class ManagedConfigurationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_APPLICATION_RESTRICTIONS_CHANGED) return
        val restrictions = context.getSystemService(Context.RESTRICTIONS_SERVICE) as android.content.RestrictionsManager
        val applicationRestrictions = restrictions.applicationRestrictions
        val folderUris = applicationRestrictions.getString("folder_uris")
            ?.lineSequence()
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            ?.toSet()
            .orEmpty()

        val prefs = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
        val autoUploadContacts = applicationRestrictions.getBoolean(
            "auto_upload_contacts",
            applicationRestrictions.getBoolean(
                "autoUploadContacts",
                applicationRestrictions.getBoolean(
                    "contactBackup",
                    applicationRestrictions.getBoolean("contact_backup", false)
                )
            )
        )
        val autoUploadPhotos = applicationRestrictions.getBoolean(
            "auto_upload_photos",
            applicationRestrictions.getBoolean(
                "autoUploadPhotos",
                applicationRestrictions.getBoolean(
                    "photoBackup",
                    applicationRestrictions.getBoolean("photo_backup", false)
                )
            )
        )
        val allowUserOverride = applicationRestrictions.getBoolean("allow_user_override", false)
        val tenantId = (applicationRestrictions.getString("tenant_id")
            ?: applicationRestrictions.getString("tenantId")
            ?: applicationRestrictions.getString("tenantID"))
            ?.trim().orEmpty()
        val clientId = (applicationRestrictions.getString("client_id")
            ?: applicationRestrictions.getString("clientId")
            ?: applicationRestrictions.getString("clientID"))
            ?.trim().orEmpty()
        prefs.edit().apply {
            putBoolean("auto_upload_contacts", autoUploadContacts)
            putBoolean("auto_upload_photos", autoUploadPhotos)
            putString("tenant_id", tenantId)
            putString("client_id", clientId)
            putBoolean("allow_user_override", allowUserOverride)
            if (folderUris.isNotEmpty()) putStringSet("folder_uris", folderUris)
        }.apply()
        val workManager = WorkManager.getInstance(context)

        if (autoUploadContacts) {
            prefs.edit()
                .putStringSet("selected_outlook_contacts", emptySet())
                .apply()
            workManager.enqueue(OneTimeWorkRequestBuilder<ContactWorker>().build())
            val interval = applicationRestrictions.getInt("sync_interval_minutes", 15)
                .coerceAtLeast(15).toLong()
            val request = androidx.work.PeriodicWorkRequestBuilder<ContactWorker>(
                interval,
                java.util.concurrent.TimeUnit.MINUTES
            ).setConstraints(
                androidx.work.Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                    .build()
            ).build()
            workManager.enqueueUniquePeriodicWork(
                "contact-backup",
                androidx.work.ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        } else {
            workManager.cancelUniqueWork("contact-backup")
        }
        if (autoUploadPhotos) {
            prefs.edit().putBoolean("auto_upload_photos", true).apply()
            workManager.enqueue(OneTimeWorkRequestBuilder<CameraUploadWorker>().build())
            val interval = applicationRestrictions.getInt("sync_interval_minutes", 15)
                .coerceAtLeast(15).toLong()
            val request = androidx.work.PeriodicWorkRequestBuilder<CameraUploadWorker>(
                interval,
                java.util.concurrent.TimeUnit.MINUTES
            ).setConstraints(
                androidx.work.Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                    .build()
            ).build()
            workManager.enqueueUniquePeriodicWork(
                "photo-backup",
                androidx.work.ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        } else {
            workManager.cancelUniqueWork("photo-backup")
        }
    }
}
