package de.eli.bildercloudsave

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.ContactsContract
import android.content.ContentProviderOperation
import java.io.ByteArrayOutputStream

data class PhoneContact(
    val id: String,
    val name: String,
    val phoneNumbers: List<String>,
    val emailAddresses: List<String>,
    val photoUri: String? = null
) {
    val initials: String
        get() = name.split(" ")
            .mapNotNull { it.firstOrNull()?.uppercaseChar()?.toString() }
            .take(2)
            .joinToString("")
            .ifBlank { "#" }
}

class ContactRepository(private val context: Context) {
    fun containsNameOrPhone(name: String, phones: List<String>): Boolean {
        val existing = load()
        if (existing.any { it.name.equals(name, ignoreCase = true) }) return true
        return phones.any { phone ->
            existing.any { existingContact ->
                existingContact.phoneNumbers.any { existingPhone ->
                    normalizePhone(existingPhone) == normalizePhone(phone)
                }
            }
        }
    }

    private fun normalizePhone(phone: String): String =
        phone.filter(Char::isDigit)

    fun photoBitmap(contact: PhoneContact): Bitmap? {
        val uri = contact.photoUri?.let(android.net.Uri::parse) ?: return null
        return context.contentResolver.openInputStream(uri)?.use(BitmapFactory::decodeStream)
    }

    fun update(
        contact: PhoneContact,
        name: String,
        phoneNumbers: List<String>,
        emailAddresses: List<String>,
        photoBytes: ByteArray?
    ): Boolean {
        val rawContactId = findRawContactId(contact.id) ?: return false
        val operations = ArrayList<ContentProviderOperation>()

        operations += ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
            .withSelection(
                "${ContactsContract.Data.RAW_CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                arrayOf(rawContactId, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
            )
            .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
            .build()

        operations += ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
            .withSelection(
                "${ContactsContract.Data.RAW_CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE} IN (?,?)",
                arrayOf(
                    rawContactId,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                )
            )
            .build()

        phoneNumbers.filter(String::isNotBlank).forEach {
            operations += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                )
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, it.trim())
                .withValue(
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                )
                .build()
        }
        emailAddresses.filter(String::isNotBlank).forEach {
            operations += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                )
                .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, it.trim())
                .withValue(
                    ContactsContract.CommonDataKinds.Email.TYPE,
                    ContactsContract.CommonDataKinds.Email.TYPE_WORK
                )
                .build()
        }

        if (photoBytes != null) {
            operations += ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                .withSelection(
                    "${ContactsContract.Data.RAW_CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                    arrayOf(rawContactId, ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
                )
                .build()
            operations += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE
                )
                .withValue(ContactsContract.CommonDataKinds.Photo.PHOTO, photoBytes)
                .build()
        }

        return try {
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, operations)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun findRawContactId(contactId: String): String? {
        context.contentResolver.query(
            ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(ContactsContract.RawContacts._ID),
            "${ContactsContract.RawContacts.CONTACT_ID}=?",
            arrayOf(contactId),
            null
        )?.use {
            if (it.moveToFirst()) return it.getString(0)
        }
        return null
    }

    fun load(): List<PhoneContact> {
        val contacts = mutableMapOf<String, PhoneContactBuilder>()
        val projection = arrayOf(
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.DISPLAY_NAME,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Email.ADDRESS,
            ContactsContract.CommonDataKinds.Photo.PHOTO_URI
        )
        val selection =
            "${ContactsContract.Data.MIMETYPE} IN (?, ?, ?, ?)"
        val args = arrayOf(
            ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE
        )

        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            projection,
            selection,
            args,
            "${ContactsContract.Data.DISPLAY_NAME} ASC"
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(ContactsContract.Data.CONTACT_ID)
            val nameIndex = cursor.getColumnIndexOrThrow(ContactsContract.Data.DISPLAY_NAME)
            val mimeIndex = cursor.getColumnIndexOrThrow(ContactsContract.Data.MIMETYPE)
            val phoneIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val emailIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
            val photoIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Photo.PHOTO_URI)

            while (cursor.moveToNext()) {
                val id = cursor.getString(idIndex)
                val name = cursor.getString(nameIndex).orEmpty()
                val builder = contacts.getOrPut(id) { PhoneContactBuilder(id, name) }
                when (cursor.getString(mimeIndex)) {
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE ->
                        cursor.getString(phoneIndex)?.let(builder.phoneNumbers::add)
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE ->
                        cursor.getString(emailIndex)?.let(builder.emailAddresses::add)
                    ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE ->
                        cursor.getString(photoIndex)?.let { builder.photoUri = it }
                }
            }
        }

        return contacts.values
            .map { it.build() }
            .filter { it.name.isNotBlank() }
            .sortedBy { it.name.lowercase() }
    }

    private class PhoneContactBuilder(
        private val id: String,
        private val name: String,
        val phoneNumbers: MutableList<String> = mutableListOf(),
        val emailAddresses: MutableList<String> = mutableListOf(),
        var photoUri: String? = null
    ) {
        fun build() = PhoneContact(
            id = id,
            name = name,
            phoneNumbers = phoneNumbers.distinct(),
            emailAddresses = emailAddresses.distinct(),
            photoUri = photoUri
        )
    }
}
