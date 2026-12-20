package de.eli.bildercloudsave

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class OutlookRepository(
    private val context: Context,
    private val auth: AuthManager = AuthManager(context)
) {
    private val http = OkHttpClient()

    suspend fun load(): List<PhoneContact> {
        val token = auth.accessToken()
        val request = Request.Builder()
            .url("https://graph.microsoft.com/v1.0/me/contacts?\$top=999")
            .header("Authorization", "Bearer $token")
            .build()
        val contacts = mutableListOf<PhoneContact>()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val values = JSONObject(response.body?.string().orEmpty())
                .optJSONArray("value") ?: JSONArray()
            for (index in 0 until values.length()) {
                val item = values.getJSONObject(index)
                val phones = mutableListOf<String>()
                item.optString("mobilePhone").takeIf(String::isNotBlank)?.let(phones::add)
                val businessPhones = item.optJSONArray("businessPhones") ?: JSONArray()
                for (phoneIndex in 0 until businessPhones.length()) {
                    businessPhones.optString(phoneIndex).takeIf(String::isNotBlank)?.let(phones::add)
                }
                val emails = mutableListOf<String>()
                val emailAddresses = item.optJSONArray("emailAddresses") ?: JSONArray()
                for (emailIndex in 0 until emailAddresses.length()) {
                    emailAddresses.getJSONObject(emailIndex).optString("address")
                        .takeIf(String::isNotBlank)?.let(emails::add)
                }
                contacts += PhoneContact(
                    id = item.optString("id"),
                    name = item.optString("displayName"),
                    phoneNumbers = phones.distinct(),
                    emailAddresses = emails.distinct()
                )
            }
        }
        return contacts
            .filter { it.name.isNotBlank() }
            .sortedBy { it.name.lowercase() }
    }

    suspend fun create(
        name: String,
        phones: List<String>,
        emails: List<String>
    ): Boolean {
        val token = auth.accessToken()
        val body = contactBody(name, phones, emails)
        val request = Request.Builder()
            .url("https://graph.microsoft.com/v1.0/me/contacts")
            .post(body.toRequestBody("application/json".toMediaType()))
            .header("Authorization", "Bearer $token")
            .build()
        http.newCall(request).execute().use { return it.isSuccessful }
    }

    suspend fun update(
        contactId: String,
        name: String,
        phones: List<String>,
        emails: List<String>
    ): Boolean {
        val token = auth.accessToken()
        val body = contactBody(name, phones, emails)
        val request = Request.Builder()
            .url("https://graph.microsoft.com/v1.0/me/contacts/${URLEncoder.encode(contactId, "UTF-8")}")
            .patch(body.toRequestBody("application/json".toMediaType()))
            .header("Authorization", "Bearer $token")
            .build()
        http.newCall(request).execute().use { return it.isSuccessful }
    }

    private fun contactBody(
        name: String,
        phones: List<String>,
        emails: List<String>
    ): String {
        val names = name.trim().split(Regex("\\s+"))
        return JSONObject()
            .put("displayName", name)
            .put("givenName", names.firstOrNull().orEmpty())
            .put("surname", names.drop(1).joinToString(" "))
            .put("businessPhones", JSONArray(phones))
            .put("mobilePhone", phones.firstOrNull().orEmpty())
            .put("emailAddresses", JSONArray(emails.map {
                JSONObject().put("address", it).put("name", name)
            }))
            .toString()
    }
}
