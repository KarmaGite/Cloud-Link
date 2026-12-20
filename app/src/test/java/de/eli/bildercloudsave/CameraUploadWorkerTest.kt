package de.eli.bildercloudsave

import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CameraUploadWorkerTest {
    private val itemUrl = "https://graph.microsoft.com/v1.0/me/drive/root:/Bilder-Cloud-Save/photo.jpg"

    private fun client(code: Int): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("test")
                .body("".toResponseBody())
                .build()
        }
        .build()

    @Test
    fun uploadedPhotoIsRestoredWhenMissingFromOneDrive() {
        assertTrue(photoNeedsUpload(client(404), itemUrl, "token", true))
        assertFalse(photoNeedsUpload(client(200), itemUrl, "token", true))
    }

    @Test
    fun newPhotoIsUploadedWithoutLookup() {
        assertTrue(photoNeedsUpload(client(500), itemUrl, "token", false))
    }

    @Test
    fun lookupFailureDoesNotGetTreatedAsMissing() {
        for (code in listOf(401, 403, 429, 500)) {
            try {
                photoNeedsUpload(client(code), itemUrl, "token", true)
                fail("HTTP $code must fail")
            } catch (_: IOException) {
            }
        }
    }
}
