package de.eli.bildercloudsave

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

class OneDriveDownloadWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    private val http = OkHttpClient()

    override suspend fun doWork(): Result {
        return try {
            val token = AuthManager(applicationContext).accessToken()
            val destination = File(applicationContext.filesDir, "OneDrive")
            destination.mkdirs()
            downloadFolder(
                "/me/drive/root:/Bilder-Cloud-Save:",
                destination,
                token
            )
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun downloadFolder(path: String, destination: File, token: String) {
        val request = Request.Builder()
            .url("https://graph.microsoft.com/v1.0$path/children")
            .header("Authorization", "Bearer $token")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return
            val json = JSONObject(response.body?.string().orEmpty())
            val values: JSONArray = json.optJSONArray("value") ?: JSONArray()
            for (index in 0 until values.length()) {
                val item = values.getJSONObject(index)
                val name = item.optString("name")
                if (item.has("folder")) {
                    val child = File(destination, name)
                    child.mkdirs()
                    val childPath = "$path/${encodeSegment(name)}:"
                    downloadFolder(childPath, child, token)
                } else if (name.lowercase().matches(Regex(".*\\.(jpg|jpeg|png|heic|webp)$"))) {
                    val downloadUrl = item.optString("@microsoft.graph.downloadUrl")
                    if (downloadUrl.isNotBlank()) {
                        val downloadRequest = Request.Builder().url(downloadUrl).build()
                        http.newCall(downloadRequest).execute().use { imageResponse ->
                            if (imageResponse.isSuccessful) {
                                val target = File(destination, name)
                                imageResponse.body?.byteStream()?.use { input ->
                                    target.outputStream().use(input::copyTo)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun encodeSegment(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
