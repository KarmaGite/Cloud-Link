package de.eli.bildercloudsave

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File

data class GalleryPhoto(
    val id: String,
    val uri: Uri,
    val takenAt: Long,
    val displayName: String,
    val source: String
)

class PhotoRepository(private val context: Context) {
    fun load(): List<GalleryPhoto> {
        val downloaded = File(context.filesDir, "OneDrive").listFiles()
            .orEmpty()
            .filter { it.isFile && it.extension.lowercase() in setOf("jpg", "jpeg", "png", "heic", "webp") }
            .map {
                GalleryPhoto(
                    id = "onedrive-${it.name}",
                    uri = Uri.fromFile(it),
                    takenAt = it.lastModified(),
                    displayName = it.name,
                    source = "OneDrive"
                )
            }
        return downloaded
            .sortedByDescending { it.takenAt }
            .distinctBy { it.displayName }
    }
}
