package de.eli.bildercloudsave

import android.content.Context
import android.content.RestrictionsManager

data class AppConfiguration(
    val tenantId: String,
    val clientId: String,
    val syncIntervalMinutes: Int,
    val photoBackup: Boolean,
    val contactBackup: Boolean,
    val photoManaged: Boolean,
    val contactManaged: Boolean,
    val allowUserOverride: Boolean
) {
    val isComplete: Boolean
        get() = tenantId.isNotBlank() && clientId.isNotBlank()
}

object AppConfigurationManager {
    fun load(context: Context): AppConfiguration {
        val restrictions = try {
            (context.getSystemService(Context.RESTRICTIONS_SERVICE)
                as? RestrictionsManager)?.applicationRestrictions
        } catch (_: Exception) {
            null
        }
        val tenantId = (restrictions?.getString("tenant_id")
            ?: restrictions?.getString("tenantId")
            ?: restrictions?.getString("tenantID"))
            ?.trim()
            .orEmpty()
        val clientId = (restrictions?.getString("client_id")
            ?: restrictions?.getString("clientId")
            ?: restrictions?.getString("clientID"))
            ?.trim()
            .orEmpty()
        val interval = restrictions?.getInt(
            "sync_interval_minutes",
            restrictions?.getInt("syncIntervalMinutes", 15) ?: 15
        )
            ?.coerceAtLeast(15) ?: 15
        val prefs = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
        val allowUserOverride = restrictions?.getBoolean("allow_user_override", false) == true
        val photoManaged = restrictions?.containsKey("auto_upload_photos") == true ||
            restrictions?.containsKey("autoUploadPhotos") == true ||
            restrictions?.containsKey("photoBackup") == true ||
            restrictions?.containsKey("photo_backup") == true
        val contactManaged = restrictions?.containsKey("auto_upload_contacts") == true ||
            restrictions?.containsKey("autoUploadContacts") == true ||
            restrictions?.containsKey("contactBackup") == true ||
            restrictions?.containsKey("contact_backup") == true
        val photoBackup = if (photoManaged) {
            restrictions?.getBoolean("auto_upload_photos",
                restrictions?.getBoolean("autoUploadPhotos",
                    restrictions?.getBoolean("photoBackup",
                        restrictions?.getBoolean("photo_backup", false) ?: false
                    ) ?: false
                ) ?: false
            ) == true
        } else {
            prefs.getBoolean("auto_upload_photos", false)
        }
        val contactBackup = if (contactManaged) {
            restrictions?.getBoolean("auto_upload_contacts",
                restrictions?.getBoolean("autoUploadContacts",
                    restrictions?.getBoolean("contactBackup",
                        restrictions?.getBoolean("contact_backup", false) ?: false
                    ) ?: false
                ) ?: false
            ) == true
        } else {
            prefs.getBoolean("auto_upload_contacts", false)
        }
        return AppConfiguration(
            tenantId = tenantId,
            clientId = clientId,
            syncIntervalMinutes = interval,
            photoBackup = photoBackup,
            contactBackup = contactBackup,
            photoManaged = photoManaged,
            contactManaged = contactManaged,
            allowUserOverride = allowUserOverride
        )
    }
}
