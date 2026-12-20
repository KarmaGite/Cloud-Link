package de.eli.bildercloudsave

import android.content.Context
import android.provider.ContactsContract
import android.content.ContentProviderOperation
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class ContactWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    private fun syncOutlookContactsToAndroid(token: String) {
        val request = Request.Builder()
            .url("https://graph.microsoft.com/v1.0/me/contacts?\$top=999")
            .header("Authorization", "Bearer $token")
            .build()
        OkHttpClient().newCall(request).execute().use { response ->
            if (!response.isSuccessful) return
            val values = JSONObject(response.body?.string().orEmpty())
                .optJSONArray("value") ?: JSONArray()
            for (index in 0 until values.length()) {
                val contact = values.getJSONObject(index)
                val name = contact.optString("displayName")
                if (name.isBlank()) continue

                val phones = mutableListOf<String>()
                contact.optString("mobilePhone").takeIf(String::isNotBlank)?.let(phones::add)
                val businessPhones = contact.optJSONArray("businessPhones") ?: JSONArray()
                for (phoneIndex in 0 until businessPhones.length()) {
                    businessPhones.optString(phoneIndex).takeIf(String::isNotBlank)?.let(phones::add)
                }
                val emails = mutableListOf<String>()
                val emailAddresses = contact.optJSONArray("emailAddresses") ?: JSONArray()
                for (emailIndex in 0 until emailAddresses.length()) {
                    emailAddresses.getJSONObject(emailIndex).optString("address")
                        .takeIf(String::isNotBlank)?.let(emails::add)
                }

                if (ContactRepository(applicationContext).containsNameOrPhone(name, phones)) continue

                val operations = ArrayList<ContentProviderOperation>()
                val rawIndex = operations.size
                operations += ContentProviderOperation
                    .newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                    .build()
                operations += ContentProviderOperation
                    .newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawIndex)
                    .withValue(ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                    .build()
                phones.distinct().forEach { phone ->
                    operations += ContentProviderOperation
                        .newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawIndex)
                        .withValue(ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                        .withValue(ContactsContract.CommonDataKinds.Phone.TYPE,
                            ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                        .build()
                }
                emails.distinct().forEach { email ->
                    operations += ContentProviderOperation
                        .newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawIndex)
                        .withValue(ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email)
                        .withValue(ContactsContract.CommonDataKinds.Email.TYPE,
                            ContactsContract.CommonDataKinds.Email.TYPE_WORK)
                        .build()
                }
                try {
                    applicationContext.contentResolver.applyBatch(
                        ContactsContract.AUTHORITY,
                        operations
                    )
                } catch (_: Exception) {
                }
            }
        }
    }

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("backup", Context.MODE_PRIVATE)

        return try {
            val token = AuthManager(applicationContext).accessToken()
            val selectedIds = prefs.getStringSet("selected_outlook_contacts", emptySet()).orEmpty()
            val localContacts = ContactRepository(applicationContext).load()
            val contacts = if (selectedIds.isEmpty()) {
                localContacts
            } else {
                localContacts.filter { it.id in selectedIds }
            }
            val http = OkHttpClient()

            for (contact in contacts) {
                val key = "outlook_contact_${contact.id}"
                val names = contact.name.trim().split(Regex("\\s+"))
                val body = JSONObject()
                    .put("displayName", contact.name)
                    .put("givenName", names.firstOrNull().orEmpty())
                    .put("surname", names.drop(1).joinToString(" "))
                    .put("businessPhones", JSONArray(contact.phoneNumbers))
                    .put("mobilePhone", contact.phoneNumbers.firstOrNull().orEmpty())
                    .put("emailAddresses", JSONArray(contact.emailAddresses.map {
                        JSONObject().put("address", it).put("name", contact.name)
                    }))
                val outlookId = prefs.getString("outlook_contact_id_${contact.id}", null)
                val method = if (outlookId.isNullOrBlank()) "POST" else "PATCH"
                val url = if (outlookId.isNullOrBlank()) {
                    "https://graph.microsoft.com/v1.0/me/contacts"
                } else {
                    "https://graph.microsoft.com/v1.0/me/contacts/${URLEncoder.encode(outlookId, "UTF-8")}"
                }
                val request = Request.Builder()
                    .url(url)
                    .method(method, body.toString().toRequestBody("application/json".toMediaType()))
                    .header("Authorization", "Bearer $token")
                    .build()

                http.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val bodyText = response.body?.string().orEmpty()
                        if (outlookId.isNullOrBlank()) {
                            val createdId = JSONObject(bodyText).optString("id")
                            if (createdId.isNotBlank()) {
                                prefs.edit().putString("outlook_contact_id_${contact.id}", createdId).apply()
                            }
                        }
                        prefs.edit().putBoolean(key, true).apply()
                    } else {
                        prefs.edit().putBoolean(key, false).apply()
                    }
                }
            }
            prefs.edit()
                .putInt("outlook_synced_count", contacts.size)
                .putString("outlook_sync_status", "Synced ${contacts.size} selected contact(s)")
                .apply()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
