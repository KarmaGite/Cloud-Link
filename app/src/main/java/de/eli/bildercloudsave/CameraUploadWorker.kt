package de.eli.bildercloudsave

import android.content.Context
import android.os.Build
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder

class CameraUploadWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("backup", Context.MODE_PRIVATE)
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
            applicationContext.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_TAKEN} DESC"
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val mimeIndex = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                val takenIndex = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIndex)
                    val name = cursor.getString(nameIndex).orEmpty()
                    val mime = if (mimeIndex >= 0) {
                        cursor.getString(mimeIndex).orEmpty()
                    } else {
                        "image/jpeg"
                    }
                    val key = "camera_uploaded_$id"
                    if (prefs.getBoolean(key, false)) continue
                    val uri = android.content.ContentUris.withAppendedId(collection, id)
                    val bytes = applicationContext.contentResolver.openInputStream(uri)?.use {
                        it.readBytes()
                    } ?: continue
                    val encodedName = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
                    val request = Request.Builder()
                        .url("https://graph.microsoft.com/v1.0/me/drive/root:/Bilder-Cloud-Save/$encodedName:/content")
                        .put(bytes.toRequestBody(mime.toMediaType()))
                        .header("Authorization", "Bearer $token")
                        .build()
                    http.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            prefs.edit().putBoolean(key, true).apply()
                        }
                    }
                }
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
