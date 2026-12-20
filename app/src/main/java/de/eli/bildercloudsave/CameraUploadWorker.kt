package de.eli.bildercloudsave

import cloud.securelink.backup.R

import android.content.Context
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder

internal fun photoNeedsUpload(
    http: OkHttpClient,
    itemUrl: String,
    token: String,
    previouslyUploaded: Boolean
): Boolean {
    if (!previouslyUploaded) return true
    val request = Request.Builder()
        .url(itemUrl)
        .header("Authorization", "Bearer $token")
        .build()
    http.newCall(request).execute().use { response ->
        return when {
            response.isSuccessful -> false
            response.code == 404 -> true
            else -> throw IOException("OneDrive photo lookup failed: HTTP ${response.code}")
        }
    }
}

class CameraUploadWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("backup", Context.MODE_PRIVATE)
        val startedAt = System.currentTimeMillis()
        var uploaded = 0
        var total = 0
        var failed = 0
        prefs.edit()
            .putString("photo_sync_status", applicationContext.getString(R.string.syncing))
            .putInt("photo_sync_progress", 0)
            .putLong("photo_sync_started_at", startedAt)
            .apply()
        return try {
            val token = AuthManager(applicationContext).accessToken()
            val http = OkHttpClient()
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.MIME_TYPE,
                MediaStore.Images.Media.DATE_TAKEN
            )
            val cursor = applicationContext.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_TAKEN} DESC"
            ) ?: throw IOException("Could not read the photo library")
            cursor.use {
                val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val mimeIndex = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                total = cursor.count
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIndex)
                    val name = cursor.getString(nameIndex).orEmpty()
                    val mime = if (mimeIndex >= 0) {
                        cursor.getString(mimeIndex).orEmpty()
                    } else {
                        "image/jpeg"
                    }
                    val key = "camera_uploaded_$id"
                    val encodedName = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
                    val itemUrl = "https://graph.microsoft.com/v1.0/me/drive/root:/Bilder-Cloud-Save/$encodedName"
                    if (!photoNeedsUpload(http, itemUrl, token, prefs.getBoolean(key, false))) continue
                    val uri = android.content.ContentUris.withAppendedId(collection, id)
                    val bytes = applicationContext.contentResolver.openInputStream(uri)?.use {
                        it.readBytes()
                    } ?: throw IOException("Could not read a photo")
                    val request = Request.Builder()
                        .url("$itemUrl:/content")
                        .put(bytes.toRequestBody(mime.toMediaType()))
                        .header("Authorization", "Bearer $token")
                        .build()
                    http.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            prefs.edit().putBoolean(key, true).apply()
                            uploaded++
                        } else {
                            failed++
                        }
                    }
                    prefs.edit()
                        .putInt("photo_sync_progress", ((cursor.position + 1) * 100 / total.coerceAtLeast(1)))
                        .putString(
                            "photo_sync_status",
                            "${applicationContext.getString(R.string.syncing)} ${cursor.position + 1}/$total"
                        )
                        .apply()
                }
            }
            prefs.edit()
                .putInt("photo_sync_progress", 100)
                .putString(
                    "photo_sync_status",
                    if (failed > 0) {
                        "${applicationContext.getString(R.string.sync_error)}\n$uploaded ${applicationContext.getString(R.string.sync_count_created)}\n$failed ${applicationContext.getString(R.string.sync_count_failed)}"
                    } else if (uploaded == 0) {
                        applicationContext.getString(R.string.sync_nothing_to_upload)
                    } else {
                        "${applicationContext.getString(R.string.sync_success)}\n$uploaded ${applicationContext.getString(R.string.sync_count_created)}"
                    }
                )
                .putLong("photo_sync_elapsed_ms", System.currentTimeMillis() - startedAt)
                .apply()
            Result.success()
        } catch (error: Exception) {
            if (error !is CancellationException) Log.e("CloudLinkPhoto", "Photo sync failed", error)
            prefs.edit()
                .putString("photo_sync_status", applicationContext.getString(R.string.sync_error))
                .apply()
            if (error is CancellationException) throw error
            Result.retry()
        }
    }
}
